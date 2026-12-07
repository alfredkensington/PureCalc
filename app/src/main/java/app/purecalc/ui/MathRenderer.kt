package app.purecalc.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import app.purecalc.core.model.Ans
import app.purecalc.core.model.Atom
import app.purecalc.core.model.BigOp
import app.purecalc.core.model.BigOpKind
import app.purecalc.core.model.Binomial
import app.purecalc.core.model.Derivative
import app.purecalc.core.model.Fraction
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
import app.purecalc.core.model.VariableCatalog
import kotlin.math.max
import kotlin.math.min

/** Visual options shared by every [MathRenderer] in a screen. */
class MathStyle(
    val regular: Typeface,
    val medium: Typeface,
    var textColor: Int,
    var secondaryColor: Int,
    var accentColor: Int,
    var placeholderColor: Int,
    /** Digit-group separator ("" for none) and decimal separator. */
    var groupSeparator: String = "",
    var decimalSeparator: String = ".",
)

/** Where a row of the tree ended up on screen; used for the cursor and for tap hit-testing. */
class RowPlacement(val row: Row, val xs: FloatArray, val top: Float, val bottom: Float) {
    val height get() = bottom - top
}

/**
 * Typesets a [Row] into nested boxes (TeX-style: width, ascent above the baseline and
 * descent below it), draws them, and records where every row and cursor slot landed.
 *
 * @param editing draws placeholders for every empty slot and enables cursor placement.
 *   Results are laid out with editing off, which hides empty optional slots.
 */
class MathRenderer(private val style: MathStyle, var baseSize: Float, var editing: Boolean) {

    // cv05: Inter's lowercase l with a tail, so "ln" can't be read as "In".
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { fontFeatureSettings = "'cv05'" }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    var root: Box = EmptyBox
        private set
    val placements = ArrayList<RowPlacement>()

    val width get() = root.w
    val ascent get() = root.asc
    val descent get() = root.desc

    fun layout(row: Row) {
        root = layoutRow(row, 0, isRoot = true)
        placements.clear()
        root.place(0f, root.asc, placements)
    }

    /** Draws with the top-left of the layout at ([left], [top]). */
    fun draw(canvas: Canvas, left: Float, top: Float) {
        root.draw(canvas, left, top + root.asc)
    }

    fun placementOf(row: Row): RowPlacement? = placements.firstOrNull { it.row === row }

    /** Finds the cursor slot nearest to a tap, preferring the innermost row under the finger. */
    fun hitTest(x: Float, y: Float, slop: Float): Pair<Row, Int>? {
        val candidates = placements.filter {
            y >= it.top - slop && y <= it.bottom + slop && x >= it.xs.first() - slop && x <= it.xs.last() + slop
        }
        val p = candidates.minByOrNull { it.height } ?: placements.firstOrNull() ?: return null
        var best = 0
        for (i in p.xs.indices) if (kotlin.math.abs(p.xs[i] - x) < kotlin.math.abs(p.xs[best] - x)) best = i
        return p.row to best
    }

    // ------------------------------------------------------------------ sizes

    private fun sizeOf(level: Int) = baseSize * when (level) { 0 -> 1f; 1 -> 0.72f; else -> 0.56f }
    private fun axis(level: Int) = sizeOf(level) * 0.29f
    private fun rule(level: Int) = max(1.2f, sizeOf(level) * 0.055f)

    // ------------------------------------------------------------------ boxes

    abstract inner class Box {
        var w = 0f
        var asc = 0f
        var desc = 0f
        open fun place(x: Float, y: Float, out: MutableList<RowPlacement>) {}
        abstract fun draw(c: Canvas, x: Float, y: Float)
    }

    private val EmptyBox: Box get() = SpaceBox(0f)

    inner class SpaceBox(width: Float) : Box() {
        init { w = width }
        override fun draw(c: Canvas, x: Float, y: Float) {}
    }

    enum class Tone { TEXT, SECONDARY, ACCENT }

    inner class TextBox(
        val text: String,
        val level: Int,
        val face: Typeface = style.regular,
        val italic: Boolean = false,
        val tone: Tone = Tone.TEXT,
        padL: Float = 0f,
        padR: Float = 0f,
    ) : Box() {
        private val size = sizeOf(level)
        private val left = padL * size
        init {
            setup()
            w = textPaint.measureText(text) + left + padR * size
            asc = size * 0.76f
            desc = size * 0.24f
        }
        private fun setup() {
            textPaint.typeface = face
            textPaint.textSize = size
            textPaint.textSkewX = if (italic) -0.18f else 0f
            textPaint.color = when (tone) {
                Tone.TEXT -> style.textColor
                Tone.SECONDARY -> style.secondaryColor
                Tone.ACCENT -> style.accentColor
            }
        }
        override fun draw(c: Canvas, x: Float, y: Float) {
            setup()
            c.drawText(text, x + left, y, textPaint)
        }
    }

    /** A dotted-outline square standing in for an empty slot. */
    inner class PlaceholderBox(level: Int) : Box() {
        private val size = sizeOf(level)
        init { w = size * 0.56f; asc = size * 0.66f; desc = 0f }
        override fun draw(c: Canvas, x: Float, y: Float) {
            strokePaint.color = style.placeholderColor
            strokePaint.strokeWidth = max(1f, size * 0.05f)
            val inset = size * 0.08f
            c.drawRoundRect(RectF(x + inset, y - asc, x + w - inset, y + desc), size * 0.08f, size * 0.08f, strokePaint)
        }
    }

    /** Horizontal list of boxes for one [Row]; records cursor x-positions when placed. */
    inner class RowBox(val row: Row, val items: List<Box>, val slotIndex: IntArray, val trackable: Boolean) : Box() {
        val xs = FloatArray(items.size)
        init {
            var x = 0f
            for (i in items.indices) {
                xs[i] = x
                x += items[i].w
                asc = max(asc, items[i].asc)
                desc = max(desc, items[i].desc)
            }
            w = x
        }
        override fun place(x: Float, y: Float, out: MutableList<RowPlacement>) {
            if (trackable) {
                // slotIndex[k] = index of the first box belonging to atom k (or items.size).
                val cursor = FloatArray(row.size + 1) { k ->
                    val b = slotIndex[k]
                    x + if (b >= items.size) w else xs[b]
                }
                // An empty row's placeholder: put the cursor in its middle.
                if (row.isEmpty && items.isNotEmpty()) cursor[0] = x + w / 2f
                out += RowPlacement(row, cursor, y - asc, y + desc)
            }
            for (i in items.indices) items[i].place(x + xs[i], y, out)
        }
        override fun draw(c: Canvas, x: Float, y: Float) {
            for (i in items.indices) items[i].draw(c, x + xs[i], y)
        }
    }

    /** A child box drawn at an offset (dx, dy) from this box's origin; dy is positive downwards. */
    class Child(val box: MathRenderer.Box, val dx: Float, val dy: Float)

    inner class CompositeBox(private val children: List<Child>, private val paint: (Canvas, Float, Float) -> Unit = { _, _, _ -> }) : Box() {
        override fun place(x: Float, y: Float, out: MutableList<RowPlacement>) {
            for (ch in children) ch.box.place(x + ch.dx, y + ch.dy, out)
        }
        override fun draw(c: Canvas, x: Float, y: Float) {
            paint(c, x, y)
            for (ch in children) ch.box.draw(c, x + ch.dx, y + ch.dy)
        }
    }

    private fun composite(w: Float, asc: Float, desc: Float, children: List<Child>, paint: (Canvas, Float, Float) -> Unit = { _, _, _ -> }) =
        CompositeBox(children, paint).also { it.w = w; it.asc = asc; it.desc = desc }

    /** A stretchy delimiter: ( ) [ ] | drawn as a path so it can grow with its content. */
    inner class DelimiterBox(val kind: Char, val level: Int) : Box() {
        private val size = sizeOf(level)
        init { setHeight(size * 0.78f, size * 0.24f) }
        fun setHeight(a: Float, d: Float) {
            asc = max(a, size * 0.78f)
            desc = max(d, size * 0.24f)
            val h = asc + desc
            w = when (kind) {
                '(', ')' -> size * 0.2f + min(h, size * 3f) * 0.07f + size * 0.12f
                '[', ']' -> size * 0.34f
                else -> size * 0.3f
            }
        }
        override fun draw(c: Canvas, x: Float, y: Float) {
            strokePaint.color = style.textColor
            strokePaint.strokeWidth = rule(level) * 1.05f
            val top = y - asc + size * 0.04f
            val bottom = y + desc - size * 0.02f
            val p = Path()
            when (kind) {
                '(' , ')' -> {
                    val bulge = w - size * 0.2f
                    val outer = if (kind == '(') x + w - size * 0.06f else x + size * 0.06f
                    val inner = if (kind == '(') outer - bulge else outer + bulge
                    p.moveTo(outer, top)
                    p.cubicTo(inner, top + (bottom - top) * 0.18f, inner, bottom - (bottom - top) * 0.18f, outer, bottom)
                }
                '[', ']' -> {
                    val edge = if (kind == '[') x + size * 0.1f else x + w - size * 0.1f
                    val end = if (kind == '[') x + w - size * 0.04f else x + size * 0.04f
                    p.moveTo(end, top); p.lineTo(edge, top); p.lineTo(edge, bottom); p.lineTo(end, bottom)
                }
                else -> { p.moveTo(x + w / 2, top); p.lineTo(x + w / 2, bottom) }
            }
            c.drawPath(p, strokePaint)
        }
    }

    // ------------------------------------------------------------------ rows

    private fun slotBox(row: Row, level: Int, optional: Boolean = false): Box =
        if (row.isEmpty && optional && !editing) SpaceBox(0f).also { it.asc = 0f } else layoutRow(row, level)

    private fun layoutRow(row: Row, level: Int, isRoot: Boolean = false): RowBox {
        val items = ArrayList<Box>()
        val slotIndex = IntArray(row.size + 1)
        if (row.isEmpty) {
            // The empty input line shows just the cursor; empty slots inside structures show a box.
            items += if (isRoot) SpaceBox(0f).also { it.asc = sizeOf(level) * 0.76f; it.desc = sizeOf(level) * 0.24f }
            else PlaceholderBox(level)
            slotIndex[0] = 0
            return RowBox(row, items, slotIndex, editing)
        }
        val atoms = row.atoms
        val parenStack = ArrayList<Int>() // indices into items of unmatched "("
        val groups = digitGrouping(atoms)
        for ((k, a) in atoms.withIndex()) {
            slotIndex[k] = items.size
            when {
                a is Sym && a.text == "(" -> { parenStack += items.size; items += DelimiterBox('(', level) }
                a is Sym && a.text == ")" -> {
                    val close = DelimiterBox(')', level)
                    val open = parenStack.removeLastOrNull()
                    if (open != null) {
                        var a2 = 0f; var d2 = 0f
                        for (i in open + 1 until items.size) { a2 = max(a2, items[i].asc); d2 = max(d2, items[i].desc) }
                        (items[open] as DelimiterBox).setHeight(a2, d2)
                        close.setHeight(a2, d2)
                    }
                    items += close
                }
                a is Power -> items += powerBox(a, items.lastOrNull(), level)
                // A sign at the start, or after an operator or "(", is unary: no operator spacing.
                a is Op && (a.kind == OpKind.MINUS || a.kind == OpKind.PLUS) &&
                    (k == 0 || atoms[k - 1] is Op || atoms[k - 1] == Sym("(")) ->
                    items += TextBox(a.kind.display, level, padR = 0.04f)
                else -> items += atomBox(a, level)
            }
            groups[k]?.let { items += TextBox(it, level, tone = Tone.TEXT) }
        }
        slotIndex[row.size] = items.size
        // Unclosed "(" at the end: stretch to the rest of the row.
        for (open in parenStack) {
            var a2 = 0f; var d2 = 0f
            for (i in open + 1 until items.size) { a2 = max(a2, items[i].asc); d2 = max(d2, items[i].desc) }
            (items[open] as DelimiterBox).setHeight(a2, d2)
        }
        return RowBox(row, items, slotIndex, editing)
    }

    /** Group separators to draw after each digit atom (thousands grouping of integer parts). */
    private fun digitGrouping(atoms: List<Atom>): Map<Int, String> {
        val sep = style.groupSeparator
        if (sep.isEmpty()) return emptyMap()
        val out = HashMap<Int, String>()
        var i = 0
        while (i < atoms.size) {
            if ((atoms[i] as? Sym)?.isDigit == true && (i == 0 || (atoms[i - 1] as? Sym)?.isPoint != true)) {
                var j = i
                while (j < atoms.size && (atoms[j] as? Sym)?.isDigit == true) j++
                val n = j - i
                if (n >= 5 || (n == 4 && sep != " ")) {
                    for (k in i until j - 1) if ((j - 1 - k) % 3 == 0) out[k] = sep
                }
                // Skip a fractional part so it isn't grouped.
                i = j
                if (i < atoms.size && (atoms[i] as? Sym)?.isPoint == true) {
                    i++
                    while (i < atoms.size && (atoms[i] as? Sym)?.isDigit == true) i++
                }
            } else i++
        }
        return out
    }

    private fun parens(inner: Box, level: Int): List<Box> {
        val l = DelimiterBox('(', level).also { it.setHeight(inner.asc, inner.desc) }
        val r = DelimiterBox(')', level).also { it.setHeight(inner.asc, inner.desc) }
        return listOf(l, inner, r)
    }

    private fun hbox(boxes: List<Box>): Box {
        var x = 0f
        val children = boxes.map { b -> Child(b, x, 0f).also { x += b.w } }
        return composite(x, boxes.maxOf { it.asc }, boxes.maxOf { it.desc }, children)
    }

    private fun atomBox(a: Atom, level: Int): Box = when (a) {
        is Sym -> symBox(a, level)
        is Op -> opBox(a.kind, level)
        Ans -> TextBox("ANS", level, face = style.medium, tone = Tone.ACCENT, padL = 0.04f, padR = 0.04f)
        is VarRef -> varBox(a.id, level)
        is Func -> funcBox(a, level)
        is Fraction -> fractionBox(layoutRow(a.numerator, level), layoutRow(a.denominator, level), level)
        is Power -> powerBox(a, null, level)
        is Sqrt -> radicalBox(layoutRow(a.radicand, level), null, level)
        is NthRoot -> radicalBox(layoutRow(a.radicand, level), layoutRow(a.index, min(level + 2, 2)), level)
        is Log -> logBox(a, level)
        is Binomial -> binomialBox(a, level)
        is BigOp -> bigOpBox(a, level)
        is Integral -> integralBox(a, level)
        is Derivative -> derivativeBox(a, level)
        is Matrix -> matrixBox(a, level)
    }

    private fun symBox(a: Sym, level: Int): Box = when (a.text) {
        "." -> TextBox(style.decimalSeparator, level)
        "π" -> TextBox("π", level)
        "e" -> TextBox("e", level)
        "i" -> TextBox("i", level)
        "∞" -> TextBox("∞", level)
        "!" -> TextBox("!", level, padR = 0.04f)
        "," -> TextBox(",", level, padR = 0.2f)
        // Key faces use "□" for "your operand goes here".
        "□" -> PlaceholderBox(level)
        else -> TextBox(a.text, level)
    }

    private fun opBox(kind: OpKind, level: Int): Box {
        val pad = if (level == 0) 0.2f else 0.1f
        return when (kind) {
            OpKind.MOD -> TextBox("mod", level, tone = Tone.TEXT, padL = 0.3f, padR = 0.3f)
            OpKind.ASSIGN -> TextBox(":=", level, padL = 0.25f, padR = 0.25f)
            else -> TextBox(kind.display, level, padL = pad, padR = pad)
        }
    }

    private fun varBox(id: String, level: Int): Box {
        val def = VariableCatalog[id] ?: return TextBox("?", level)
        val latin = def.symbol.length == 1 && (def.symbol[0] in 'a'..'z' || def.symbol[0] in 'A'..'Z')
        val main = TextBox(def.symbol, level, italic = latin)
        if (def.subscript == null && def.superscript == null) return main
        val small = min(level + 1, 2)
        var w = main.w
        var asc = main.asc
        var desc = main.desc
        val children = mutableListOf(Child(main, 0f, 0f))
        var scriptW = 0f
        def.subscript?.let {
            val b = TextBox(it, small)
            val dy = sizeOf(level) * 0.22f
            children += Child(b, w, dy)
            scriptW = max(scriptW, b.w)
            desc = max(desc, b.desc + dy)
        }
        def.superscript?.let {
            val b = TextBox(it, small)
            val dy = -sizeOf(level) * 0.42f
            children += Child(b, w, dy)
            scriptW = max(scriptW, b.w)
            asc = max(asc, b.asc - dy)
        }
        w += scriptW + sizeOf(level) * 0.04f
        return composite(w, asc, desc, children)
    }

    private fun funcBox(a: Func, level: Int): Box {
        val arg = layoutRow(a.arg, level)
        return when (a.kind) {
            FuncKind.ABS -> {
                val l = DelimiterBox('|', level).also { it.setHeight(arg.asc, arg.desc) }
                val r = DelimiterBox('|', level).also { it.setHeight(arg.asc, arg.desc) }
                hbox(listOf(l, arg, r))
            }
            else -> {
                val name = TextBox(a.kind.display, level, padR = 0.04f)
                hbox(listOf(name) + parens(arg, level))
            }
        }
    }

    private fun fractionBox(num: Box, den: Box, level: Int): Box {
        val size = sizeOf(level)
        val gap = size * 0.14f
        val t = rule(level)
        val pad = size * 0.1f
        val w = max(num.w, den.w) + 2 * pad
        val ax = axis(level)
        val numDy = -(ax + t / 2 + gap + num.desc)
        val denDy = -ax + t / 2 + gap + den.asc
        val asc = -numDy + num.asc
        val desc = denDy + den.desc
        return composite(w + size * 0.08f, asc, desc, listOf(
            Child(num, (w - num.w) / 2 + size * 0.04f, numDy),
            Child(den, (w - den.w) / 2 + size * 0.04f, denDy),
        )) { c, x, y ->
            fillPaint.color = style.textColor
            c.drawRect(x + size * 0.04f, y - ax - t / 2, x + size * 0.04f + w, y - ax + t / 2, fillPaint)
        }
    }

    private fun powerBox(p: Power, base: Box?, level: Int): Box {
        val small = min(level + 1, 2)
        val isTranspose = p.exponent.atoms.singleOrNull() == Sym("T")
        val exp: Box = if (isTranspose && !editing) TextBox("T", small) else layoutRow(p.exponent, small)
        val baseAsc = base?.asc ?: (sizeOf(level) * 0.76f)
        // Raise the exponent so its baseline sits a little below the top of the base.
        val dy = -max(sizeOf(level) * 0.42f, baseAsc - sizeOf(level) * 0.36f)
        return composite(exp.w + sizeOf(level) * 0.06f, max(0f, exp.asc - dy), 0f, listOf(Child(exp, sizeOf(level) * 0.03f, dy)))
    }

    private fun radicalBox(radicand: Box, index: Box?, level: Int): Box {
        val size = sizeOf(level)
        val t = rule(level)
        val gap = size * 0.12f
        val tick = size * 0.5f
        val idxW = index?.let { max(0f, it.w - tick * 0.45f) } ?: 0f
        val signW = tick + size * 0.05f
        val asc = radicand.asc + gap + t
        val desc = radicand.desc + size * 0.02f
        val rx = idxW + signW + size * 0.04f
        val children = mutableListOf(Child(radicand, rx, 0f))
        var totalAsc = asc
        if (index != null) {
            val idxDy = -(asc + desc) * 0.42f + desc - index.desc
            children += Child(index, 0f, idxDy)
            totalAsc = max(totalAsc, index.asc - idxDy)
        }
        val w = rx + radicand.w + size * 0.1f
        return composite(w, totalAsc, desc, children) { c, x, y ->
            strokePaint.color = style.textColor
            strokePaint.strokeWidth = t
            val top = y - asc + t / 2
            val bottom = y + desc
            val x0 = x + idxW
            val p = Path()
            p.moveTo(x0, y - (asc + desc) * 0.3f + desc * 0.3f)
            p.lineTo(x0 + tick * 0.22f, y - (asc + desc) * 0.36f + desc * 0.3f)
            p.lineTo(x0 + tick * 0.5f, bottom)
            p.lineTo(x0 + signW, top)
            p.lineTo(x + w - size * 0.04f, top)
            c.drawPath(p, strokePaint)
        }
    }

    private fun logBox(a: Log, level: Int): Box {
        val name = TextBox("log", level)
        val base = slotBox(a.base, min(level + 1, 2))
        val arg = layoutRow(a.arg, level)
        val dy = sizeOf(level) * 0.26f + base.asc * 0.4f
        val sub = composite(base.w + sizeOf(level) * 0.06f, max(0f, base.asc - dy), base.desc + dy, listOf(Child(base, sizeOf(level) * 0.02f, dy)))
        return hbox(listOf(name, sub) + parens(arg, level))
    }

    private fun binomialBox(a: Binomial, level: Int): Box {
        val size = sizeOf(level)
        val n = layoutRow(a.n, level)
        val k = layoutRow(a.k, level)
        val gap = size * 0.18f
        val ax = axis(level)
        val w = max(n.w, k.w) + size * 0.1f
        val nDy = -(ax + gap + n.desc)
        val kDy = -ax + gap + k.asc
        val stack = composite(w, -nDy + n.asc, kDy + k.desc, listOf(Child(n, (w - n.w) / 2, nDy), Child(k, (w - k.w) / 2, kDy)))
        return hbox(parens(stack, level))
    }

    private fun bigOpBox(a: BigOp, level: Int): Box {
        val size = sizeOf(level)
        val small = min(level + 1, 2)
        val sign = TextBox(if (a.kind == BigOpKind.SUM) "∑" else "∏", level).let {
            // Draw the operator symbol 1.5× larger by scaling a dedicated box.
            ScaledBox(it, 1.5f)
        }
        val upper = layoutRow(a.upper, small)
        val index = layoutRow(a.index, small)
        val eq = TextBox("=", small)
        val lower = layoutRow(a.lower, small)
        val below = hbox(listOf(index, eq, lower))
        val body = layoutRow(a.body, level)
        val colW = maxOf(sign.w, upper.w, below.w)
        val gap = size * 0.08f
        val upDy = -(sign.asc + gap + upper.desc)
        val lowDy = sign.desc + gap + below.asc
        val asc = max(-upDy + upper.asc, body.asc)
        val desc = max(lowDy + below.desc, body.desc)
        val bodyX = colW + size * 0.14f
        return composite(bodyX + body.w, asc, desc, listOf(
            Child(sign, (colW - sign.w) / 2, 0f),
            Child(upper, (colW - upper.w) / 2, upDy),
            Child(below, (colW - below.w) / 2, lowDy),
            Child(body, bodyX, 0f),
        ))
    }

    /** Draws [inner] scaled about its baseline origin. */
    inner class ScaledBox(private val inner: Box, private val scale: Float) : Box() {
        // Grow about the glyph's vertical centre so the enlarged symbol stays on the axis.
        private val shift = (inner.asc - inner.desc) / 2 * scale - (inner.asc - inner.desc) / 2
        init {
            w = inner.w * scale
            asc = inner.asc * scale - shift
            desc = inner.desc * scale + shift
        }
        override fun draw(c: Canvas, x: Float, y: Float) {
            c.save()
            c.translate(x, y + shift)
            c.scale(scale, scale)
            inner.draw(c, 0f, 0f)
            c.restore()
        }
    }

    private fun integralBox(a: Integral, level: Int): Box {
        val size = sizeOf(level)
        val small = min(level + 1, 2)
        val definite = editing || !a.lower.isEmpty || !a.upper.isEmpty
        val body = layoutRow(a.body, level)
        val variable = layoutRow(a.variable, level)
        val d = TextBox("d", level, padL = 0.16f)
        val signAsc = max(body.asc, size * 0.95f)
        val signDesc = max(body.desc, size * 0.35f)
        val signW = size * 0.5f
        val children = mutableListOf<Child>()
        var asc = signAsc
        var desc = signDesc
        var limW = 0f
        if (definite) {
            val upper = layoutRow(a.upper, small)
            val lower = layoutRow(a.lower, small)
            val upDy = -signAsc + upper.asc * 0.6f
            val lowDy = signDesc
            children += Child(upper, signW + size * 0.02f, upDy)
            children += Child(lower, signW - size * 0.12f, lowDy)
            limW = max(upper.w + size * 0.02f, lower.w - size * 0.12f)
            asc = max(asc, upper.asc - upDy)
            desc = max(desc, lowDy + lower.desc)
        }
        val bodyX = signW + limW + size * 0.12f
        children += Child(body, bodyX, 0f)
        children += Child(d, bodyX + body.w, 0f)
        children += Child(variable, bodyX + body.w + d.w, 0f)
        val w = bodyX + body.w + d.w + variable.w
        return composite(w, max(asc, variable.asc), max(desc, variable.desc), children) { c, x, y ->
            strokePaint.color = style.textColor
            strokePaint.strokeWidth = rule(level) * 1.1f
            val top = y - signAsc
            val bottom = y + signDesc
            val p = Path()
            p.moveTo(x + signW * 0.95f, top + size * 0.12f)
            p.cubicTo(x + signW * 0.8f, top - size * 0.05f, x + signW * 0.55f, top, x + signW * 0.5f, top + size * 0.3f)
            p.lineTo(x + signW * 0.42f, bottom - size * 0.3f)
            p.cubicTo(x + signW * 0.38f, bottom, x + signW * 0.15f, bottom + size * 0.05f, x + signW * 0.02f, bottom - size * 0.12f)
            c.drawPath(p, strokePaint)
        }
    }

    private fun derivativeBox(a: Derivative, level: Int): Box {
        val num = TextBox("d", level)
        val den = hbox(listOf(TextBox("d", level), layoutRow(a.variable, level)))
        val frac = fractionBox(num, den, level)
        val body = layoutRow(a.body, level)
        val needsParens = a.body.size > 1
        return hbox(listOf(frac) + if (needsParens) parens(body, level) else listOf(body))
    }

    private fun matrixBox(a: Matrix, level: Int): Box {
        val size = sizeOf(level)
        val cells = List(a.rows) { r -> List(a.cols) { c -> layoutRow(a.cell(r, c), level) } }
        val colW = FloatArray(a.cols) { c -> cells.maxOf { it[c].w } }
        val rowAsc = FloatArray(a.rows) { r -> cells[r].maxOf { it.asc } }
        val rowDesc = FloatArray(a.rows) { r -> cells[r].maxOf { it.desc } }
        val hGap = size * 0.6f
        val vGap = size * 0.22f
        val totalH = (0 until a.rows).sumOf { (rowAsc[it] + rowDesc[it]).toDouble() }.toFloat() + vGap * (a.rows - 1)
        val ax = axis(level)
        val top = -(ax + totalH / 2) // relative to baseline
        val children = ArrayList<Child>()
        var yCursor = top
        val gridW = colW.sum() + hGap * (a.cols - 1)
        for (r in 0 until a.rows) {
            val baseline = yCursor + rowAsc[r]
            var x = 0f
            for (c in 0 until a.cols) {
                val b = cells[r][c]
                children += Child(b, x + (colW[c] - b.w) / 2, baseline)
                x += colW[c] + hGap
            }
            yCursor += rowAsc[r] + rowDesc[r] + vGap
        }
        val grid = composite(gridW, -top, totalH + top, children)
        val l = DelimiterBox('[', level).also { it.setHeight(grid.asc + size * 0.06f, grid.desc + size * 0.06f) }
        val r = DelimiterBox(']', level).also { it.setHeight(grid.asc + size * 0.06f, grid.desc + size * 0.06f) }
        return hbox(listOf(l, SpaceBox(size * 0.08f), grid, SpaceBox(size * 0.08f), r))
    }
}
