package io.github.temenossavant.lattice.core.importers

import io.github.temenossavant.lattice.core.otp.GoogleAuthMigration
import io.github.temenossavant.lattice.core.otp.Totp
import io.github.temenossavant.lattice.core.otp.TotpSpec
import io.github.temenossavant.lattice.core.model.WalletItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

data class ImportResult(val format: String, val items: List<WalletItem>, val skipped: Int = 0, val warning: String? = null)

class ImportException(message: String) : Exception(message)

/**
 * Imports from other password managers and authenticator apps. Everything runs locally on the
 * decrypted export file the user picked; nothing is uploaded.
 *
 * Supported: Bitwarden (JSON, CSV), KeePass 2 XML, KeePassXC CSV, Chrome/Edge/Brave CSV,
 * Firefox CSV, 1Password CSV, LastPass CSV, Proton Pass CSV, Dashlane CSV, Aegis (plain JSON),
 * Google Authenticator transfer QR / otpauth-migration links, and lists of otpauth:// links.
 */
object Importer {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private fun id() = UUID.randomUUID().toString()
    private fun now() = System.currentTimeMillis()

    fun import(text: String): ImportResult {
        val t = text.trim().removePrefix("﻿")
        if (t.isEmpty()) throw ImportException("The file is empty.")
        return when {
            t.startsWith("{") -> importJson(t)
            t.startsWith("<") -> importKeepassXml(t)
            t.lineSequence().all { it.isBlank() || it.trim().startsWith("otpauth", ignoreCase = true) } -> importOtpLinks(t)
            else -> importCsv(t)
        }
    }

    // ---------------- otpauth links ----------------

    private fun importOtpLinks(t: String): ImportResult {
        var skipped = 0
        val specs = t.lines().map { it.trim() }.filter { it.isNotEmpty() }.flatMap { line ->
            when {
                line.startsWith("otpauth-migration://", true) -> GoogleAuthMigration.parse(line).also { if (it.isEmpty()) skipped++ }
                else -> listOfNotNull(Totp.parse(line).also { if (it == null) skipped++ })
            }
        }
        return ImportResult("2FA links", specs.map(::totpLogin), skipped)
    }

    fun totpLogin(s: TotpSpec): WalletItem.Login = WalletItem.Login(
        id = id(), label = s.issuer.ifBlank { s.account.ifBlank { "2FA code" } }, username = s.account,
        totp = s.toUri(), updatedAt = now(),
    )

    // ---------------- JSON: Bitwarden or Aegis ----------------

    private fun importJson(t: String): ImportResult {
        val root = try { json.parseToJsonElement(t).jsonObject } catch (e: Exception) { throw ImportException("This JSON file couldn't be read.") }
        if (root["encrypted"]?.jsonPrimitive?.contentOrNull == "true") {
            throw ImportException("This is an encrypted Bitwarden export. Export again choosing the unencrypted JSON format, import it, then delete the file.")
        }
        root["items"]?.let { return importBitwardenJson(it.jsonArray) }
        root["db"]?.let { db ->
            if (db is JsonPrimitive) throw ImportException("This Aegis export is encrypted. Export again without encryption, import it, then delete the file.")
            return importAegis(db.jsonObject)
        }
        throw ImportException("Unrecognised JSON export.")
    }

    private fun JsonElement?.str(): String = (this as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.s(k: String) = this[k].str()
    private fun JsonObject.o(k: String) = this[k] as? JsonObject

    private fun importBitwardenJson(items: JsonArray): ImportResult {
        var skipped = 0
        val out = items.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val name = o.s("name")
            val notes = o.s("notes")
            val fav = o["favorite"].str() == "true"
            when (o["type"]?.jsonPrimitive?.intOrNull) {
                1 -> {
                    val l = o.o("login") ?: JsonObject(emptyMap())
                    WalletItem.Login(
                        id(), name.ifBlank { "Login" }, l.s("username"), l.s("password"),
                        (l["uris"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.s("uri")?.takeIf(String::isNotBlank) }.orEmpty(),
                        l.s("totp"), notes = notes, favorite = fav, updatedAt = now(),
                    )
                }
                2 -> WalletItem.Note(id(), name.ifBlank { "Note" }, notes, favorite = fav, updatedAt = now())
                3 -> {
                    val c = o.o("card") ?: JsonObject(emptyMap())
                    WalletItem.PaymentCard(
                        id(), name.ifBlank { c.s("brand").ifBlank { "Card" } }, c.s("cardholderName"), c.s("number").filter(Char::isDigit),
                        c.s("expMonth").toIntOrNull()?.takeIf { it in 1..12 },
                        c.s("expYear").toIntOrNull()?.let { if (it < 100) 2000 + it else it },
                        notes = notes, favorite = fav, updatedAt = now(), securityCode = c.s("code").filter(Char::isDigit).take(4),
                    )
                }
                4 -> {
                    val i = o.o("identity") ?: JsonObject(emptyMap())
                    val full = listOf(i.s("firstName"), i.s("middleName"), i.s("lastName")).filter(String::isNotBlank).joinToString(" ")
                    val number = i.s("passportNumber").ifBlank { i.s("licenseNumber").ifBlank { i.s("ssn") } }
                    val type = when { i.s("passportNumber").isNotBlank() -> "Passport"; i.s("licenseNumber").isNotBlank() -> "Driver's licence"; else -> "Identity" }
                    WalletItem.IdDocument(id(), name.ifBlank { type }, type, full, number, notes = notes, favorite = fav, updatedAt = now())
                }
                else -> { skipped++; null }
            }
        }
        return ImportResult("Bitwarden (JSON)", out, skipped)
    }

    private fun importAegis(db: JsonObject): ImportResult {
        var skipped = 0
        val out = (db["entries"] as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val info = o.o("info") ?: return@mapNotNull null
            if (o.s("type").lowercase() != "totp") { skipped++; return@mapNotNull null }
            val spec = Totp.parse(info.s("secret"))?.copy(
                issuer = o.s("issuer"), account = o.s("name"),
                algorithm = info.s("algo").uppercase().ifBlank { "SHA1" },
                digits = info["digits"]?.jsonPrimitive?.intOrNull ?: 6,
                period = info["period"]?.jsonPrimitive?.intOrNull ?: 30,
            )
            if (spec == null) { skipped++; null } else totpLogin(spec)
        }
        return ImportResult("Aegis", out, skipped)
    }

    // ---------------- KeePass 2 XML ----------------

    private fun importKeepassXml(t: String): ImportResult {
        val f = DocumentBuilderFactory.newInstance()
        // No external entities / DTDs: an import file must not be able to read other files.
        runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { f.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { f.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "") }
        f.isExpandEntityReferences = false
        val doc = try { f.newDocumentBuilder().parse(t.byteInputStream()) } catch (e: Exception) { throw ImportException("This XML file couldn't be read.") }
        val entries = doc.getElementsByTagName("Entry")
        val out = mutableListOf<WalletItem>()
        for (k in 0 until entries.length) {
            val entry = entries.item(k) as Element
            // Skip history copies nested inside <History>.
            if ((entry.parentNode as? Element)?.tagName == "History") continue
            val fields = mutableMapOf<String, String>()
            val strings = entry.childNodes
            for (j in 0 until strings.length) {
                val s = strings.item(j) as? Element ?: continue
                if (s.tagName != "String") continue
                val key = s.getElementsByTagName("Key").item(0)?.textContent ?: continue
                fields[key] = s.getElementsByTagName("Value").item(0)?.textContent.orEmpty()
            }
            val totp = fields["otp"] ?: fields["TOTP Seed"]?.let { seed -> Totp.parse(seed)?.toUri() }.orEmpty()
            out += WalletItem.Login(
                id(), fields["Title"].orEmpty().ifBlank { "Login" }, fields["UserName"].orEmpty(), fields["Password"].orEmpty(),
                listOfNotNull(fields["URL"]?.takeIf(String::isNotBlank)), totp, notes = fields["Notes"].orEmpty(), updatedAt = now(),
            )
        }
        return ImportResult("KeePass (XML)", out)
    }

    // ---------------- CSV (most password managers) ----------------

    private val TITLE = listOf("name", "title", "account", "item name")
    private val USER = listOf("login_username", "username", "user name", "login", "email", "user")
    private val PASS = listOf("login_password", "password", "pass")
    private val URL = listOf("login_uri", "url", "website", "urls", "uri", "web site", "hostname", "origin_url")
    private val TOTP = listOf("login_totp", "totp", "otpauth", "otp", "otpurl", "one-time password", "2fa")
    private val NOTES = listOf("notes", "note", "extra", "comments", "comment")
    private val TYPE = listOf("type")
    private val FAV = listOf("favorite", "fav")

    private fun importCsv(t: String): ImportResult {
        val rows = Csv.parse(t)
        if (rows.size < 2) throw ImportException("No entries found in this file.")
        val header = rows.first().map { it.trim().lowercase() }
        fun col(names: List<String>) = names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } }
        val cTitle = col(TITLE)
        val cUser = col(USER)
        val cPass = col(PASS)
        val cUrl = col(URL)
        val cTotp = col(TOTP)
        val cNotes = col(NOTES)
        val cType = col(TYPE)
        val cFav = col(FAV)
        if (cPass == null && cTotp == null) throw ImportException("This CSV has no password or 2FA column. Is it a password-manager export?")
        val format = when {
            "login_uri" in header -> "Bitwarden (CSV)"
            "httprealm" in header -> "Firefox"
            "group" in header && "title" in header -> "KeePassXC (CSV)"
            "otpauth" in header -> "1Password"
            "grouping" in header -> "LastPass"
            "vault" in header && "createtime" in header -> "Proton Pass"
            header == listOf("name", "url", "username", "password", "note") || header == listOf("name", "url", "username", "password") -> "Chrome / Edge / Brave"
            else -> "CSV"
        }
        var skipped = 0
        val out = rows.drop(1).mapNotNull { r ->
            fun g(c: Int?) = c?.let { r.getOrNull(it) }?.trim().orEmpty()
            val type = g(cType).lowercase()
            val notes = g(cNotes)
            val url = g(cUrl)
            val title = g(cTitle).ifBlank { url.removePrefix("https://").removePrefix("http://").substringBefore('/').ifBlank { "Login" } }
            val fav = g(cFav).let { it == "1" || it.equals("true", true) }
            when {
                type == "note" || type == "secure note" -> WalletItem.Note(id(), title, notes, favorite = fav, updatedAt = now())
                type.isNotEmpty() && type !in setOf("login", "password", "") -> { skipped++; null }
                g(cPass).isEmpty() && g(cUser).isEmpty() && g(cTotp).isEmpty() -> { skipped++; null }
                else -> WalletItem.Login(
                    id(), title, g(cUser), g(cPass),
                    url.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() },
                    g(cTotp), notes = notes, favorite = fav, updatedAt = now(),
                )
            }
        }
        return ImportResult(format, out, skipped)
    }
}
