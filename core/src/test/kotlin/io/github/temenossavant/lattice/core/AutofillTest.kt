package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.autofill.CardField
import io.github.temenossavant.lattice.core.autofill.CardFieldClassifier
import io.github.temenossavant.lattice.core.autofill.CardFill
import io.github.temenossavant.lattice.core.autofill.FieldInfo
import io.github.temenossavant.lattice.core.crypto.SoftwareSealer
import io.github.temenossavant.lattice.core.model.VaultContents
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.vault.InMemoryStorage
import io.github.temenossavant.lattice.core.vault.VaultRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillTest {
    private fun c(vararg ids: String, hints: List<String> = emptyList(), ac: String? = null, label: String? = null) =
        CardFieldClassifier.classify(FieldInfo(hints, ac, ids.toList(), label))

    @Test fun explicitSignals() {
        assertEquals(CardField.NUMBER, c(hints = listOf("creditCardNumber")))
        assertEquals(CardField.EXPIRY_MONTH, c(ac = "billing cc-exp-month"))
        assertEquals(CardField.EXPIRY_DATE, c(ac = "cc-exp"))
        assertEquals(CardField.HOLDER, c(ac = "cc-name"))
        assertEquals(CardField.SECURITY_CODE, c(ac = "cc-csc"))
    }

    @Test fun heuristics() {
        assertEquals(CardField.NUMBER, c("card_number"))
        assertEquals(CardField.NUMBER, c("et_card_no"))
        assertEquals(CardField.SECURITY_CODE, c("cvv2"))
        assertEquals(CardField.EXPIRY_DATE, c("expiry_date"))
        assertEquals(CardField.EXPIRY_DATE, c(label = "MM / YY"))
        assertEquals(CardField.EXPIRY_MONTH, c("exp-month"))
        assertEquals(CardField.EXPIRY_YEAR, c("expYear"))
        assertEquals(CardField.HOLDER, c(label = "Name on card"))
        assertNull(c("email"))
        assertNull(c("password"))
    }

    @Test fun formatting() {
        assertEquals("04/29", CardFill.expiryText(4, 2029))
        assertEquals("0429", CardFill.expiryText(4, 2029, 4))
        assertEquals("04/2029", CardFill.expiryText(4, 2029, 7))
        assertEquals("29", CardFill.yearText(2029, 2))
        assertEquals(3, CardFill.listIndex(listOf("Month", "01", "02", "03"), 3, false))
        assertEquals(4, CardFill.listIndex(listOf("--", "Jan", "Feb", "Mar", "Apr"), 4, false))
        assertEquals(2, CardFill.listIndex(listOf("Year", "2028", "2029"), 2029, true))
        assertEquals(4 to 2029, CardFill.parseExpiry("04 / 29"))
        assertEquals(4 to 2029, CardFill.parseExpiry("04/2029"))
        assertNull(CardFill.parseExpiry("13/29"))
    }

    @Test fun inboxMergesOnUnlockWithoutDuplicates() {
        val storage = InMemoryStorage()
        val sealer = SoftwareSealer()
        val repo = VaultRepository(storage, sealer)
        repo.create()
        val existing = WalletItem.PaymentCard("a", "Old", number = "4111111111111111")
        repo.save(VaultContents(items = listOf(existing)))
        repo.addToInbox(WalletItem.PaymentCard("b", "Dup", number = "4111111111111111"))
        repo.addToInbox(WalletItem.PaymentCard("c", "New", number = "5555555555554444"))
        assertTrue(storage.files.keys.any { it.startsWith(VaultRepository.INBOX_PREFIX) })
        val items = repo.unlock().items
        assertEquals(listOf("a", "c"), items.map { it.id })
        assertTrue(storage.files.keys.none { it.startsWith(VaultRepository.INBOX_PREFIX) })
        assertEquals(listOf("a", "c"), repo.unlock().items.map { it.id })
    }
}
