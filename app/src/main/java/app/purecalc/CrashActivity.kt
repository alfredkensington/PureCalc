package app.purecalc

import android.content.Intent
import android.os.Bundle
import android.widget.HorizontalScrollView
import app.purecalc.data.HistoryStore
import app.purecalc.data.VariableRepository
import app.purecalc.ui.JetBrainsMonoFallback

/** Shown after a crash: lets the user retry, or reset PureCalc if the crash keeps happening. */
class CrashActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page(getString(R.string.crash_title), showBack = false)
        paragraph(getString(R.string.crash_text))
        sectionHeader("")
        val g = group()
        row(g, getString(R.string.crash_continue), titleColor = palette.accent) { restart() }
        row(g, getString(R.string.crash_reset), titleColor = palette.error) {
            Prefs(this).resetAll()
            HistoryStore(this).clear()
            VariableRepository(this).clear()
            restart()
        }
        sectionHeader(getString(R.string.crash_details))
        val trace = PureCalcApp.pendingCrash(this) ?: ""
        val scroll = HorizontalScrollView(this)
        scroll.addView(label(trace, 11f, palette.textSecondary, JetBrainsMonoFallback).apply { setPadding(32, 8, 32, 8) })
        content.addView(scroll)
    }

    private fun restart() {
        PureCalcApp.acknowledgeCrash(this)
        startActivity(Intent(this, CalculatorActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

private typealias Prefs = app.purecalc.data.Prefs
