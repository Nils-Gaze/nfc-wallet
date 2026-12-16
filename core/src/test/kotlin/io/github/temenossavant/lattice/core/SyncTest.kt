package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.crypto.PasswordSealer
import io.github.temenossavant.lattice.core.crypto.RecoveryKey
import io.github.temenossavant.lattice.core.crypto.SoftwareSealer
import io.github.temenossavant.lattice.core.model.VaultContents
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.sync.SyncFolder
import io.github.temenossavant.lattice.core.sync.SyncMerge
import io.github.temenossavant.lattice.core.sync.VaultSync
import io.github.temenossavant.lattice.core.sync.WrongPassphraseException
import io.github.temenossavant.lattice.core.vault.InMemoryStorage
import io.github.temenossavant.lattice.core.vault.VaultRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SyncTest {
    // Small Argon2 settings keep the tests fast; the app uses the defaults.
    private val mem = 1024
    private val it = 1

    private class MemFolder : SyncFolder {
        val files = linkedMapOf<String, ByteArray>()
        val times = mutableMapOf<String, Long>()
        var clock = 0L
        override fun list() = files.keys.toList()
        override fun read(name: String) = files[name]?.copyOf()
        override fun write(name: String, bytes: ByteArray) { files[name] = bytes.copyOf(); times[name] = ++clock }
        override fun modifiedAt(name: String) = times[name] ?: 0
    }

    private fun card(id: String, label: String, at: Long) = WalletItem.PaymentCard(id, label, number = "4111$id", updatedAt = at)

    @Test fun phoneAndComputerConverge() {
        val folder = MemFolder()
        val phone = VaultSync.setup(folder, "correct horse battery".toCharArray(), "Phone", mem, it)
        var phoneItems: List<WalletItem> = listOf(card("a", "Debit", 10), card("b", "Credit", 10))
        var phoneDeleted = emptyMap<String, Long>()
        VaultSync.sync(folder, phone, phoneItems, phoneDeleted, now = 100).let { phoneItems = it.items; phoneDeleted = it.deleted }

        // The computer joins the same group with the same passphrase and gets everything.
        val pc = VaultSync.setup(folder, "correct horse battery".toCharArray(), "Bazzite PC", mem, it)
        assertEquals(phone.salt, pc.salt)
        assertNotEquals(phone.deviceId, pc.deviceId)
        var pcItems = emptyList<WalletItem>()
        var pcDeleted = emptyMap<String, Long>()
        VaultSync.sync(folder, pc, pcItems, pcDeleted, now = 110).let {
            assertTrue(it.changed)
            assertEquals(listOf("Phone"), it.peers.map { p -> p.deviceName })
            pcItems = it.items; pcDeleted = it.deleted
        }
        assertEquals(setOf("a", "b"), pcItems.map { it.id }.toSet())

        // Edit on the PC, delete on the phone, add on both.
        pcItems = pcItems.map { if (it.id == "a") card("a", "Debit (renamed)", 200) else it } + card("c", "PC card", 200)
        phoneItems = phoneItems.filterNot { it.id == "b" } + card("d", "Phone card", 210)
        phoneDeleted = phoneDeleted + ("b" to 205L)

        VaultSync.sync(folder, pc, pcItems, pcDeleted, now = 300).let { pcItems = it.items; pcDeleted = it.deleted }
        VaultSync.sync(folder, phone, phoneItems, phoneDeleted, now = 310).let { phoneItems = it.items; phoneDeleted = it.deleted }
        VaultSync.sync(folder, pc, pcItems, pcDeleted, now = 320).let { pcItems = it.items; pcDeleted = it.deleted }

        val expect = mapOf("a" to "Debit (renamed)", "c" to "PC card", "d" to "Phone card")
        assertEquals(expect, phoneItems.associate { it.id to it.label })
        assertEquals(expect, pcItems.associate { it.id to it.label })
        assertEquals(mapOf("b" to 205L), pcDeleted)

        // Nothing new: another round changes nothing.
        assertFalse(VaultSync.sync(folder, phone, phoneItems, phoneDeleted, now = 400).changed)
    }

    @Test fun wrongPassphraseIsRejectedOnJoin() {
        val folder = MemFolder()
        val phone = VaultSync.setup(folder, "right one".toCharArray(), "Phone", mem, it)
        VaultSync.sync(folder, phone, listOf(card("a", "x", 1)), emptyMap())
        try {
            VaultSync.setup(folder, "wrong one".toCharArray(), "PC", mem, it)
            fail("should reject")
        } catch (_: WrongPassphraseException) {}
    }

    @Test fun syncFilesAreEncryptedAndRestorableAsBackups() {
        val folder = MemFolder()
        val phone = VaultSync.setup(folder, "pass phrase".toCharArray(), "Phone", mem, it)
        VaultSync.sync(folder, phone, listOf(card("a", "Secret Bank Card", 1)), emptyMap())
        val blob = folder.files.values.single()
        assertFalse(String(blob, Charsets.ISO_8859_1).contains("Secret Bank"))
        // The import screen's auto-backup path can read it.
        val plain = RecoveryKey.open("pass phrase".toCharArray(), blob)
        val restored = VaultRepository.json.decodeFromString(VaultContents.serializer(), plain.decodeToString())
        assertEquals("Secret Bank Card", restored.items.single().label)
    }

    @Test fun otherGroupsFilesAreReportedNotFatal() {
        val folder = MemFolder()
        val a = VaultSync.setup(MemFolder(), "one".toCharArray(), "A", mem, it)
        val b = VaultSync.setup(MemFolder(), "two".toCharArray(), "B", mem, it)
        VaultSync.sync(folder, a, listOf(card("1", "a", 1)), emptyMap())
        val out = VaultSync.sync(folder, b, listOf(card("2", "b", 1)), emptyMap())
        assertEquals(1, out.unreadable.size)
        assertEquals(listOf("2"), out.items.map { it.id })
    }

    @Test fun mergeRules() {
        // Delete wins over an older edit; a newer edit brings the item back.
        val r1 = SyncMerge.merge(listOf(card("x", "old", 5)), emptyMap(), listOf(emptyList<WalletItem>() to mapOf("x" to 6L)))
        assertTrue(r1.items.isEmpty()); assertEquals(mapOf("x" to 6L), r1.deleted)
        val r2 = SyncMerge.merge(listOf(card("x", "new", 7)), mapOf("x" to 6L), emptyList())
        assertEquals(1, r2.items.size); assertTrue(r2.deleted.isEmpty())
        // Equal timestamps: both sides pick the same winner.
        val p = card("y", "P", 9); val q = card("y", "Q", 9)
        val left = SyncMerge.merge(listOf(p), emptyMap(), listOf(listOf(q) to emptyMap()))
        val right = SyncMerge.merge(listOf(q), emptyMap(), listOf(listOf(p) to emptyMap()))
        assertEquals(left.items, right.items)
    }

    @Test fun passwordSealerUnlocksVaultAndRejectsWrongPassword() {
        val storage = InMemoryStorage()
        val params = PasswordSealer.newParams(memoryKiB = mem, iterations = 1, parallelism = 1)
        val repo = VaultRepository(storage, PasswordSealer.derive("master pw".toCharArray(), params))
        repo.create()
        repo.save(VaultContents(items = listOf(card("a", "Debit", 1)), deleted = mapOf("z" to 3L)))
        val again = VaultRepository(storage, PasswordSealer.derive("master pw".toCharArray(), params)).unlock()
        assertEquals("Debit", again.items.single().label)
        assertEquals(mapOf("z" to 3L), again.deleted)
        try {
            VaultRepository(storage, PasswordSealer.derive("nope".toCharArray(), params)).unlock()
            fail("wrong password must fail")
        } catch (_: CryptoFormatException) {}

        // Change password.
        val newParams = PasswordSealer.newParams(memoryKiB = mem, iterations = 1, parallelism = 1)
        repo.reseal(PasswordSealer.derive("new pw".toCharArray(), newParams))
        assertEquals(1, VaultRepository(storage, PasswordSealer.derive("new pw".toCharArray(), newParams)).unlock().items.size)
    }

    @Test fun oldVaultJsonStillLoads() {
        val old = """{"version":1,"items":[{"type":"note","id":"n","label":"hi"}]}"""
        val c = VaultRepository.json.decodeFromString(VaultContents.serializer(), old)
        assertTrue(c.deleted.isEmpty()); assertEquals(null, c.sync)
        SoftwareSealer() // keep import used
    }
}
