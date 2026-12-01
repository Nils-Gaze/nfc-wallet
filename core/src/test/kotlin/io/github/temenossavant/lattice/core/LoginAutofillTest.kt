package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.autofill.FieldInfo
import io.github.temenossavant.lattice.core.autofill.LoginField
import io.github.temenossavant.lattice.core.autofill.LoginFieldClassifier
import io.github.temenossavant.lattice.core.autofill.LoginMatcher
import io.github.temenossavant.lattice.core.model.WalletItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoginAutofillTest {
    @Test fun classify() {
        assertEquals(LoginField.PASSWORD, LoginFieldClassifier.classify(FieldInfo(identifiers = listOf("pw")), true))
        assertEquals(LoginField.USERNAME, LoginFieldClassifier.classify(FieldInfo(autocomplete = "username"), false))
        assertEquals(LoginField.USERNAME, LoginFieldClassifier.classify(FieldInfo(identifiers = listOf("login_email")), false))
        assertEquals(LoginField.OTP, LoginFieldClassifier.classify(FieldInfo(autocomplete = "one-time-code"), false))
        assertNull(LoginFieldClassifier.classify(FieldInfo(autocomplete = "cc-number"), false))
        assertNull(LoginFieldClassifier.classify(FieldInfo(identifiers = listOf("search")), false))
    }

    @Test fun domains() {
        assertEquals("example.co.uk", LoginMatcher.registrableDomain("https://login.example.co.uk/a?b"))
        assertEquals("github.com", LoginMatcher.registrableDomain("www.github.com"))
    }

    @Test fun matching() {
        val gh = WalletItem.Login("1", "GitHub", "me", "pw", listOf("https://github.com/login"))
        val bank = WalletItem.Login("2", "Bank", "me", "pw", listOf("androidapp://com.bank.app"))
        val items = listOf(gh, bank)
        assertEquals(listOf(gh), LoginMatcher.match(items, "com.android.chrome", "gist.github.com"))
        assertEquals(listOf(gh), LoginMatcher.match(items, "com.github.android", null))
        assertEquals(listOf(bank), LoginMatcher.match(items, "com.bank.app", null))
        assertEquals(emptyList<WalletItem.Login>(), LoginMatcher.match(items, "com.android.chrome", "evilgithub.com"))
        assertEquals(emptyList<WalletItem.Login>(), LoginMatcher.match(items, "com.evil.github", null))
    }
}
