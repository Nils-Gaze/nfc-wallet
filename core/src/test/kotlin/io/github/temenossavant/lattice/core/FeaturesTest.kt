package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.crypto.HybridKem
import io.github.temenossavant.lattice.core.crypto.PinHasher
import io.github.temenossavant.lattice.core.crypto.RecoveryKey
import io.github.temenossavant.lattice.core.crypto.SoftwareSealer
import io.github.temenossavant.lattice.core.importers.Csv
import io.github.temenossavant.lattice.core.importers.ImportException
import io.github.temenossavant.lattice.core.importers.Importer
import io.github.temenossavant.lattice.core.model.VaultContents
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.otp.Base32
import io.github.temenossavant.lattice.core.otp.GoogleAuthMigration
import io.github.temenossavant.lattice.core.otp.Totp
import io.github.temenossavant.lattice.core.otp.TotpSpec
import io.github.temenossavant.lattice.core.passwords.PasswordGenerator
import io.github.temenossavant.lattice.core.reminders.Reminder
import io.github.temenossavant.lattice.core.reminders.Reminders
import io.github.temenossavant.lattice.core.share.SecureShare
import io.github.temenossavant.lattice.core.vault.InMemoryStorage
import io.github.temenossavant.lattice.core.vault.VaultRepository
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.util.Base64

class FeaturesTest {
    // RFC 6238 appendix B test vectors (8 digits).
    @Test fun totpRfcVectors() {
        val sha1 = TotpSpec("12345678901234567890".toByteArray(), digits = 8)
        assertEquals("94287082", sha1.code(59_000))
        assertEquals("07081804", sha1.code(1111111109_000))
        val sha256 = TotpSpec("12345678901234567890123456789012".toByteArray(), algorithm = "SHA256", digits = 8)
        assertEquals("46119246", sha256.code(59_000))
        val sha512 = TotpSpec("1234567890123456789012345678901234567890123456789012345678901234".toByteArray(), algorithm = "SHA512", digits = 8)
        assertEquals("90693936", sha512.code(59_000))
    }

    @Test fun otpauthParseAndRoundTrip() {
        val s = Totp.parse("otpauth://totp/Example%20Co:alice@example.com?secret=JBSWY3DPEHPK3PXP&issuer=Example%20Co&period=30")!!
        assertEquals("Example Co", s.issuer)
        assertEquals("alice@example.com", s.account)
        assertArrayEquals(Base32.decode("JBSWY3DPEHPK3PXP"), s.secret)
        assertEquals(s, Totp.parse(s.toUri()))
        assertNotNull(Totp.parse("jbsw y3dp ehpk 3pxp"))
        assertEquals(null, Totp.parse("not a secret!"))
    }

    @Test fun googleAuthenticatorMigration() {
        // Hand-built payload: one TOTP entry, secret "Hello!", name "alice", issuer "Ex".
        val otp = byteArrayOf(0x0A, 6) + "Hello!".toByteArray() + byteArrayOf(0x12, 5) + "alice".toByteArray() +
            byteArrayOf(0x1A, 2) + "Ex".toByteArray() + byteArrayOf(0x20, 1, 0x28, 1, 0x30, 2)
        val payload = byteArrayOf(0x0A, otp.size.toByte()) + otp
        val uri = "otpauth-migration://offline?data=" + java.net.URLEncoder.encode(Base64.getEncoder().encodeToString(payload), "UTF-8")
        val list = GoogleAuthMigration.parse(uri)
        assertEquals(1, list.size)
        assertEquals("Ex", list[0].issuer)
        assertEquals("alice", list[0].account)
        assertArrayEquals("Hello!".toByteArray(), list[0].secret)
    }

    @Test fun generator() {
        repeat(50) {
            val p = PasswordGenerator.random(PasswordGenerator.Options(length = 16))
            assertEquals(16, p.length)
            assertTrue(p.any { it.isUpperCase() } && p.any { it.isDigit() } && p.any { !it.isLetterOrDigit() })
        }
        assertEquals(PasswordGenerator.Strength.STRONG, PasswordGenerator.strength(PasswordGenerator.random()))
        assertEquals(PasswordGenerator.Strength.WEAK, PasswordGenerator.strength("password"))
    }

    @Test fun csvQuoting() {
        val rows = Csv.parse("a,b,c\n\"x, y\",\"he said \"\"hi\"\"\",\"multi\nline\"\n")
        assertEquals(listOf("x, y", "he said \"hi\"", "multi\nline"), rows[1])
    }

    @Test fun importChromeCsv() {
        val r = Importer.import("name,url,username,password,note\nexample.com,https://example.com/login,alice,s3cret!,\n")
        assertEquals("Chrome / Edge / Brave", r.format)
        val l = r.items.single() as WalletItem.Login
        assertEquals("alice", l.username); assertEquals("s3cret!", l.password); assertEquals(listOf("https://example.com/login"), l.urls)
    }

    @Test fun importBitwardenCsvAndJson() {
        val csv = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n" +
            ",1,login,Mail,,,0,https://mail.example,bob,pw1,JBSWY3DPEHPK3PXP\n,,note,Secret,the text,,0,,,,\n"
        val r = Importer.import(csv)
        assertEquals("Bitwarden (CSV)", r.format)
        assertEquals(2, r.items.size)
        assertTrue((r.items[0] as WalletItem.Login).favorite)
        assertEquals("the text", (r.items[1] as WalletItem.Note).text)

        val json = """{"encrypted":false,"items":[
            {"type":1,"name":"Bank","login":{"username":"u","password":"p","totp":null,"uris":[{"uri":"https://bank.example"}]}},
            {"type":3,"name":"Visa","card":{"cardholderName":"A B","number":"4111111111111111","expMonth":"4","expYear":"2029"}},
            {"type":4,"name":"Passport","identity":{"firstName":"A","lastName":"B","passportNumber":"X123"}}]}"""
        val j = Importer.import(json)
        assertEquals(3, j.items.size)
        assertEquals(2029, (j.items[1] as WalletItem.PaymentCard).expiryYear)
        assertEquals("X123", (j.items[2] as WalletItem.IdDocument).documentNumber)
    }

    @Test fun importKeepassXmlAndRefuseXxe() {
        val xml = """<?xml version="1.0"?><KeePassFile><Root><Group><Entry>
            <String><Key>Title</Key><Value>Forum</Value></String><String><Key>UserName</Key><Value>me</Value></String>
            <String><Key>Password</Key><Value>pw</Value></String><String><Key>URL</Key><Value>https://f.example</Value></String>
            <History><Entry><String><Key>Title</Key><Value>Old</Value></String></Entry></History></Entry></Group></Root></KeePassFile>"""
        val r = Importer.import(xml)
        assertEquals(1, r.items.size)
        assertEquals("Forum", r.items[0].label)
        val evil = """<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]><KeePassFile>&e;</KeePassFile>"""
        try { Importer.import(evil); throw AssertionError("should refuse") } catch (e: ImportException) { }
    }

    @Test fun importAegisAndOtpLinks() {
        val aegis = """{"version":1,"header":{"slots":null,"params":null},"db":{"version":2,"entries":[
            {"type":"totp","name":"alice","issuer":"Git","info":{"secret":"JBSWY3DPEHPK3PXP","algo":"SHA1","digits":6,"period":30}}]}}"""
        val a = Importer.import(aegis)
        assertEquals("Git", a.items.single().label)
        val links = Importer.import("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP\notpauth://totp/C?secret=GEZDGNBV\n")
        assertEquals(2, links.items.size)
        try { Importer.import("""{"version":1,"db":"base64encrypted"}"""); throw AssertionError() } catch (e: ImportException) { }
    }

    private val fast = 1024

    @Test fun recoveryKeyBackups() {
        val setup = RecoveryKey.create("long backup phrase".toCharArray(), memoryKiB = fast, iterations = 1)
        val blob = RecoveryKey.seal(setup, "vault json".toByteArray())
        assertTrue(RecoveryKey.isRecoveryBackup(blob))
        assertArrayEquals("vault json".toByteArray(), RecoveryKey.open("long backup phrase".toCharArray(), blob))
        try { RecoveryKey.open("wrong".toCharArray(), blob); throw AssertionError() } catch (e: CryptoFormatException) { }
        // Deterministic: same passphrase + salt -> same public key.
        val again = RecoveryKey.derive("long backup phrase".toCharArray(), setup.salt, fast, 1)
        assertArrayEquals(setup.publicKey.mlKem, again.public.mlKem)
    }

    @Test fun secureShareRoundTrip() {
        val bob = HybridKem.generateKeyPair()
        val keyText = SecureShare.encodeKey(bob.public)
        val parsed = SecureShare.decodeKey(keyText)
        assertEquals(SecureShare.safetyCode(bob.public), SecureShare.safetyCode(parsed))
        val item = WalletItem.LoyaltyCard("x", "Coffee", memberId = "42", barcodeValue = "123")
        val share = SecureShare.seal(item, parsed)
        assertTrue(share.length < 2600) // fits in a QR code
        assertEquals(item, SecureShare.open(share, bob.private, bob.public))
        val eve = HybridKem.generateKeyPair()
        try { SecureShare.open(share, eve.private, eve.public); throw AssertionError() } catch (e: CryptoFormatException) { }
    }

    @Test fun decoyVaultIsIndependent() {
        val storage = InMemoryStorage()
        val sealer = SoftwareSealer()
        val real = VaultRepository(storage, sealer)
        val decoy = VaultRepository(storage, sealer, prefix = "decoy-")
        real.create(); decoy.create()
        real.save(VaultContents(items = listOf(WalletItem.Note("1", "real"))))
        assertEquals(0, decoy.unlock().items.size)
        assertEquals(1, real.unlock().items.size)
        decoy.destroy()
        assertTrue(real.exists()); assertFalse(decoy.exists())
    }

    @Test fun pins() {
        val salt = PinHasher.newSalt()
        val h = PinHasher.hash("1234".toCharArray(), salt, fast, 1)
        assertTrue(PinHasher.matches("1234".toCharArray(), salt, h, fast, 1))
        assertFalse(PinHasher.matches("4321".toCharArray(), salt, h, fast, 1))
    }

    @Test fun reminders() {
        val now = LocalDateTime.of(2026, 12, 1, 9, 0)
        val items = listOf(
            WalletItem.PaymentCard("c", "Debit", number = "4111111111111111", expiryMonth = 2, expiryYear = 2027),
            WalletItem.Pass("p", "Concert", validFrom = "2026-12-24 19:30"),
            WalletItem.IdDocument("i", "Licence", expiryDate = "2026-12-10"),
        )
        val r = Reminders.upcoming(items, now)
        assertEquals(3, r.size)
        val byId = r.associateBy { it.itemId }
        assertEquals(LocalDateTime.of(2027, 1, 29, 10, 0), byId["c"]!!.at)
        assertEquals(Reminder.Kind.EVENT_TODAY, byId["p"]!!.kind)
        assertEquals(LocalDateTime.of(2026, 12, 24, 8, 0), byId["p"]!!.at)
        assertEquals(now.plusMinutes(1), byId["i"]!!.at) // already inside the warning window
    }
}
