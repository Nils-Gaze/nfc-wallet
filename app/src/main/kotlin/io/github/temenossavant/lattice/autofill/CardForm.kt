package io.github.temenossavant.lattice.autofill

import android.app.assist.AssistStructure
import android.content.Context
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.service.autofill.SaveInfo
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import io.github.temenossavant.lattice.R
import io.github.temenossavant.lattice.core.autofill.CardField
import io.github.temenossavant.lattice.core.autofill.CardFieldClassifier
import io.github.temenossavant.lattice.core.autofill.CardFill
import io.github.temenossavant.lattice.core.autofill.FieldInfo
import io.github.temenossavant.lattice.core.card.CardNetwork
import io.github.temenossavant.lattice.core.card.PaymentCards
import io.github.temenossavant.lattice.core.model.WalletItem
import java.util.Calendar
import java.util.UUID

/** One card field found on screen. */
data class FormField(
    val id: AutofillId,
    val kind: CardField,
    val type: Int,
    val maxLength: Int,
    val options: List<String>,
    val currentText: String?,
    val currentListIndex: Int?,
    val currentDate: Long?,
)

/** The card fields of one screen, as seen by the autofill framework. */
class CardForm(val packageName: String, val fields: List<FormField>) {
    val hasNumber get() = fields.any { it.kind == CardField.NUMBER }

    /** Fields we fill. The security code is filled only if you chose to store it; it's never saved from forms. */
    val fillable get() = fields

    private val saveable get() = fields.filter { it.kind != CardField.SECURITY_CODE }

    companion object {
        fun parse(structure: AssistStructure): CardForm {
            val out = mutableListOf<FormField>()
            for (i in 0 until structure.windowNodeCount) visit(structure.getWindowNodeAt(i).rootViewNode, out)
            // One field per id; first classification wins.
            return CardForm(structure.activityComponent?.packageName.orEmpty(), out.distinctBy { it.id })
        }

        private fun visit(node: AssistStructure.ViewNode, out: MutableList<FormField>) {
            val id = node.autofillId
            if (id != null && node.autofillType != View.AUTOFILL_TYPE_NONE) {
                val attrs = node.htmlInfo?.attributes.orEmpty()
                fun attr(n: String) = attrs.firstOrNull { it.first.equals(n, true) }?.second
                val info = FieldInfo(
                    autofillHints = node.autofillHints?.toList().orEmpty(),
                    autocomplete = attr("autocomplete"),
                    identifiers = listOfNotNull(node.idEntry, attr("name"), attr("id")),
                    label = node.hint ?: attr("placeholder") ?: attr("aria-label") ?: attr("label"),
                )
                CardFieldClassifier.classify(info)?.let { kind ->
                    val v = node.autofillValue
                    out += FormField(
                        id = id,
                        kind = kind,
                        type = node.autofillType,
                        maxLength = node.maxTextLength.coerceAtLeast(0),
                        options = node.autofillOptions?.map { it.toString() }.orEmpty(),
                        currentText = if (v?.isText == true) v.textValue.toString() else null,
                        currentListIndex = if (v?.isList == true) v.listValue else null,
                        currentDate = if (v?.isDate == true) v.dateValue else null,
                    )
                }
            }
            for (i in 0 until node.childCount) visit(node.getChildAt(i), out)
        }
    }

    fun saveInfo(): SaveInfo {
        val required = fields.filter { it.kind == CardField.NUMBER }.map { it.id }.toTypedArray()
        val optional = saveable.filter { it.kind != CardField.NUMBER }.map { it.id }.toTypedArray()
        return SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_CREDIT_CARD, required)
            .apply { if (optional.isNotEmpty()) setOptionalIds(optional) }
            .build()
    }

    /** Value for one field from one stored card, or null to leave it alone. */
    private fun valueFor(card: WalletItem.PaymentCard, f: FormField): AutofillValue? {
        val m = card.expiryMonth
        val y = card.expiryYear
        return when (f.kind) {
            CardField.NUMBER -> card.number.takeIf { it.isNotEmpty() }?.let { AutofillValue.forText(it) }
            CardField.HOLDER -> card.cardholder.takeIf { it.isNotBlank() }?.let { AutofillValue.forText(it) }
            CardField.SECURITY_CODE -> card.securityCode.takeIf { it.isNotEmpty() }?.let { AutofillValue.forText(it) }
            CardField.EXPIRY_DATE -> if (m == null || y == null) null else when (f.type) {
                View.AUTOFILL_TYPE_DATE -> AutofillValue.forDate(Calendar.getInstance().apply { clear(); set(y, m - 1, 1) }.timeInMillis)
                View.AUTOFILL_TYPE_TEXT -> AutofillValue.forText(CardFill.expiryText(m, y, f.maxLength))
                else -> null
            }
            CardField.EXPIRY_MONTH -> if (m == null) null else when (f.type) {
                View.AUTOFILL_TYPE_LIST -> CardFill.listIndex(f.options, m, isYear = false)?.let { AutofillValue.forList(it) }
                View.AUTOFILL_TYPE_TEXT -> AutofillValue.forText(CardFill.monthText(m))
                else -> null
            }
            CardField.EXPIRY_YEAR -> if (y == null) null else when (f.type) {
                View.AUTOFILL_TYPE_LIST -> CardFill.listIndex(f.options, y, isYear = true)?.let { AutofillValue.forList(it) }
                View.AUTOFILL_TYPE_TEXT -> AutofillValue.forText(CardFill.yearText(y, f.maxLength))
                else -> null
            }
        }
    }

    @Suppress("DEPRECATION") // Dataset.Builder(RemoteViews)/setValue: replaced by Field/Presentations on API 33+, still supported.
    private fun dataset(context: Context, card: WalletItem.PaymentCard): Dataset? {
        val b = Dataset.Builder(presentation(context, card.label, "${CardNetwork.detect(card.number).display} ${PaymentCards.masked(card.number)}"))
        var any = false
        for (f in fillable) valueFor(card, f)?.let { b.setValue(f.id, it); any = true }
        return if (any) b.build() else null
    }

    /** Response listing the stored cards, plus the "save this card?" hook. */
    fun responseWithCards(context: Context, cards: List<WalletItem.PaymentCard>): FillResponse {
        val r = FillResponse.Builder()
        cards.mapNotNull { dataset(context, it) }.forEach { r.addDataset(it) }
        r.setSaveInfo(saveInfo())
        return r.build()
    }

    /** Reads what the user typed, for saving a new card. Null if there's no usable number. */
    fun toCard(): WalletItem.PaymentCard? {
        fun text(kind: CardField) = fields.firstOrNull { it.kind == kind }
        val number = text(CardField.NUMBER)?.currentText?.filter(Char::isDigit).orEmpty()
        if (!PaymentCards.luhnValid(number)) return null
        var month: Int? = null
        var year: Int? = null
        text(CardField.EXPIRY_DATE)?.let { f ->
            f.currentText?.let(CardFill::parseExpiry)?.let { month = it.first; year = it.second }
            f.currentDate?.let { d -> Calendar.getInstance().apply { timeInMillis = d }.let { month = it.get(Calendar.MONTH) + 1; year = it.get(Calendar.YEAR) } }
        }
        text(CardField.EXPIRY_MONTH)?.let { f ->
            (f.currentText ?: f.currentListIndex?.let { f.options.getOrNull(it) })?.let(CardFill::parseMonth)?.let { month = it }
        }
        text(CardField.EXPIRY_YEAR)?.let { f ->
            (f.currentText ?: f.currentListIndex?.let { f.options.getOrNull(it) })?.let(CardFill::parseYear)?.let { year = it }
        }
        val holder = text(CardField.HOLDER)?.currentText?.trim().orEmpty()
        val network = CardNetwork.detect(number)
        return WalletItem.PaymentCard(
            id = UUID.randomUUID().toString(),
            label = "${network.display} ${number.takeLast(4)}",
            cardholder = holder,
            number = number,
            expiryMonth = month,
            expiryYear = year,
            notes = if (packageName.isNotEmpty()) "Saved by autofill from $packageName" else "",
            updatedAt = System.currentTimeMillis(),
        )
    }
}

fun presentation(context: Context, title: String, subtitle: String): RemoteViews =
    RemoteViews(context.packageName, R.layout.autofill_item).apply {
        setTextViewText(R.id.autofill_title, title)
        setTextViewText(R.id.autofill_subtitle, subtitle)
    }
