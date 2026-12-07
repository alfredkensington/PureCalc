package app.purecalc.data

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/**
 * Runtime colour scheme. Neutral colours follow Apple's system greys; the accent is the
 * user's choice. Everything that draws reads from here so a settings change only needs
 * an activity recreate.
 */
data class Palette(
    val dark: Boolean,
    val black: Boolean,
    val accent: Int,
    val background: Int,
    val surface: Int,
    val surfaceRaised: Int,
    val keyboardBackground: Int,
    val key: Int,
    val keyPressed: Int,
    val text: Int,
    val textSecondary: Int,
    val separator: Int,
    val error: Int,
    val onAccent: Int,
) {
    companion object {
        /** Accent choices: blue, indigo, purple, pink, red, orange, yellow, green, teal, graphite. */
        val ACCENTS = intArrayOf(
            0xFF0A84FF.toInt(), 0xFF5E5CE6.toInt(), 0xFFAF52DE.toInt(), 0xFFFF375F.toInt(), 0xFFFF453A.toInt(),
            0xFFFF9F0A.toInt(), 0xFFFFC60A.toInt(), 0xFF30D158.toInt(), 0xFF40C8E0.toInt(), 0xFF8E8E93.toInt(),
        )

        fun of(context: Context, prefs: Prefs = Prefs(context)): Palette {
            val mode = prefs.colourMode
            val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val dark = when (mode) {
                ColourMode.SYSTEM -> systemDark
                ColourMode.LIGHT -> false
                ColourMode.DARK, ColourMode.BLACK -> true
            }
            val black = mode == ColourMode.BLACK
            val accent = prefs.accent
            return if (!dark) Palette(
                dark = false, black = false, accent = accent,
                background = 0xFFF2F2F7.toInt(),
                surface = Color.WHITE,
                surfaceRaised = Color.WHITE,
                keyboardBackground = 0xFFE5E5EA.toInt(),
                key = Color.WHITE,
                keyPressed = 0xFFD1D1D6.toInt(),
                text = 0xFF1C1C1E.toInt(),
                textSecondary = 0xFF6C6C70.toInt(),
                separator = 0x4A3C3C43,
                error = 0xFFD70015.toInt(),
                onAccent = onColour(accent),
            ) else Palette(
                dark = true, black = black, accent = accent,
                background = if (black) Color.BLACK else 0xFF000000.toInt(),
                surface = if (black) Color.BLACK else 0xFF1C1C1E.toInt(),
                surfaceRaised = if (black) 0xFF0E0E10.toInt() else 0xFF2C2C2E.toInt(),
                keyboardBackground = if (black) Color.BLACK else 0xFF1C1C1E.toInt(),
                key = if (black) 0xFF121214.toInt() else 0xFF3A3A3C.toInt(),
                keyPressed = if (black) 0xFF2C2C2E.toInt() else 0xFF545458.toInt(),
                text = Color.WHITE,
                textSecondary = 0xFFAEAEB2.toInt(),
                separator = 0x5C545458,
                error = 0xFFFF6961.toInt(),
                onAccent = onColour(accent),
            )
        }

        /** White on the accent unless it fails WCAG's 3:1 for large text (e.g. yellow), then black. */
        fun onColour(c: Int): Int {
            fun lin(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
            val l = 0.2126 * lin(Color.red(c)) + 0.7152 * lin(Color.green(c)) + 0.0722 * lin(Color.blue(c))
            return if (1.05 / (l + 0.05) >= 3.0) Color.WHITE else Color.BLACK
        }
    }
}
