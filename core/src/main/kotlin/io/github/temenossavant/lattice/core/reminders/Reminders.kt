package io.github.temenossavant.lattice.core.reminders

import io.github.temenossavant.lattice.core.model.WalletItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * Works out when to nudge the user. The notification text never contains card details:
 * only the item's own label, which the user can turn off (see app Settings).
 */
data class Reminder(val itemId: String, val kind: Kind, val at: LocalDateTime, val label: String) {
    enum class Kind { EXPIRES_SOON, EVENT_TODAY }
}

object Reminders {
    private val patterns = listOf("yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd", "dd.MM.yyyy", "yyyy/MM/dd")

    /** Lenient date parser for the free-text date fields. Ambiguous formats like 03/04/2027 are ignored. */
    fun parse(text: String): LocalDateTime? {
        val t = text.trim()
        if (t.isEmpty()) return null
        for (p in patterns) {
            val f = DateTimeFormatter.ofPattern(p)
            runCatching { return LocalDateTime.parse(t, f) }
            runCatching { return LocalDate.parse(t, f).atStartOfDay() }
        }
        return null
    }

    /** Reminders between now and [horizonDays] from now. Expiry warnings fire [warnDays] ahead, at 10:00. */
    fun upcoming(items: List<WalletItem>, now: LocalDateTime, warnDays: Long = 30, horizonDays: Long = 400): List<Reminder> {
        val out = mutableListOf<Reminder>()
        val horizon = now.plusDays(horizonDays)
        fun expiry(item: WalletItem, ends: LocalDate) {
            val at = ends.minusDays(warnDays).atTime(10, 0)
            val fire = if (at.isBefore(now) && ends.isAfter(now.toLocalDate())) now.plusMinutes(1) else at
            if (!fire.isBefore(now) && fire.isBefore(horizon)) out += Reminder(item.id, Reminder.Kind.EXPIRES_SOON, fire, item.label)
        }
        for (item in items) when (item) {
            is WalletItem.PaymentCard -> {
                val m = item.expiryMonth; val y = item.expiryYear
                if (m != null && y != null && m in 1..12) expiry(item, YearMonth.of(y, m).atEndOfMonth())
            }
            is WalletItem.IdDocument -> parse(item.expiryDate)?.let { expiry(item, it.toLocalDate()) }
            is WalletItem.Pass -> parse(item.validFrom)?.let { start ->
                // Morning of the event (08:00), or 3 hours before if it starts earlier than 11:00.
                val at = if (start.hour in 1..10) start.minusHours(3) else start.toLocalDate().atTime(8, 0)
                if (at.isAfter(now) && at.isBefore(horizon)) out += Reminder(item.id, Reminder.Kind.EVENT_TODAY, at, item.label)
            }
            else -> {}
        }
        return out.sortedBy { it.at }
    }
}
