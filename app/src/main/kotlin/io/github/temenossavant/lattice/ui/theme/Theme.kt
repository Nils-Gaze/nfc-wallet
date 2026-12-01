package io.github.temenossavant.lattice.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.lerp
import io.github.temenossavant.lattice.data.Accent
import io.github.temenossavant.lattice.data.ThemeMode

/** Extra look-and-feel knobs that Material's ColorScheme doesn't cover. */
data class WalletStyle(
    val neon: Boolean,
    val dark: Boolean,
    val cardShape: Shape,
    val tileShape: Shape,
    val glowA: Color,
    val glowB: Color,
    val headingFont: FontFamily,
    val scanlines: Boolean,
)

val LocalWalletStyle = staticCompositionLocalOf {
    WalletStyle(false, false, RoundedCornerShape(20.dp), RoundedCornerShape(18.dp), Color.Transparent, Color.Transparent, FontFamily.Default, false)
}

private val CleanLight = lightColorScheme(
    primary = Color(0xFF2F5BFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3E9FF),
    onPrimaryContainer = Color(0xFF0A1C66),
    secondary = Color(0xFF5B6475),
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF111318),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111318),
    surfaceVariant = Color(0xFFECEEF2),
    onSurfaceVariant = Color(0xFF5B6270),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF7F8FA),
    outline = Color(0xFFD5D9E0),
    outlineVariant = Color(0xFFE6E8EC),
    error = Color(0xFFD92D20),
)

private val CleanDark = darkColorScheme(
    primary = Color(0xFF8AA6FF),
    onPrimary = Color(0xFF07122F),
    primaryContainer = Color(0xFF1C2A55),
    onPrimaryContainer = Color(0xFFDCE4FF),
    secondary = Color(0xFFA3ABBA),
    background = Color(0xFF0D0F14),
    onBackground = Color(0xFFEEF0F4),
    surface = Color(0xFF16191F),
    onSurface = Color(0xFFEEF0F4),
    surfaceVariant = Color(0xFF1E222A),
    onSurfaceVariant = Color(0xFF9AA2B1),
    surfaceContainer = Color(0xFF16191F),
    surfaceContainerHigh = Color(0xFF1E222A),
    outline = Color(0xFF2E333D),
    outlineVariant = Color(0xFF242830),
    error = Color(0xFFFF6B5E),
)

val NeonCyan = Color(0xFF00E5FF)
val NeonMagenta = Color(0xFFFF3D7F)
val NeonYellow = Color(0xFFF3E600)

private val Neon = darkColorScheme(
    primary = NeonCyan,
    onPrimary = Color(0xFF00141A),
    primaryContainer = Color(0xFF062C36),
    onPrimaryContainer = NeonCyan,
    secondary = NeonMagenta,
    onSecondary = Color(0xFF1A0010),
    tertiary = NeonYellow,
    onTertiary = Color(0xFF1A1800),
    background = Color(0xFF07070C),
    onBackground = Color(0xFFE6F7FF),
    surface = Color(0xFF0E0D16),
    onSurface = Color(0xFFE6F7FF),
    surfaceVariant = Color(0xFF16142A),
    onSurfaceVariant = Color(0xFF8C93C0),
    surfaceContainer = Color(0xFF0E0D16),
    surfaceContainerHigh = Color(0xFF16142A),
    outline = Color(0xFF2B2752),
    outlineVariant = Color(0xFF1F1C3C),
    error = Color(0xFFFF4D6D),
)

private fun typography(heading: FontFamily, neon: Boolean): Typography {
    val base = Typography()
    val track = if (neon) 1.2.sp else 0.sp
    fun TextStyle.h(weight: FontWeight) = copy(fontFamily = heading, fontWeight = weight, letterSpacing = track)
    return base.copy(
        displaySmall = base.displaySmall.h(FontWeight.Bold),
        headlineLarge = base.headlineLarge.h(FontWeight.Bold),
        headlineMedium = base.headlineMedium.h(FontWeight.Bold),
        headlineSmall = base.headlineSmall.h(FontWeight.SemiBold),
        titleLarge = base.titleLarge.h(FontWeight.SemiBold),
        titleMedium = base.titleMedium.h(FontWeight.SemiBold),
        labelLarge = base.labelLarge.h(FontWeight.SemiBold),
        labelMedium = base.labelMedium.copy(fontFamily = heading, letterSpacing = track),
    )
}

@Composable
fun LatticeTheme(mode: ThemeMode, accent: Accent = Accent.DEFAULT, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val neon = mode == ThemeMode.NEON
    val dark = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.NEON -> true
    }
    val baseScheme: ColorScheme = when {
        neon -> Neon
        dark -> CleanDark
        else -> CleanLight
    }
    val a1 = Color(accent.primary)
    val a2 = Color(accent.secondary)
    val scheme = when {
        accent == Accent.DEFAULT -> baseScheme
        neon -> baseScheme.copy(primary = a1, onPrimary = Color(0xFF0A0A10), onPrimaryContainer = a1, secondary = a2)
        dark -> baseScheme.copy(primary = a1, onPrimary = Color(0xFF0A0A10), primaryContainer = lerp(a1, Color.Black, 0.7f), onPrimaryContainer = lerp(a1, Color.White, 0.6f))
        // Bright accents get darkened on a white background so text stays readable.
        else -> lerp(a1, Color.Black, 0.35f).let { p ->
            baseScheme.copy(primary = p, onPrimary = Color.White, primaryContainer = lerp(a1, Color.White, 0.8f), onPrimaryContainer = lerp(a1, Color.Black, 0.6f))
        }
    }
    val style = if (neon) {
        WalletStyle(
            neon = true, dark = true,
            cardShape = CutCornerShape(topEnd = 22.dp, bottomStart = 22.dp, topStart = 4.dp, bottomEnd = 4.dp),
            tileShape = CutCornerShape(topEnd = 14.dp, bottomStart = 14.dp),
            glowA = if (accent == Accent.DEFAULT) NeonCyan else a1,
            glowB = if (accent == Accent.DEFAULT) NeonMagenta else a2,
            headingFont = FontFamily.Monospace,
            scanlines = true,
        )
    } else {
        WalletStyle(
            neon = false, dark = dark,
            cardShape = RoundedCornerShape(20.dp),
            tileShape = RoundedCornerShape(18.dp),
            glowA = Color.Transparent, glowB = Color.Transparent,
            headingFont = FontFamily.SansSerif,
            scanlines = false,
        )
    }
    CompositionLocalProvider(LocalWalletStyle provides style) {
        MaterialTheme(colorScheme = scheme, typography = typography(style.headingFont, neon), content = content)
    }
}
