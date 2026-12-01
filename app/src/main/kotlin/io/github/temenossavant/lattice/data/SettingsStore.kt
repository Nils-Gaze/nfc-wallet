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

/** Non-secret preferences only. Nothing about your cards is stored here. */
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

    fun setTheme(t: ThemeMode) {
        prefs.edit().putString("theme", t.name).apply()
        _theme.value = t
    }

    fun setLockDelay(d: LockDelay) {
        prefs.edit().putString("lockDelay", d.name).apply()
        _lockDelay.value = d
    }
}
