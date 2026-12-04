package io.github.temenossavant.lattice.data

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.temenossavant.lattice.LatticeApp
import io.github.temenossavant.lattice.MainActivity
import io.github.temenossavant.lattice.R
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.reminders.Reminder
import io.github.temenossavant.lattice.core.reminders.Reminders
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Local reminders for expiring cards/IDs and event-day tickets. Computed while the vault is
 * unlocked, then handed to AlarmManager. Only the time, the item id and (if the user allows it)
 * the item's label are kept outside the vault.
 */
class ReminderScheduler(private val context: Context, private val settings: SettingsStore) {
    companion object {
        const val CHANNEL = "reminders"
        const val EXTRA_ITEM = "openItem"
        private const val MAX = 24
        private const val BASE_CODE = 7000
    }

    private val alarms get() = context.getSystemService(AlarmManager::class.java)

    fun reschedule(items: List<WalletItem>) {
        cancelAll()
        if (!settings.remindersEnabled) { settings.reminderSchedule = ""; return }
        val list = Reminders.upcoming(items, LocalDateTime.now()).take(MAX)
        val lines = list.map { r ->
            val millis = r.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val label = if (settings.remindersShowNames) r.label.replace('|', ' ').replace('\n', ' ') else ""
            "$millis|${r.kind.name}|${r.itemId}|$label"
        }
        settings.reminderSchedule = lines.joinToString("\n")
        arm()
    }

    /** Re-arms alarms from the stored schedule (after a reboot). */
    fun arm() {
        val now = System.currentTimeMillis()
        settings.reminderSchedule.lines().filter { it.isNotBlank() }.forEachIndexed { i, line ->
            val millis = line.substringBefore('|').toLongOrNull() ?: return@forEachIndexed
            if (millis < now - 60_000) return@forEachIndexed
            alarms?.set(AlarmManager.RTC_WAKEUP, millis, pending(i, line))
        }
    }

    fun cancelAll() {
        for (i in 0 until MAX) {
            PendingIntent.getBroadcast(
                context, BASE_CODE + i, Intent(context, ReminderReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )?.let { alarms?.cancel(it); it.cancel() }
        }
    }

    private fun pending(i: Int, line: String) = PendingIntent.getBroadcast(
        context, BASE_CODE + i,
        Intent(context, ReminderReceiver::class.java).putExtra("line", line),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun ensureChannel() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Expiry & event reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            },
        )
    }

    fun show(line: String) {
        val parts = line.split('|', limit = 4)
        if (parts.size < 4) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel()
        val kind = runCatching { Reminder.Kind.valueOf(parts[1]) }.getOrNull() ?: return
        val itemId = parts[2]
        val label = parts[3]
        val (title, text) = when (kind) {
            Reminder.Kind.EXPIRES_SOON ->
                (if (label.isNotBlank()) "$label expires soon" else "Something in your wallet expires soon") to "Tap to check it in Lattice Wallet"
            Reminder.Kind.EVENT_TODAY ->
                (if (label.isNotBlank()) "Today: $label" else "You have a ticket for today") to "Tap to show your ticket"
        }
        val open = PendingIntent.getActivity(
            context, itemId.hashCode(),
            Intent(context, MainActivity::class.java).putExtra(EXTRA_ITEM, itemId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lattice)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_lattice)
                    .setContentTitle("Lattice Wallet").setContentText("You have a reminder").build(),
            )
            .apply { if (kind == Reminder.Kind.EVENT_TODAY) addAction(0, "Show ticket", open) }
            .build()
        context.getSystemService(NotificationManager::class.java).notify(itemId.hashCode(), n)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            val app = context.applicationContext as LatticeApp
            when (intent.action) {
                Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> app.reminders.arm()
                else -> intent.getStringExtra("line")?.let { app.reminders.show(it) }
            }
        } catch (e: Exception) {
            CrashLog.record("reminders", e)
        }
    }
}
