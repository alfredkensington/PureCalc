package app.purecalc.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.content.res.ColorStateList
import app.purecalc.R
import app.purecalc.core.engine.AngleMode
import app.purecalc.core.model.Atom
import app.purecalc.core.model.BigOp
import app.purecalc.core.model.BigOpKind
import app.purecalc.core.model.Binomial
import app.purecalc.core.model.Derivative
import app.purecalc.core.model.Func
import app.purecalc.core.model.FuncKind
import app.purecalc.core.model.Integral
import app.purecalc.core.model.Log
import app.purecalc.core.model.Matrix
import app.purecalc.core.model.NthRoot
import app.purecalc.core.model.Op
import app.purecalc.core.model.OpKind
import app.purecalc.core.model.Power
import app.purecalc.core.model.Row
import app.purecalc.core.model.Sqrt
import app.purecalc.core.model.Sym
import app.purecalc.core.model.VarRef
import app.purecalc.data.Palette
import app.purecalc.data.Prefs
import app.purecalc.ui.Fonts
import app.purecalc.ui.Haptics
import app.purecalc.ui.MathStyle
import app.purecalc.ui.MathView
import app.purecalc.ui.dp
import app.purecalc.ui.dpi
import app.purecalc.ui.pressable
import app.purecalc.ui.roundRect
import kotlin.math.abs

/** What the keyboard asks its host to do. Key ids are listed in [KeyboardView]. */
interface KeyboardListener {
    /** [withAns]: the key was long-pressed, so ANS goes in as its left operand / argument. */
    fun onKey(id: String, withAns: Boolean)
    fun onCursorMove(direction: Direction)
    fun onAngleModeChanged(mode: AngleMode)

    enum class Direction { LEFT, RIGHT, UP, DOWN }
}

enum class Section { NUMBERS, OPERATORS, TRIG, ADVANCED, VARIABLES, MORE }

/**
 * The tabbed maths keyboard: a header with six section tabs above a key grid. Keys are
 * identified by string ids (digits, "enter", "sqrt", "var:usr_x", ...) and reported to a
 * [KeyboardListener]. Swiping across the keys moves the cursor instead of pressing a key.
 */
@SuppressLint("ViewConstructor")
class KeyboardView(
    context: Context,
    private val palette: Palette,
    private val prefs: Prefs,
    private val mathStyle: MathStyle,
    private val listener: KeyboardListener,
    initial: Section,
) : LinearLayout(context) {

    private val scale = prefs.keyboardSize.scale
    private val keyH = context.dp(54f) * scale
    private val gap = context.dpi(5f)
    private val radius = context.dp(9f)
    private val haptics = Haptics(this, prefs)
    private val tabs = HashMap<Section, TextView>()
    private val sectionHost = FrameLayout(context)
    private val sections = HashMap<Section, View>()
    var section: Section = initial
        private set

    private var enterKey: View? = null
    private var cancelKey: View? = null
    private var radButton: TextView? = null
    private var degButton: TextView? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(palette.keyboardBackground)
        setPadding(gap, gap, gap, gap)
        addView(header(), LayoutParams(LayoutParams.MATCH_PARENT, (context.dp(38f) * scale).toInt()))
        addView(sectionHost, LayoutParams(LayoutParams.MATCH_PARENT, (keyH * 4 + gap * 4).toInt()))
        show(initial)
    }

    // ------------------------------------------------------------------ header

    private fun header(): View {
        val row = LinearLayout(context).apply { orientation = HORIZONTAL }
        val labels = listOf(
            Section.NUMBERS to context.getString(R.string.tab_numbers),
            Section.OPERATORS to context.getString(R.string.tab_operators),
            Section.TRIG to context.getString(R.string.tab_trig),
            Section.ADVANCED to context.getString(R.string.tab_advanced),
            Section.VARIABLES to context.getString(R.string.tab_variables),
            Section.MORE to context.getString(R.string.more),
        )
        for ((s, label) in labels) {
            val t = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 14f * scale
                typeface = Fonts.medium(context)
                isSingleLine = true
                setOnClickListener { haptics.key(); show(s) }
                contentDescription = label
            }
            tabs[s] = t
            row.addView(t, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(gap / 2, 0, gap / 2, gap) })
        }
        return row
    }

    fun show(s: Section) {
        section = s
        for ((sec, t) in tabs) {
            val on = sec == s
            t.setTextColor(if (on) palette.onAccent else palette.text)
            t.background = if (on) roundRect(palette.accent, radius) else pressable(Color.TRANSPARENT, palette.keyPressed, radius)
        }
        sectionHost.removeAllViews()
        val v = if (s == Section.VARIABLES) buildVariables() else sections.getOrPut(s) { build(s) }
        sectionHost.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    /** Rebuilds sections that depend on settings (variables, angle mode). */
    fun refresh() {
        updateAngleButtons()
        if (section == Section.VARIABLES) show(Section.VARIABLES)
    }

    // ------------------------------------------------------------------ keys

    private data class Key(
        val id: String,
        val label: String? = null,
        val icon: Row? = null,
        val longPressAns: Boolean = false,
        val kind: Kind = Kind.NORMAL,
        val description: String? = null,
    )

    private enum class Kind { NORMAL, DIGIT, OPERATOR, ACCENT }

    private fun row(vararg atoms: Atom) = Row(atoms.toList())

    private fun build(s: Section): View = when (s) {
        Section.NUMBERS -> buildNumbers()
        Section.OPERATORS -> grid(listOf(
            Key("(", "("), Key(")", ")"), Key("pi", "π"), Key("e", "e"),
            Key("sq", icon = row(Sym("□"), Power(Row.of("2"))), longPressAns = true, description = "squared"),
            Key("pow", icon = Row(listOf(Sym("□"), Power(Row()))), longPressAns = true, description = "power"),
            Key("sqrt", icon = row(Sqrt()), longPressAns = true, description = "square root"),
            Key("root", icon = row(NthRoot()), longPressAns = true, description = "nth root"),
            Key("ln", "ln", longPressAns = true),
            Key("log", icon = row(Log()), longPressAns = true, description = "logarithm"),
            Key("pow10", icon = Row(listOf(Sym("1"), Sym("0"), Power(Row()))), longPressAns = true, description = "ten to the power"),
            Key("ans", "ANS", kind = Kind.ACCENT),
        ))
        Section.TRIG -> buildTrig()
        Section.ADVANCED -> grid(listOf(
            Key("sum", icon = row(BigOp(BigOpKind.SUM)), longPressAns = true, description = "sum"),
            Key("prod", icon = row(BigOp(BigOpKind.PRODUCT)), longPressAns = true, description = "product"),
            Key("binom", icon = row(Binomial()), longPressAns = true, description = "binomial coefficient"),
            Key("fact", icon = Row(listOf(Sym("□"), Sym("!"))), longPressAns = true, description = "factorial"),
            Key("int", icon = row(Integral()), longPressAns = true, description = "integral"),
            Key("deriv", icon = row(Derivative()), longPressAns = true, description = "derivative"),
            Key("mod", "mod", longPressAns = true),
            Key("i", "i"),
            Key("mat", icon = row(Matrix(2, 2)), longPressAns = false, description = "matrix"),
            Key("inv", icon = Row(listOf(Sym("□"), Power(Row(listOf(Op(OpKind.MINUS), Sym("1")))))), longPressAns = true, description = "inverse"),
            Key("transpose", icon = Row(listOf(Sym("□"), Power(Row.of("T")))), longPressAns = true, description = "transpose"),
            Key("det", "det", longPressAns = true),
        ))
        Section.VARIABLES -> buildVariables()
        Section.MORE -> buildMore()
    }

    private fun keyView(k: Key, small: Boolean = false): View {
        val c = context
        val bg = when (k.kind) {
            Kind.ACCENT -> pressable(palette.accent, palette.keyPressed, radius)
            else -> pressable(palette.key, palette.keyPressed, radius)
        }
        val fg = when (k.kind) {
            Kind.ACCENT -> palette.onAccent
            Kind.OPERATOR -> palette.accent
            else -> palette.text
        }
        val v: View = if (k.icon != null) {
            val style = MathStyle(mathStyle.regular, mathStyle.medium, fg, fg, fg, (fg and 0x00FFFFFF) or 0x8C000000.toInt())
            FrameLayout(c).apply {
                val mv = MathView(c, style, c.dp(if (k.id in BIG_ICONS) 15f else 19f) * scale, editing = true)
                mv.setRow(k.icon)
                addView(mv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            }
        } else if (k.id == "back") {
            IconView(c, IconView.Icon.BACKSPACE, fg).apply { setPadding(0, c.dpi(12f * scale), 0, c.dpi(12f * scale)) }
        } else {
            TextView(c).apply {
                text = k.label
                gravity = Gravity.CENTER
                setTextColor(fg)
                isSingleLine = true
                typeface = if (k.kind == Kind.DIGIT) Fonts.regular(c) else Fonts.medium(c)
                fontFeatureSettings = "'cv05'"
                textSize = scale * when {
                    k.kind == Kind.DIGIT -> 25f
                    k.kind == Kind.ACCENT -> 15f
                    // Word labels (sin, asinh, mod, det...) share one size so rows look even.
                    (k.label?.length ?: 0) >= 2 && k.label!!.all { it.isLetter() } -> 18f
                    (k.label?.length ?: 0) >= 4 -> 16f
                    small -> 20f
                    else -> 21f
                }
            }
        }
        v.background = bg
        v.contentDescription = k.description ?: k.label
        v.isHapticFeedbackEnabled = false
        v.setOnClickListener {
            haptics.key(important = k.kind == Kind.ACCENT || k.id == "back")
            listener.onKey(k.id, false)
            afterKey()
        }
        if (k.longPressAns || k.id == "back" || k.id == "mat") {
            v.setOnLongClickListener {
                haptics.longPress()
                listener.onKey(k.id, true)
                afterKey()
                true
            }
        }
        return v
    }

    private fun afterKey() {
        if (prefs.returnToNumbers && section != Section.NUMBERS && section != Section.MORE) show(Section.NUMBERS)
    }

    private fun grid(keys: List<Key>, columns: Int = 4): View {
        val col = LinearLayout(context).apply { orientation = VERTICAL }
        for (chunk in keys.chunked(columns)) {
            val r = LinearLayout(context).apply { orientation = HORIZONTAL }
            for (k in chunk) r.addView(keyView(k), cell())
            col.addView(r, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        return col
    }

    private fun cell(weight: Float = 1f) = LayoutParams(0, LayoutParams.MATCH_PARENT, weight).apply { setMargins(gap / 2, gap / 2, gap / 2, gap / 2) }
    private fun vcell(weight: Float = 1f) = LayoutParams(LayoutParams.MATCH_PARENT, 0, weight).apply { setMargins(gap / 2, gap / 2, gap / 2, gap / 2) }

    private fun buildNumbers(): View {
        val outer = LinearLayout(context).apply { orientation = HORIZONTAL }
        val digits = LinearLayout(context).apply { orientation = VERTICAL }
        for (line in listOf("789", "456", "123")) {
            val r = LinearLayout(context).apply { orientation = HORIZONTAL }
            for (ch in line) r.addView(keyView(Key(ch.toString(), ch.toString(), kind = Kind.DIGIT)), cell())
            digits.addView(r, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        val last = LinearLayout(context).apply { orientation = HORIZONTAL }
        last.addView(keyView(Key("0", "0", kind = Kind.DIGIT)), cell())
        last.addView(keyView(Key(".", mathStyle.decimalSeparator, kind = Kind.DIGIT, description = "point")), cell())
        val enterHost = FrameLayout(context)
        val enter = keyView(Key("enter", context.getString(R.string.enter), kind = Kind.ACCENT))
        enterHost.addView(enter, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val cancel = FrameLayout(context).apply {
            background = pressable(palette.key, palette.keyPressed, radius)
            visibility = View.GONE
            contentDescription = context.getString(R.string.cancel)
            val pb = ProgressBar(context).apply { indeterminateTintList = ColorStateList.valueOf(palette.accent) }
            addView(pb, FrameLayout.LayoutParams(context.dpi(22f), context.dpi(22f), Gravity.CENTER_VERTICAL or Gravity.START).apply { marginStart = context.dpi(10f) })
            addView(TextView(context).apply {
                text = context.getString(R.string.cancel)
                setTextColor(palette.accent)
                typeface = Fonts.semibold(context)
                textSize = 13f * scale
                gravity = Gravity.CENTER
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply { marginStart = context.dpi(26f) })
            setOnClickListener { haptics.key(true); listener.onKey("cancel", false) }
        }
        enterHost.addView(cancel, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        enterKey = enter
        cancelKey = cancel
        last.addView(enterHost, cell())
        digits.addView(last, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        outer.addView(digits, LayoutParams(0, LayoutParams.MATCH_PARENT, 3f))

        val ops = LinearLayout(context).apply { orientation = VERTICAL }
        for (k in listOf(
            Key("back", description = context.getString(R.string.backspace), kind = Kind.OPERATOR),
            Key("div", "÷", longPressAns = true, kind = Kind.OPERATOR, description = "divide"),
            Key("mul", "×", longPressAns = true, kind = Kind.OPERATOR, description = "times"),
            Key("plus", "+", longPressAns = true, kind = Kind.OPERATOR, description = "plus"),
            Key("minus", "−", longPressAns = true, kind = Kind.OPERATOR, description = "minus"),
        )) ops.addView(keyView(k, small = true), vcell())
        outer.addView(ops, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        return outer
    }

    private fun buildTrig(): View {
        val col = LinearLayout(context).apply { orientation = VERTICAL }
        val seg = LinearLayout(context).apply {
            orientation = HORIZONTAL
            background = roundRect(palette.key, radius)
            setPadding(context.dpi(3f), context.dpi(3f), context.dpi(3f), context.dpi(3f))
        }
        fun segButton(label: Int, mode: AngleMode) = TextView(context).apply {
            text = context.getString(label)
            gravity = Gravity.CENTER
            textSize = 14f * scale
            typeface = Fonts.medium(context)
            setOnClickListener {
                haptics.key()
                prefs.angleMode = mode
                updateAngleButtons()
                listener.onAngleModeChanged(mode)
            }
        }
        radButton = segButton(R.string.radians, AngleMode.RADIANS)
        degButton = segButton(R.string.degrees, AngleMode.DEGREES)
        seg.addView(radButton, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        seg.addView(degButton, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        col.addView(seg, vcell(0.7f))
        updateAngleButtons()
        val names = listOf("sin", "asin", "sinh", "asinh", "cos", "acos", "cosh", "acosh", "tan", "atan", "tanh", "atanh")
        for (chunk in names.chunked(4)) {
            val r = LinearLayout(context).apply { orientation = HORIZONTAL }
            for (n in chunk) r.addView(keyView(Key(n, n, longPressAns = true)), cell())
            col.addView(r, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        return col
    }

    private fun updateAngleButtons() {
        val deg = prefs.angleMode == AngleMode.DEGREES
        for ((b, on) in listOf(radButton to !deg, degButton to deg)) {
            b ?: continue
            b.setTextColor(if (on) palette.onAccent else palette.text)
            b.background = if (on) roundRect(palette.accent, radius - context.dp(2f)) else null
        }
    }

    private fun buildVariables(): View {
        val keys = prefs.keyboardVariables.map { id ->
            when (id) {
                Prefs.OP_ASSIGN -> Key("assign", ":=")
                Prefs.OP_UNSET -> Key("unset", "unset")
                else -> Key("var:$id", icon = Row(listOf(VarRef(id))), description = id)
            }
        } + Key("varmore", context.getString(R.string.more), kind = Kind.NORMAL)
        return grid(keys)
    }

    private fun buildMore(): View {
        val items = listOf(
            Triple("settings", IconView.Icon.SETTINGS, R.string.settings),
            Triple("clear_history", IconView.Icon.TRASH, R.string.clear_history),
            Triple("report", IconView.Icon.MAIL, R.string.report_problem),
            Triple("about", IconView.Icon.INFO, R.string.about),
        )
        val col = LinearLayout(context).apply { orientation = VERTICAL }
        for (chunk in items.chunked(2)) {
            val r = LinearLayout(context).apply { orientation = HORIZONTAL }
            for ((id, icon, label) in chunk) {
                val tile = LinearLayout(context).apply {
                    orientation = VERTICAL
                    gravity = Gravity.CENTER
                    background = pressable(palette.key, palette.keyPressed, radius)
                    addView(IconView(context, icon, palette.accent), LayoutParams(context.dpi(28f), context.dpi(28f)))
                    addView(TextView(context).apply {
                        text = context.getString(label)
                        setTextColor(palette.text)
                        textSize = 14f
                        typeface = Fonts.medium(context)
                        gravity = Gravity.CENTER
                        setPadding(0, context.dpi(6f), 0, 0)
                    })
                    setOnClickListener { haptics.key(); listener.onKey(id, false) }
                }
                r.addView(tile, cell())
            }
            col.addView(r, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        return col
    }

    /** Shows CANCEL with a spinner in place of ENTER while a calculation runs. */
    fun setBusy(busy: Boolean) {
        enterKey?.visibility = if (busy) View.INVISIBLE else View.VISIBLE
        cancelKey?.visibility = if (busy) View.VISIBLE else View.GONE
    }

    // ------------------------------------------------------------------ swipe to move the cursor

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop * 2
    private val step = context.dp(22f)
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var swiping = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { startX = ev.x; startY = ev.y; lastX = ev.x; lastY = ev.y; swiping = false }
            MotionEvent.ACTION_MOVE -> if (!swiping && (abs(ev.x - startX) > touchSlop || abs(ev.y - startY) > touchSlop) && ev.y > sectionHost.top) {
                swiping = true
                lastX = ev.x; lastY = ev.y
                return true
            }
        }
        return swiping
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!swiping) return ev.actionMasked == MotionEvent.ACTION_DOWN
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                while (abs(ev.x - lastX) >= step || abs(ev.y - lastY) >= step) {
                    val dx = ev.x - lastX
                    val dy = ev.y - lastY
                    if (abs(dx) >= abs(dy)) {
                        listener.onCursorMove(if (dx > 0) KeyboardListener.Direction.RIGHT else KeyboardListener.Direction.LEFT)
                        lastX += if (dx > 0) step else -step
                        lastY = ev.y
                    } else {
                        listener.onCursorMove(if (dy > 0) KeyboardListener.Direction.DOWN else KeyboardListener.Direction.UP)
                        lastY += if (dy > 0) step * 1.6f else -step * 1.6f
                        lastX = ev.x
                    }
                    haptics.tick()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> swiping = false
        }
        return true
    }

    companion object {
        private val BIG_ICONS = setOf("sum", "prod", "int", "deriv", "mat", "binom", "log", "root")
    }
}
