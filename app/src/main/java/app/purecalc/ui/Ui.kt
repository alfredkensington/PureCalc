package app.purecalc.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.purecalc.R
import app.purecalc.data.HapticMode
import app.purecalc.data.NumberFormat
import app.purecalc.data.Palette
import app.purecalc.data.Prefs
import java.text.DecimalFormatSymbols

fun Context.dp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
fun Context.dpi(v: Float): Int = dp(v).toInt()
fun Context.sp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

object Fonts {
    private var regular: Typeface? = null
    private var medium: Typeface? = null
    private var semibold: Typeface? = null
    fun regular(c: Context) = regular ?: c.resources.getFont(R.font.inter_regular).also { regular = it }
    fun medium(c: Context) = medium ?: c.resources.getFont(R.font.inter_medium).also { medium = it }
    fun semibold(c: Context) = semibold ?: c.resources.getFont(R.font.inter_semibold).also { semibold = it }
}

fun roundRect(color: Int, radius: Float, strokeColor: Int = 0, strokeWidth: Int = 0) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
    if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
}

/** Rounded background with a pressed-state ripple. */
fun pressable(color: Int, pressed: Int, radius: Float): Drawable =
    RippleDrawable(ColorStateList.valueOf(pressed), roundRect(color, radius), roundRect(Color.BLACK, radius))

fun MathStyle(context: Context, palette: Palette, prefs: Prefs): MathStyle {
    val (group, point) = separators(prefs.numberFormat)
    return MathStyle(
        regular = Fonts.regular(context),
        medium = Fonts.medium(context),
        textColor = palette.text,
        secondaryColor = palette.textSecondary,
        accentColor = palette.accent,
        placeholderColor = (palette.textSecondary and 0x00FFFFFF) or 0x99000000.toInt(),
        groupSeparator = group,
        decimalSeparator = point,
    )
}

fun separators(format: NumberFormat): Pair<String, String> = when (format) {
    NumberFormat.AUTO -> {
        val sym = DecimalFormatSymbols.getInstance()
        val point = sym.decimalSeparator.toString()
        // Use the locale's decimal mark and a thin-space grouping, which is unambiguous everywhere.
        " " to point
    }
    else -> (format.group ?: "") to format.point
}

/** Applies the palette to the window: background, bars, and light/dark bar icons. */
fun Activity.applyWindowColours(p: Palette) {
    window.setBackgroundDrawable(ColorDrawable(p.background))
    @Suppress("DEPRECATION")
    window.statusBarColor = p.background
    @Suppress("DEPRECATION")
    window.navigationBarColor = p.keyboardBackground
    if (Build.VERSION.SDK_INT >= 30) {
        val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.decorView.windowInsetsController?.setSystemBarsAppearance(if (p.dark) 0 else light, light)
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (p.dark) 0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }
}

fun Activity.themeFor(p: Palette) {
    setTheme(if (p.black) R.style.Theme_PureCalc_Black else if (p.dark) R.style.Theme_PureCalc_Dark else R.style.Theme_PureCalc)
}

fun dialogBuilder(context: Context, p: Palette): AlertDialog.Builder =
    AlertDialog.Builder(context, if (p.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)

fun AlertDialog.tintButtons(p: Palette): AlertDialog {
    setOnShowListener {
        for (b in intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
            getButton(b)?.setTextColor(p.accent)
        }
    }
    return this
}

fun text(context: Context, value: CharSequence, sizeSp: Float, color: Int, face: Typeface = Fonts.regular(context)) =
    TextView(context).apply {
        text = value
        textSize = sizeSp
        setTextColor(color)
        typeface = face
    }

/** Haptic feedback that follows the user's setting. [important] keys buzz in "limited" mode too. */
class Haptics(private val view: View, private val prefs: Prefs) {
    fun key(important: Boolean = false) {
        when (prefs.haptics) {
            HapticMode.OFF -> return
            HapticMode.LIMITED -> if (!important) return
            HapticMode.EVERYWHERE -> {}
        }
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun longPress() {
        if (prefs.haptics == HapticMode.OFF) return
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun tick() {
        if (prefs.haptics != HapticMode.EVERYWHERE) return
        val ctx = view.context
        val vib: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
        val effect = if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        else VibrationEffect.createOneShot(8, VibrationEffect.DEFAULT_AMPLITUDE)
        vib?.vibrate(effect)
    }
}

/**
 * A small bar at the bottom of [host] with a message and an optional action, dismissed
 * after a few seconds - PureCalc's framework-only stand-in for a snackbar.
 */
class Snack(private val host: FrameLayout, private val palette: Palette, private val bottomOffset: () -> Int = { 0 }) {
    private var current: View? = null
    private val handler = Handler(Looper.getMainLooper())

    fun show(message: CharSequence, action: CharSequence? = null, onAction: (() -> Unit)? = null) {
        dismiss()
        val c = host.context
        val bar = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val bg = if (palette.dark) 0xFF3A3A3C.toInt() else 0xFF2C2C2E.toInt()
            background = roundRect(bg, c.dp(14f))
            elevation = c.dp(6f)
            setPadding(c.dpi(16f), c.dpi(4f), c.dpi(8f), c.dpi(4f))
            minimumHeight = c.dpi(48f)
        }
        bar.addView(text(c, message, 15f, Color.WHITE), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (action != null) {
            val btn = text(c, action, 15f, palette.accent, Fonts.semibold(c)).apply {
                setPadding(c.dpi(12f), c.dpi(10f), c.dpi(12f), c.dpi(10f))
                background = pressable(0, 0x33FFFFFF, c.dp(10f))
                setOnClickListener { onAction?.invoke(); dismiss() }
            }
            bar.addView(btn)
        }
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
            setMargins(c.dpi(12f), 0, c.dpi(12f), c.dpi(12f) + bottomOffset())
        }
        host.addView(bar, lp)
        bar.alpha = 0f
        bar.translationY = c.dp(16f)
        bar.animate().alpha(1f).translationY(0f).setDuration(180).start()
        current = bar
        handler.postDelayed({ if (current === bar) dismiss() }, 4000)
    }

    fun dismiss() {
        val v = current ?: return
        current = null
        v.animate().alpha(0f).setDuration(150).withEndAction { host.removeView(v) }.start()
    }
}

/** Monospaced face for technical text; the platform's monospace stands in for JetBrains Mono. */
val JetBrainsMonoFallback: Typeface = Typeface.MONOSPACE
