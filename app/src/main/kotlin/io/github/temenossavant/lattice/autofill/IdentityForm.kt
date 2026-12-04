package io.github.temenossavant.lattice.autofill

import android.app.assist.AssistStructure
import android.content.Context
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import io.github.temenossavant.lattice.core.autofill.FieldInfo
import io.github.temenossavant.lattice.core.autofill.IdentityField
import io.github.temenossavant.lattice.core.autofill.IdentityFieldClassifier
import io.github.temenossavant.lattice.core.autofill.IdentityProfile
import io.github.temenossavant.lattice.core.model.WalletItem
import java.util.Calendar

data class IdentityFormField(val id: AutofillId, val kind: IdentityField, val type: Int, val options: List<String>)

/** Name / address / birthday fields on one screen, filled from your licence, ID or passport. */
class IdentityForm(val fields: List<IdentityFormField>) {
    val isEmpty get() = fields.isEmpty()

    companion object {
        fun parse(structure: AssistStructure): IdentityForm {
            val out = mutableListOf<IdentityFormField>()
            fun visit(node: AssistStructure.ViewNode) {
                val id = node.autofillId
                if (id != null && node.autofillType != View.AUTOFILL_TYPE_NONE && node.autofillType != View.AUTOFILL_TYPE_TOGGLE) {
                    val attrs = node.htmlInfo?.attributes.orEmpty()
                    fun attr(n: String) = attrs.firstOrNull { it.first.equals(n, true) }?.second
                    if (!attr("type").equals("password", true) && !attr("type").equals("email", true)) {
                        val info = FieldInfo(
                            autofillHints = node.autofillHints?.toList().orEmpty(),
                            autocomplete = attr("autocomplete"),
                            identifiers = listOfNotNull(node.idEntry, attr("name"), attr("id")),
                            label = node.hint ?: attr("placeholder") ?: attr("aria-label") ?: attr("label"),
                        )
                        IdentityFieldClassifier.classify(info)?.let { kind ->
                            out += IdentityFormField(id, kind, node.autofillType, node.autofillOptions?.map { it.toString() }.orEmpty())
                        }
                    }
                }
                for (i in 0 until node.childCount) visit(node.getChildAt(i))
            }
            for (i in 0 until structure.windowNodeCount) visit(structure.getWindowNodeAt(i).rootViewNode)
            val fields = out.distinctBy { it.id }
            // A single lone "name" box is too often something else (a search, a nickname); need two or more.
            return IdentityForm(if (fields.size >= 2) fields else emptyList())
        }
    }

    private fun valueFor(p: IdentityProfile, f: IdentityFormField): AutofillValue? {
        // If the form has no separate line-2 field, give line 1 the whole street.
        val text = when (f.kind) {
            IdentityField.STREET_LINE1 -> if (fields.none { it.kind == IdentityField.STREET_LINE2 }) p.value(IdentityField.STREET)?.replace("\n", ", ") else p.value(f.kind)
            IdentityField.STREET -> p.value(IdentityField.STREET)
            else -> p.value(f.kind)
        } ?: return null
        return when (f.type) {
            View.AUTOFILL_TYPE_TEXT -> AutofillValue.forText(text)
            View.AUTOFILL_TYPE_LIST -> {
                val wanted = listOf(text) + when (f.kind) {
                    IdentityField.COUNTRY -> if (text == "United States") listOf("USA", "US", "United States of America") else listOf("CA", "CAN")
                    IdentityField.BIRTH_MONTH, IdentityField.BIRTH_DAY -> listOf(text.trimStart('0'))
                    else -> emptyList()
                }
                val i = f.options.indexOfFirst { o -> wanted.any { o.trim().equals(it, true) } }
                if (i >= 0) AutofillValue.forList(i) else null
            }
            View.AUTOFILL_TYPE_DATE -> if (f.kind == IdentityField.BIRTHDAY) {
                val y = p.value(IdentityField.BIRTH_YEAR)?.toIntOrNull()
                val m = p.value(IdentityField.BIRTH_MONTH)?.toIntOrNull()
                val d = p.value(IdentityField.BIRTH_DAY)?.toIntOrNull()
                if (y != null && m != null && d != null) AutofillValue.forDate(Calendar.getInstance().apply { clear(); set(y, m - 1, d) }.timeInMillis) else null
            } else null
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun dataset(context: Context, p: IdentityProfile): Dataset? {
        val subtitle = listOfNotNull(p.value(IdentityField.FULL_NAME), p.value(IdentityField.CITY)).joinToString(" · ")
        val b = Dataset.Builder(presentation(context, p.title, subtitle.ifBlank { "Your details" }))
        var any = false
        for (f in fields) valueFor(p, f)?.let { b.setValue(f.id, it); any = true }
        return if (any) b.build() else null
    }

    /** Datasets for your personal IDs, or null if none fit this form. */
    fun response(context: Context, items: List<WalletItem>): FillResponse? {
        val ds = IdentityProfile.fromItems(items).take(5).mapNotNull { dataset(context, it) }
        if (ds.isEmpty()) return null
        return FillResponse.Builder().apply { ds.forEach { addDataset(it) } }.build()
    }
}
