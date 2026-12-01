package io.github.temenossavant.lattice.autofill

import android.app.assist.AssistStructure
import android.content.Context
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.service.autofill.SaveInfo
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import io.github.temenossavant.lattice.core.autofill.FieldInfo
import io.github.temenossavant.lattice.core.autofill.LoginField
import io.github.temenossavant.lattice.core.autofill.LoginFieldClassifier
import io.github.temenossavant.lattice.core.autofill.LoginMatcher
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.otp.Totp
import java.util.UUID

data class LoginFormField(val id: AutofillId, val kind: LoginField, val currentText: String?)

/** Username / password / one-time-code fields on one screen. */
class LoginForm(val packageName: String, val webDomain: String?, val fields: List<LoginFormField>) {
    val isEmpty get() = fields.isEmpty()
    val hasPassword get() = fields.any { it.kind == LoginField.PASSWORD }

    /**
     * The web domain is only trusted from real browsers. Any app can put a WebView on screen
     * that claims to be "bank.com", so for other apps we match on the app's package instead.
     */
    val trustedDomain: String? get() = webDomain?.takeIf { packageName in BROWSERS }

    companion object {
        val BROWSERS = setOf(
            "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "org.chromium.chrome",
            "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus", "org.mozilla.fennec_fdroid",
            "org.ironfoxoss.ironfox", "us.spotco.fennec_dos", "io.github.forkmaintainers.iceraven",
            "com.brave.browser", "com.duckduckgo.mobile.android", "com.vivaldi.browser", "com.microsoft.emmx",
            "com.opera.browser", "com.sec.android.app.sbrowser", "com.kiwibrowser.browser", "org.cromite.cromite",
            "app.vanadium.browser", "org.bromite.bromite", "com.mull.browser",
        )

        fun parse(structure: AssistStructure): LoginForm {
            val out = mutableListOf<LoginFormField>()
            var domain: String? = null
            fun visit(node: AssistStructure.ViewNode) {
                if (domain == null && !node.webDomain.isNullOrBlank()) domain = node.webDomain
                val id = node.autofillId
                if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT) {
                    val attrs = node.htmlInfo?.attributes.orEmpty()
                    fun attr(n: String) = attrs.firstOrNull { it.first.equals(n, true) }?.second
                    val variation = node.inputType and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION)
                    val masked = variation == (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD) ||
                        variation == (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) ||
                        variation == (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) ||
                        variation == (InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
                    val info = FieldInfo(
                        autofillHints = node.autofillHints?.toList().orEmpty(),
                        autocomplete = attr("autocomplete"),
                        identifiers = listOfNotNull(node.idEntry, attr("name"), attr("id")),
                        label = node.hint ?: attr("placeholder") ?: attr("aria-label") ?: attr("label"),
                    )
                    LoginFieldClassifier.classify(info, masked, attr("type"))?.let { kind ->
                        val v = node.autofillValue
                        out += LoginFormField(id, kind, if (v?.isText == true) v.textValue.toString() else node.text?.toString())
                    }
                }
                for (i in 0 until node.childCount) visit(node.getChildAt(i))
            }
            for (i in 0 until structure.windowNodeCount) visit(structure.getWindowNodeAt(i).rootViewNode)
            var fields = out.distinctBy { it.id }
            // A lone "username" field with no password next to it is usually a search box; ignore it.
            if (fields.none { it.kind != LoginField.USERNAME } && fields.size > 1) fields = emptyList()
            return LoginForm(structure.activityComponent?.packageName.orEmpty(), domain, fields)
        }
    }

    fun matches(items: List<WalletItem>): List<WalletItem.Login> = LoginMatcher.match(items, packageName, trustedDomain)

    fun saveInfo(): SaveInfo? {
        val pw = fields.filter { it.kind == LoginField.PASSWORD }.map { it.id }
        if (pw.isEmpty()) return null
        val user = fields.filter { it.kind == LoginField.USERNAME }.map { it.id }
        return SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_PASSWORD or SaveInfo.SAVE_DATA_TYPE_USERNAME, pw.toTypedArray())
            .apply { if (user.isNotEmpty()) setOptionalIds(user.toTypedArray()) }
            .setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
            .build()
    }

    @Suppress("DEPRECATION")
    private fun dataset(context: Context, login: WalletItem.Login): Dataset? {
        val b = Dataset.Builder(presentation(context, login.label, login.username.ifBlank { "Saved login" }))
        var any = false
        val otp = login.totp.takeIf { it.isNotBlank() }?.let { runCatching { Totp.parse(it)?.code() }.getOrNull() }
        for (f in fields) {
            val v = when (f.kind) {
                LoginField.USERNAME -> login.username
                LoginField.PASSWORD -> login.password
                LoginField.OTP -> otp
            }
            if (!v.isNullOrEmpty()) { b.setValue(f.id, AutofillValue.forText(v)); any = true }
        }
        return if (any) b.build() else null
    }

    /** Datasets for matching logins (null if nothing to fill and nothing to save). */
    fun response(context: Context, items: List<WalletItem>): FillResponse? {
        val ds = matches(items).take(8).mapNotNull { dataset(context, it) }
        val save = saveInfo()
        if (ds.isEmpty() && save == null) return null
        return FillResponse.Builder().apply {
            ds.forEach { addDataset(it) }
            save?.let { setSaveInfo(it) }
        }.build()
    }

    fun toLogin(): WalletItem.Login? {
        val password = fields.firstOrNull { it.kind == LoginField.PASSWORD }?.currentText.orEmpty()
        if (password.isEmpty()) return null
        val username = fields.firstOrNull { it.kind == LoginField.USERNAME }?.currentText?.trim().orEmpty()
        val domain = trustedDomain?.let(LoginMatcher::registrableDomain)
        val url = if (domain != null) "https://$domain" else "androidapp://$packageName"
        val label = domain ?: packageName.split('.').let { p -> if (p.size >= 2) p[1].replaceFirstChar(Char::uppercase) else packageName }
        return WalletItem.Login(
            id = UUID.randomUUID().toString(),
            label = label,
            username = username,
            password = password,
            urls = listOf(url),
            totp = "",
            color = 0xFF2F5BFF,
            notes = "Saved by autofill",
            favorite = false,
            updatedAt = System.currentTimeMillis(),
        )
    }
}
