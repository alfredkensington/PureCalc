package app.purecalc

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import app.purecalc.core.model.VariableCatalog
import app.purecalc.ui.Fonts
import app.purecalc.ui.dp
import app.purecalc.ui.dpi
import app.purecalc.ui.pressable
import app.purecalc.ui.roundRect

/** First-run setup: welcome, what the calculator is mainly for, and the no-warranty notice. */
class IntroActivity : BaseActivity() {

    private enum class Purpose { EVERYDAY, SCIENCE, MATHS }
    private var purpose = Purpose.EVERYDAY
    private var step = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        step = savedInstanceState?.getInt("step") ?: 0
        savedInstanceState?.getString("purpose")?.let { p -> purpose = Purpose.entries.first { it.name == p } }
        show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("step", step)
        outState.putString("purpose", purpose.name)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (step > 0) { step--; show() } else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun show() {
        when (step) {
            0 -> {
                page(getString(R.string.intro_welcome), showBack = false)
                paragraph(getString(R.string.intro_welcome_text))
                spacer()
                primary(getString(R.string.next)) { step = 1; show() }
            }
            1 -> {
                page(getString(R.string.intro_purpose_title), showBack = false)
                for ((p, title, text) in listOf(
                    Triple(Purpose.EVERYDAY, R.string.purpose_everyday, R.string.purpose_everyday_text),
                    Triple(Purpose.SCIENCE, R.string.purpose_science, R.string.purpose_science_text),
                    Triple(Purpose.MATHS, R.string.purpose_maths, R.string.purpose_maths_text),
                )) option(p, getString(title), getString(text))
                spacer()
                primary(getString(R.string.next)) { step = 2; show() }
            }
            else -> {
                page(getString(R.string.intro_liability_title), showBack = false)
                paragraph(getString(R.string.intro_liability_text))
                spacer()
                primary(getString(R.string.intro_agree)) { finishSetup() }
            }
        }
    }

    private fun option(p: Purpose, title: String, text: String) {
        val selected = p == purpose
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(14f), dpi(16f), dpi(14f))
            background = roundRect(palette.surfaceRaised, dp(14f), if (selected) palette.accent else palette.separator, dpi(if (selected) 2f else 1f))
            addView(label(title, 17f, palette.text, Fonts.semibold(this@IntroActivity)))
            addView(label(text, 14f, palette.textSecondary).apply { setPadding(0, dpi(3f), 0, 0) })
            setOnClickListener { purpose = p; show() }
        }
        content.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(10f) })
    }

    private fun spacer() = content.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

    private fun primary(text: String, onClick: () -> Unit) {
        val b = TextView(this).apply {
            this.text = text
            gravity = Gravity.CENTER
            textSize = 17f
            typeface = Fonts.semibold(this@IntroActivity)
            setTextColor(palette.onAccent)
            background = pressable(palette.accent, palette.keyPressed, dp(14f))
            setOnClickListener { onClick() }
        }
        content.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(52f)).apply { topMargin = dpi(24f) })
    }

    private fun finishSetup() {
        when (purpose) {
            Purpose.EVERYDAY -> {}
            Purpose.SCIENCE -> prefs.keyboardVariables = VariableCatalog.naturalSciencesKeyboard
            Purpose.MATHS -> prefs.exactFirst = true
        }
        prefs.introDone = true
        startActivity(Intent(this, CalculatorActivity::class.java))
        finish()
    }
}
