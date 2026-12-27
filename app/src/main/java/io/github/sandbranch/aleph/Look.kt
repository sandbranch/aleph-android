package io.github.sandbranch.aleph

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Aleph's own colors, as its iPhone app has them (`Theme.swift`). */
class Look(val dark: Boolean) {
    private fun of(light: Long, night: Long) = Color((if (dark) night else light) or 0xff000000)

    val ground = of(0xffffff, 0x16171d)
    val card = of(0xf4f4f9, 0x20212a)
    val ink = of(0x15161e, 0xe8e9f2)
    val muted = of(0x56576a, 0x9ea0b4)
    val faint = of(0x8b8da2, 0x6b6d80)
    val ghost = of(0xb4b6c6, 0x4f5061)
    val rule = of(0xe4e5ee, 0x2a2b35)
    val accent = of(0x3c4ac4, 0x8b94f5)
    val danger = of(0xb4283c, 0xf2788a)
    val code = ink.copy(alpha = 0.07f)
    val highlight = if (dark) Color(0x52dcbc33) else Color(0xccfce765)

    /** A tag's name and the ground it stands on. */
    fun tag(color: String?): Pair<Color, Color> {
        val c = tags[color]
        if (c != null) return of(c[0], c[1]) to of(c[2], c[3])
        val own = color?.takeIf { it.startsWith("#") }?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
        return (if (own != null) androidx.compose.ui.graphics.lerp(own, ink, 0.4f) else accent) to (own ?: accent).copy(alpha = 0.13f)
    }

    private companion object {
        val tags = mapOf(
            "neutral" to longArrayOf(0x525369, 0xa1a3bb, 0xececef, 0x2a2b34),
            "purple" to longArrayOf(0x6929c4, 0xc182ff, 0xeeebfb, 0x28243e),
            "cyan" to longArrayOf(0x005eb0, 0x33b1ff, 0xebf5fe, 0x222e3d),
            "teal" to longArrayOf(0x005d5d, 0x4bada8, 0xe7eeee, 0x1e282e),
            "magenta" to longArrayOf(0x9f1853, 0xff7eb6, 0xf8e9ec, 0x372935),
            "red" to longArrayOf(0xbe0026, 0xff797c, 0xffefee, 0x37252b),
            "maroon" to longArrayOf(0x570408, 0xe4847e, 0xefe5e4, 0x2e242a),
            "green" to longArrayOf(0x006b24, 0x6fdc8c, 0xe9f2ea, 0x273331),
            "blue" to longArrayOf(0x002d9c, 0x5fa5ff, 0xe4eaf7, 0x222a3e),
            "pink" to longArrayOf(0xb5135d, 0xff6aa7, 0xffeff3, 0x33222d),
            "yellow" to longArrayOf(0x805500, 0xd2a106, 0xf7f3ea, 0x312d28),
            "aqua" to longArrayOf(0x006967, 0x08bdba, 0xebf5f5, 0x223035),
        )
    }
}

val LocalLook = staticCompositionLocalOf { Look(false) }

val Sans = FontFamily(Font(R.font.geist_regular), Font(R.font.geist_italic, style = FontStyle.Italic), Font(R.font.geist_semibold, FontWeight.SemiBold), Font(R.font.geist_semibold, FontWeight.Bold))
val Serif = FontFamily(Font(R.font.source_serif, FontWeight.SemiBold))
val Mono = FontFamily(Font(R.font.geist_mono))

@Composable
fun Dressed(content: @Composable () -> Unit) {
    val look = Look(isSystemInDarkTheme())
    val base = if (look.dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = look.accent, background = look.ground, surface = look.ground, onSurface = look.ink, onBackground = look.ink,
        onSurfaceVariant = look.muted, surfaceContainerLow = look.ground, surfaceContainerHigh = look.card, surfaceContainerHighest = look.card,
        outline = look.ghost, outlineVariant = look.rule, error = look.danger, onPrimary = if (look.dark) Color(0xff15161e) else Color.White,
    )
    val text = Typography().run {
        copy(bodyLarge = TextStyle(fontFamily = Sans, fontSize = 17.sp, lineHeight = 24.sp), bodyMedium = bodyMedium.copy(fontFamily = Sans), bodySmall = bodySmall.copy(fontFamily = Sans, fontSize = 13.sp), titleLarge = titleLarge.copy(fontFamily = Sans), titleMedium = titleMedium.copy(fontFamily = Sans), labelLarge = labelLarge.copy(fontFamily = Sans))
    }
    CompositionLocalProvider(LocalLook provides look) { MaterialTheme(colors, typography = text, content = content) }
}
