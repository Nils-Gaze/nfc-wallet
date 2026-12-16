package io.github.temenossavant.lattice.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val title: String, val subtitle: String) {
    SYSTEM("Clean", "Follows your system light/dark setting"),
    LIGHT("Clean light", "Bright and minimal"),
    DARK("Clean dark", "Soft dark greys"),
    NEON("Neon", "Night-mode cyberpunk: cyan, magenta, scanlines"),
}

/** Lock delay after the app leaves the screen. */
enum class LockDelay(val title: String, val millis: Long) {
    IMMEDIATE("Immediately", 0),
    SEC_30("After 30 seconds", 30_000),
    MIN_2("After 2 minutes", 120_000),
}

/** Accent colour presets (ARGB). Neon uses the pair; Clean uses the first. */
enum class Accent(val title: String, val primary: Long, val secondary: Long) {
    DEFAULT("Default", 0, 0),
    CYAN("Cyan / magenta", 0xFF00E5FF, 0xFFFF3D7F),
    LIME("Acid lime", 0xFFB6FF3B, 0xFF00E5FF),
    AMBER("Amber", 0xFFFFB300, 0xFFFF3D7F),
    VIOLET("Violet", 0xFFB388FF, 0xFF00E5FF),
    RED("Signal red", 0xFFFF3B3B, 0xFFF3E600),
    TEAL("Teal", 0xFF14B8A6, 0xFFB388FF),
}

/**
 * Non-secret preferences only. Nothing about your cards is stored here. The auto-backup
 * public key and PIN hashes are not secrets (they can't be reversed into the passphrase/PIN
 * without brute force against Argon2id).
 */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(
        runCatching { ThemeMode.valueOf(prefs.getString("theme", null) ?: "") }.getOrDefault(ThemeMode.SYSTEM),
    )
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    private val _lockDelay = MutableStateFlow(
        runCatching { LockDelay.valueOf(prefs.getString("lockDelay", null) ?: "") }.getOrDefault(LockDelay.IMMEDIATE),
    )
    val lockDelay: StateFlow<LockDelay> = _lockDelay.asStateFlow()

    private val _accent = MutableStateFlow(
        runCatching { Accent.valueOf(prefs.getString("accent", null) ?: "") }.getOrDefault(Accent.DEFAULT),
    )
    val accent: StateFlow<Accent> = _accent.asStateFlow()

    private val _publicMode = MutableStateFlow(prefs.getBoolean("publicMode", false))
    /** Public mode: everything is scrambled until you press and hold it. */
    val publicMode: StateFlow<Boolean> = _publicMode.asStateFlow()

    fun setPublicMode(on: Boolean) {
        prefs.edit().putBoolean("publicMode", on).apply()
        _publicMode.value = on
    }

    fun setAccent(a: Accent) {
        prefs.edit().putString("accent", a.name).apply()
        _accent.value = a
    }

    // ---- simple typed accessors ----
    private fun bytes(k: String): ByteArray? = prefs.getString(k, null)?.let { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }
    private fun putBytes(k: String, v: ByteArray?) =
        prefs.edit().apply { if (v == null) remove(k) else putString(k, android.util.Base64.encodeToString(v, android.util.Base64.NO_WRAP)) }.apply()

    // Auto-backup
    var backupTreeUri: String?
        get() = prefs.getString("backupTree", null)
        set(v) = prefs.edit().putString("backupTree", v).apply()
    var backupSalt: ByteArray?
        get() = bytes("backupSalt")
        set(v) = putBytes("backupSalt", v)
    var backupPublicKey: ByteArray?
        get() = bytes("backupPub")
        set(v) = putBytes("backupPub", v)
    var backupMemKiB: Int
        get() = prefs.getInt("backupMem", 64 * 1024)
        set(v) = prefs.edit().putInt("backupMem", v).apply()
    var backupIterations: Int
        get() = prefs.getInt("backupIt", 3)
        set(v) = prefs.edit().putInt("backupIt", v).apply()
    var lastBackupAt: Long
        get() = prefs.getLong("lastBackup", 0)
        set(v) = prefs.edit().putLong("lastBackup", v).apply()
    /** Folder shared with a computer for sync (see PhoneSync). The sync keys live in the vault, not here. */
    var syncTreeUri: String?
        get() = prefs.getString("syncTree", null)
        set(v) = prefs.edit().apply { if (v == null) remove("syncTree") else putString("syncTree", v) }.apply()
    var lastSyncAt: Long
        get() = prefs.getLong("lastSync", 0)
        set(v) = prefs.edit().putLong("lastSync", v).apply()
    val autoBackupEnabled get() = backupTreeUri != null && backupPublicKey != null && backupSalt != null

    fun disableAutoBackup() {
        prefs.edit().remove("backupTree").remove("backupSalt").remove("backupPub").remove("lastBackup").apply()
    }

    // App PIN + panic PIN
    var pinSalt: ByteArray?
        get() = bytes("pinSalt")
        set(v) = putBytes("pinSalt", v)
    var pinHash: ByteArray?
        get() = bytes("pinHash")
        set(v) = putBytes("pinHash", v)
    var duressHash: ByteArray?
        get() = bytes("duressHash")
        set(v) = putBytes("duressHash", v)
    val pinEnabled get() = pinSalt != null && pinHash != null

    // Reminders
    var remindersEnabled: Boolean
        get() = prefs.getBoolean("reminders", true)
        set(v) = prefs.edit().putBoolean("reminders", v).apply()
    var remindersShowNames: Boolean
        get() = prefs.getBoolean("remindersNames", false)
        set(v) = prefs.edit().putBoolean("remindersNames", v).apply()
    var reminderSchedule: String
        get() = prefs.getString("reminderSchedule", "") ?: ""
        set(v) = prefs.edit().putString("reminderSchedule", v).apply()

    // Quick access (widget / tile): only the item id is stored, never its contents.
    /** Yes/no only: whether the real vault has a licence/ID/passport usable for name & address autofill. */
    var hasIdentity: Boolean
        get() = prefs.getBoolean("hasIdentity", false)
        set(v) = prefs.edit().putBoolean("hasIdentity", v).apply()

    var quickItemId: String?
        get() = prefs.getString("quickItem", null)
        set(v) = prefs.edit().putString("quickItem", v).apply()

    fun setTheme(t: ThemeMode) {
        prefs.edit().putString("theme", t.name).apply()
        _theme.value = t
    }

    fun setLockDelay(d: LockDelay) {
        prefs.edit().putString("lockDelay", d.name).apply()
        _lockDelay.value = d
    }
}
