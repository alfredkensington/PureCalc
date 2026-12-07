package app.purecalc

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import app.purecalc.data.ColourMode
import app.purecalc.data.HapticMode
import app.purecalc.data.HistoryStore
import app.purecalc.data.KeyboardLayoutMode
import app.purecalc.data.KeyboardSize
import app.purecalc.data.NumberFormat
import app.purecalc.data.Palette
import app.purecalc.data.VariableRepository
import app.purecalc.ui.dialogBuilder
import app.purecalc.ui.dp
import app.purecalc.ui.dpi
import app.purecalc.ui.roundRect
import app.purecalc.ui.tintButtons

class SettingsActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build()
    }

    private fun build() {
        page(getString(R.string.settings))

        sectionHeader(getString(R.string.pref_numbers))
        var g = group()
        choice(g, getString(R.string.pref_number_format), NumberFormat.entries, prefs.numberFormat,
            { if (it == NumberFormat.AUTO) getString(R.string.pref_keyboard_automatic) else it.label }) { prefs.numberFormat = it }
        toggle(g, R.string.pref_mod_positive, R.string.pref_mod_positive_on, R.string.pref_mod_positive_off, prefs.modAlwaysPositive) { prefs.modAlwaysPositive = it }
        toggle(g, R.string.pref_exact_first, R.string.pref_exact_first_on, R.string.pref_exact_first_off, prefs.exactFirst) { prefs.exactFirst = it }

        sectionHeader(getString(R.string.pref_navigation))
        g = group()
        toggle(g, R.string.pref_auto_ans, R.string.pref_auto_ans_on, R.string.pref_auto_ans_off, prefs.autoAns) { prefs.autoAns = it }
        toggle(g, R.string.pref_return_to_numbers, R.string.pref_return_to_numbers_on, R.string.pref_return_to_numbers_off, prefs.returnToNumbers) { prefs.returnToNumbers = it }
        choice(g, getString(R.string.pref_keyboard_layout), KeyboardLayoutMode.entries, prefs.keyboardLayout, {
            getString(when (it) {
                KeyboardLayoutMode.AUTOMATIC -> R.string.pref_keyboard_automatic
                KeyboardLayoutMode.DOUBLE -> R.string.pref_keyboard_double
                KeyboardLayoutMode.SINGLE -> R.string.pref_keyboard_single
                KeyboardLayoutMode.DRAGGABLE -> R.string.pref_keyboard_draggable
            })
        }) { prefs.keyboardLayout = it }
        row(g, getString(R.string.pref_variables), getString(R.string.pref_variables_summary), chevron()) {
            startActivity(Intent(this, VariablesActivity::class.java))
        }

        sectionHeader(getString(R.string.pref_look))
        g = group()
        choice(g, getString(R.string.pref_colour_mode), ColourMode.entries, prefs.colourMode, {
            getString(when (it) {
                ColourMode.SYSTEM -> R.string.pref_colour_system
                ColourMode.LIGHT -> R.string.pref_colour_light
                ColourMode.DARK -> R.string.pref_colour_dark
                ColourMode.BLACK -> R.string.pref_colour_amoled
            })
        }) { prefs.colourMode = it; recreate() }
        accentRow(g)
        choice(g, getString(R.string.pref_keyboard_size), KeyboardSize.entries, prefs.keyboardSize, {
            getString(when (it) {
                KeyboardSize.SMALL -> R.string.pref_size_small
                KeyboardSize.DEFAULT -> R.string.pref_size_default
                KeyboardSize.LARGE -> R.string.pref_size_large
            })
        }) { prefs.keyboardSize = it }
        toggle(g, R.string.pref_animations, R.string.pref_animations_on, R.string.pref_animations_off, prefs.animations) { prefs.animations = it }
        choice(g, getString(R.string.pref_haptics), HapticMode.entries, prefs.haptics, {
            getString(when (it) {
                HapticMode.OFF -> R.string.pref_haptics_off
                HapticMode.LIMITED -> R.string.pref_haptics_limited
                HapticMode.EVERYWHERE -> R.string.pref_haptics_everywhere
            })
        }) { prefs.haptics = it }

        sectionHeader("")
        g = group()
        row(g, getString(R.string.pref_reset), getString(R.string.pref_reset_summary), titleColor = palette.error) { confirmReset() }
    }

    private fun toggle(g: LinearLayout, title: Int, on: Int, off: Int, value: Boolean, set: (Boolean) -> Unit) {
        val sw = Switch(this).apply {
            isChecked = value
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(palette.accent, 0xFFF4F4F4.toInt()))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(palette.accent, palette.textSecondary))
        }
        lateinit var summary: TextView
        val r = row(g, getString(title), getString(if (value) on else off), sw) { sw.toggle() }
        summary = ((r.getChildAt(0) as LinearLayout).getChildAt(1) as TextView)
        sw.setOnCheckedChangeListener { _, checked ->
            set(checked)
            summary.text = getString(if (checked) on else off)
        }
    }

    private fun <T> choice(g: LinearLayout, title: String, options: List<T>, current: T, name: (T) -> String, set: (T) -> Unit) {
        val value = label(name(current), 17f, palette.textSecondary)
        row(g, title, null, value) {
            val labels = options.map(name).toTypedArray()
            dialogBuilder(this, palette)
                .setTitle(title)
                .setSingleChoiceItems(labels, options.indexOf(current)) { d, which ->
                    set(options[which])
                    d.dismiss()
                    recreate()
                }
                .setNegativeButton(R.string.cancel, null)
                .create().tintButtons(palette).show()
        }
    }

    private fun accentRow(g: LinearLayout) {
        val swatches = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        for (c in Palette.ACCENTS) {
            val selected = c == prefs.accent
            val dot = FrameLayout(this).apply {
                background = roundRect(c, dp(14f), if (selected) palette.text else 0, if (selected) dpi(2f) else 0)
                contentDescription = String.format("#%06X", c and 0xFFFFFF)
                setOnClickListener { prefs.accent = c; recreate() }
            }
            swatches.addView(dot, LinearLayout.LayoutParams(dpi(26f), dpi(26f)).apply { marginEnd = dpi(6f) })
        }
        val scroller = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(swatches)
        }
        val r = row(g, getString(R.string.pref_accent))
        (r.getChildAt(0) as LinearLayout).addView(scroller, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(10f) })
        r.isClickable = false
        r.background = null
    }

    private fun confirmReset() {
        dialogBuilder(this, palette)
            .setMessage(R.string.pref_reset_confirm)
            .setPositiveButton(R.string.reset) { _, _ ->
                prefs.resetAll()
                HistoryStore(this).clear()
                VariableRepository(this).clear()
                startActivity(Intent(this, CalculatorActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
                finish()
            }
            .setNegativeButton(R.string.cancel, null)
            .create().tintButtons(palette).show()
    }
}
