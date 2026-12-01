package io.github.temenossavant.lattice.data

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.time.LocalDate

/**
 * A one-page printable recovery sheet. It deliberately contains NO secrets: just restore steps,
 * where the backups live, and blank lines for the user to write their passphrase by hand.
 */
object RecoveryKit {
    fun write(out: OutputStream, folder: String?) {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()) // A4 at 72 dpi
        val c = page.canvas
        val title = Paint().apply { isAntiAlias = true; textSize = 26f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val h = Paint().apply { isAntiAlias = true; textSize = 14f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val body = Paint().apply { isAntiAlias = true; textSize = 11f; color = Color.rgb(40, 40, 40) }
        val line = Paint().apply { color = Color.rgb(150, 150, 150); strokeWidth = 0.8f }
        val accent = Paint().apply { color = Color.rgb(0, 150, 170) }

        c.drawRect(0f, 0f, 595f, 8f, accent)
        var y = 64f
        c.drawText("Lattice Wallet recovery kit", 48f, y, title); y += 22f
        c.drawText("Created ${LocalDate.now()}. Keep this sheet somewhere safe and private, like with your passport.", 48f, y, body); y += 40f

        fun para(text: String) {
            // simple word wrap to ~500pt
            val words = text.split(' ')
            var cur = ""
            for (w in words) {
                val next = if (cur.isEmpty()) w else "$cur $w"
                if (body.measureText(next) > 499f) { c.drawText(cur, 48f, y, body); y += 15f; cur = w } else cur = next
            }
            if (cur.isNotEmpty()) { c.drawText(cur, 48f, y, body); y += 15f }
            y += 6f
        }

        c.drawText("Backup passphrase", 48f, y, h); y += 18f
        para("Write it by hand. Lattice never stores it, and nobody (including the developers) can recover it.")
        repeat(3) { y += 22f; c.drawLine(48f, y, 547f, y, line) }
        y += 36f

        c.drawText("Where your backups are", 48f, y, h); y += 18f
        para("Auto-backup folder: ${folder ?: "(not set up yet; turn it on in Settings › Backup)"}")
        para("Files are named lattice-auto-YYYY-MM-DD.latticeauto (the newest 7 days are kept). One-off exports are .lattice files.")
        y += 10f

        c.drawText("How to restore", 48f, y, h); y += 18f
        listOf(
            "1. Install Lattice Wallet (F-Droid or github.com/Nils-Gaze/nfc-wallet) and create a new vault.",
            "2. Copy the newest backup file onto the phone.",
            "3. Tap Add › Import from another app, choose the file, and enter the passphrase above.",
            "4. Check your items, then turn auto-backup back on in Settings.",
        ).forEach { para(it) }
        y += 10f

        c.drawText("How it's protected", 48f, y, h); y += 18f
        para("Backups are sealed with a hybrid X25519 + ML-KEM-768 (post-quantum) key derived from your passphrase with Argon2id, then encrypted with AES-256-GCM. Without the passphrase the file is unreadable.")

        doc.finishPage(page)
        try { doc.writeTo(out) } finally { doc.close() }
    }
}
