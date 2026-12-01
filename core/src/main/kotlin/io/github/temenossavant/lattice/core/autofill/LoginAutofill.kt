package io.github.temenossavant.lattice.core.autofill

import io.github.temenossavant.lattice.core.model.WalletItem

enum class LoginField { USERNAME, PASSWORD, OTP }

/** Finds username / password / one-time-code fields, the same way [CardFieldClassifier] finds card fields. */
object LoginFieldClassifier {
    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /**
     * @param isPasswordInput true when the field masks its input (Android password input type
     *        or HTML type=password); that's the strongest signal there is.
     */
    fun classify(f: FieldInfo, isPasswordInput: Boolean, htmlType: String? = null): LoginField? {
        val hints = (f.autofillHints + listOfNotNull(f.autocomplete)).flatMap { it.split(' ') }.map(::norm)
        if (hints.any { it in setOf("creditcardnumber", "ccnumber", "creditcardsecuritycode", "cccsc") }) return null
        when {
            hints.any { it in setOf("password", "currentpassword", "newpassword") } -> return LoginField.PASSWORD
            hints.any { it in setOf("onetimecode", "smsotpcode", "2faappotpcode") } -> return LoginField.OTP
            hints.any { it in setOf("username", "emailaddress", "email", "phone", "phonenumber") } -> return LoginField.USERNAME
        }
        if (isPasswordInput || htmlType.equals("password", true)) return LoginField.PASSWORD
        val words = (f.identifiers + listOfNotNull(f.label)).map(::norm).filter { it.isNotEmpty() }
        fun any(vararg k: String) = words.any { w -> k.any { w.contains(it) } }
        return when {
            any("otp", "totp", "2fa", "twofactor", "verificationcode", "authcode", "securitycode") -> LoginField.OTP
            any("password", "passwd", "passwort", "contrasena", "motdepasse") -> LoginField.PASSWORD
            htmlType.equals("email", true) -> LoginField.USERNAME
            any("username", "user", "login", "email", "mail", "account", "phone", "identifier", "userid") -> LoginField.USERNAME
            else -> null
        }
    }
}

object LoginMatcher {
    /** "https://login.example.co.uk/x" -> "example.co.uk"; "github.com" -> "github.com". */
    fun registrableDomain(urlOrHost: String): String? {
        val host = urlOrHost.trim().lowercase()
            .substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfter('@').substringBefore(':').removePrefix("www.")
        if (host.isEmpty() || '.' !in host) return host.ifEmpty { null }
        val parts = host.split('.')
        // Common two-level public suffixes; good enough without shipping the full PSL.
        val twoLevel = setOf("co.uk", "org.uk", "ac.uk", "gov.uk", "com.au", "net.au", "org.au", "co.nz", "co.jp", "co.in", "com.br", "com.mx", "co.za", "com.tr", "com.cn")
        val n = if (parts.size >= 3 && parts.takeLast(2).joinToString(".") in twoLevel) 3 else 2
        return parts.takeLast(n).joinToString(".")
    }

    /**
     * Logins for this screen: same registrable domain as the web page, or for native apps, a
     * saved "androidapp://<package>" URL or a domain that appears in the package name
     * (com.github.android -> github.com, by reversing its first two parts).
     */
    fun match(items: List<WalletItem>, packageName: String, webDomain: String?): List<WalletItem.Login> {
        val logins = items.filterIsInstance<WalletItem.Login>().filter { it.password.isNotEmpty() || it.username.isNotEmpty() }
        val page = webDomain?.let(::registrableDomain)
        return logins.filter { l ->
            l.urls.any { u ->
                if (page != null) {
                    registrableDomain(u) == page
                } else {
                    // Package "com.github.android" belongs to github.com: reverse its first two parts.
                    // (Not "any part matches": com.evil.github must NOT get github.com logins.)
                    val p = packageName.lowercase().split('.')
                    u.equals("androidapp://$packageName", true) ||
                        (p.size >= 2 && registrableDomain(u) == "${p[1]}.${p[0]}")
                }
            }
        }
    }
}
