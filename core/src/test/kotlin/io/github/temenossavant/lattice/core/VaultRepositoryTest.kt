package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.crypto.PassphraseBackup
import io.github.temenossavant.lattice.core.crypto.SoftwareSealer
import io.github.temenossavant.lattice.core.model.BarcodeFormat
import io.github.temenossavant.lattice.core.model.VaultContents
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.vault.InMemoryStorage
import io.github.temenossavant.lattice.core.vault.VaultRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultRepositoryTest {
    private val items = listOf(
        WalletItem.PaymentCard("1", "Everyday debit", "A PERSON", "4111111111111111", 4, 2029),
        WalletItem.LoyaltyCard("2", "Coffee club", memberId = "C-42", barcodeValue = "123456789012", barcodeFormat = BarcodeFormat.EAN_13),
        WalletItem.Pass("3", "Concert", seat = "B12", barcodeValue = "TICKET-XYZ"),
        WalletItem.IdDocument("4", "Library card", documentNumber = "L-998"),
        WalletItem.CryptoAddress("5", "Savings", address = "bc1qexampleexampleexample"),
    )

    @Test fun createSaveUnlock() {
        val storage = InMemoryStorage()
        val sealer = SoftwareSealer()
        val repo = VaultRepository(storage, sealer)
        assertFalse(repo.exists())
        repo.create()
        assertTrue(repo.exists())
        repo.save(VaultContents(items = items))
        // Nothing readable on disk.
        val raw = storage.files[VaultRepository.VAULT_FILE]!!.decodeToString(throwOnInvalidSequence = false)
        assertFalse(raw.contains("4111"))
        assertFalse(raw.contains("Coffee"))
        assertEquals(items, VaultRepository(storage, sealer).unlock().items)
    }

    @Test(expected = CryptoFormatException::class) fun differentHardwareKeyCannotUnlock() {
        val storage = InMemoryStorage()
        VaultRepository(storage, SoftwareSealer()).create()
        VaultRepository(storage, SoftwareSealer()).unlock()
    }

    @Test fun backupExportImport() {
        val repo = VaultRepository(InMemoryStorage(), SoftwareSealer())
        val fast = PassphraseBackup.Params(memoryKiB = 1024, iterations = 1)
        val blob = repo.exportBackup(VaultContents(items = items), "pass phrase".toCharArray(), fast)
        assertEquals(items, repo.readBackup(blob, "pass phrase".toCharArray()).items)
    }

    @Test fun bitcoinQrPayload() {
        assertEquals("bitcoin:bc1qxyz", WalletItem.CryptoAddress("x", "x", address = "bc1qxyz").qrPayload)
    }
}
