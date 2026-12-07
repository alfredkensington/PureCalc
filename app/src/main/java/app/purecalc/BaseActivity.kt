package app.purecalc

import android.app.Activity
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.purecalc.data.Palette
import app.purecalc.data.Prefs
import app.purecalc.keyboard.IconView
import app.purecalc.ui.Fonts
import app.purecalc.ui.applyWindowColours
import app.purecalc.ui.dp
import app.purecalc.ui.dpi
import app.purecalc.ui.pressable
import app.purecalc.ui.roundRect
import app.purecalc.ui.themeFor

/**
 * Shared scaffolding for the secondary screens: a large title in the iOS settings style,
 * grouped rounded sections, and rows with a title, summary and optional trailing view.
 */
abstract class BaseActivity : Activity() {
    protected lateinit var prefs: Prefs
    protected lateinit var palette: Palette
    protected lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        palette = Palette.of(this, prefs)
        themeFor(palette)
        super.onCreate(savedInstanceState)
        applyWindowColours(palette)
        @Suppress("DEPRECATION")
        window.navigationBarColor = palette.background
    }

    /** Sets up the page and returns the column that sections go into. */
    protected fun page(title: CharSequence, showBack: Boolean = true): LinearLayout {
        val scroll = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(palette.background) }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(8f), dpi(16f), dpi(32f))
        }
        if (showBack) {
            val back = TextView(this).apply {
                text = "‹  " + getString(R.string.back)
                setTextColor(palette.accent)
                textSize = 17f
                typeface = Fonts.regular(this@BaseActivity)
                setPadding(dpi(4f), dpi(10f), dpi(12f), dpi(10f))
                background = pressable(0, palette.keyPressed, dp(8f))
                setOnClickListener { finish() }
            }
            content.addView(back, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        content.addView(TextView(this).apply {
            text = title
            setTextColor(palette.text)
            textSize = 32f
            typeface = Fonts.semibold(this@BaseActivity)
            setPadding(dpi(4f), dpi(4f), 0, dpi(12f))
        })
        scroll.addView(content)
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            val (top, bottom) = if (Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                i.top to i.bottom
            } else @Suppress("DEPRECATION") (insets.systemWindowInsetTop to insets.systemWindowInsetBottom)
            v.setPadding(0, top, 0, bottom)
            insets
        }
        setContentView(scroll)
        return content
    }

    protected fun sectionHeader(text: CharSequence) {
        content.addView(TextView(this).apply {
            this.text = text.toString().uppercase()
            setTextColor(palette.textSecondary)
            textSize = 13f
            typeface = Fonts.regular(this@BaseActivity)
            letterSpacing = 0.02f
            setPadding(dpi(16f), dpi(20f), dpi(16f), dpi(6f))
        })
    }

    /** A rounded group; add rows to it with [row]. */
    protected fun group(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundRect(palette.surfaceRaised, dp(12f))
        clipToOutline = true
        content.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    protected fun row(
        group: LinearLayout,
        title: CharSequence,
        summary: CharSequence? = null,
        trailing: View? = null,
        titleColor: Int = palette.text,
        onClick: (() -> Unit)? = null,
    ): LinearLayout {
        if (group.childCount > 0) {
            group.addView(View(this).apply { setBackgroundColor(palette.separator) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { marginStart = dpi(16f) })
        }
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dpi(48f)
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(10f))
            if (onClick != null) {
                background = pressable(0, palette.keyPressed, 0f)
                setOnClickListener { onClick() }
            }
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label(title, 17f, titleColor))
        summary?.let { texts.addView(label(it, 13f, palette.textSecondary).apply { setPadding(0, dpi(2f), 0, 0) }) }
        r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        trailing?.let { r.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dpi(12f) }) }
        group.addView(r)
        return r
    }

    protected fun label(text: CharSequence, size: Float, color: Int, face: Typeface = Fonts.regular(this)) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        typeface = face
    }

    protected fun paragraph(text: CharSequence) {
        content.addView(label(text, 15f, palette.textSecondary).apply {
            setPadding(dpi(16f), dpi(4f), dpi(16f), dpi(4f))
            setLineSpacing(0f, 1.2f)
        })
    }

    protected fun chevron() = IconView(this, IconView.Icon.CHEVRON_DOWN, palette.textSecondary).apply {
        rotation = -90f
        layoutParams = FrameLayout.LayoutParams(dpi(16f), dpi(16f))
        minimumWidth = dpi(16f)
        minimumHeight = dpi(16f)
    }
}
