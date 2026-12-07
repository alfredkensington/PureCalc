package app.purecalc.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import app.purecalc.core.editor.Editor
import app.purecalc.core.model.PlainText
import app.purecalc.core.model.Row

/**
 * Draws a maths row. With an [editor] attached it also draws a blinking cursor and lets
 * the user tap to move it.
 */
@SuppressLint("ViewConstructor")
class MathView(context: Context, private val style: MathStyle, textSizePx: Float, editing: Boolean) : View(context) {

    private val renderer = MathRenderer(style, textSizePx, editing)
    private var row: Row = Row()
    private var dirty = true
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var blinkStart = SystemClock.uptimeMillis()

    /** When set, the view edits this editor's content and shows its cursor. */
    var editor: Editor? = null
        set(value) { field = value; contentChanged() }

    var showCursor = true
        set(value) { field = value; invalidate() }

    /** Called after a tap moved the cursor. */
    var onCursorPlaced: (() -> Unit)? = null

    /** Minimum height in px so the empty input line doesn't collapse. */
    var minContentHeight = 0f

    var textSize: Float
        get() = renderer.baseSize
        set(v) { if (v != renderer.baseSize) { renderer.baseSize = v; contentChanged() } }

    private val blink = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, BLINK_MS)
        }
    }

    fun setRow(r: Row) {
        row = r
        contentChanged()
    }

    /** Call after the content (or the editor's cursor) changed. */
    fun contentChanged() {
        dirty = true
        blinkStart = SystemClock.uptimeMillis()
        contentDescription = PlainText.of(editor?.root ?: row)
        requestLayout()
        invalidate()
    }

    private fun ensureLayout() {
        if (!dirty) return
        renderer.layout(editor?.root ?: row)
        dirty = false
    }

    private val verticalPad get() = renderer.baseSize * 0.12f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        ensureLayout()
        val cursorRoom = if (editor != null) renderer.baseSize * 0.15f else 0f
        val w = (renderer.width + paddingLeft + paddingRight + cursorRoom).toInt() + 1
        val contentH = maxOf(renderer.ascent + renderer.descent, minContentHeight)
        val h = (contentH + 2 * verticalPad + paddingTop + paddingBottom).toInt() + 1
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    private fun originY(): Float {
        val contentH = renderer.ascent + renderer.descent
        val avail = height - paddingTop - paddingBottom
        return paddingTop + (avail - contentH) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        ensureLayout()
        val ox = paddingLeft.toFloat()
        val oy = originY()
        renderer.draw(canvas, ox, oy)
        val ed = editor ?: return
        if (!showCursor) return
        val on = ((SystemClock.uptimeMillis() - blinkStart) / BLINK_MS) % 2 == 0L
        if (!on) return
        val p = renderer.placementOf(ed.cursorRow) ?: return
        val x = ox + p.xs[ed.cursorIndex.coerceIn(0, p.xs.size - 1)]
        cursorPaint.color = style.accentColor
        val cw = maxOf(2f, renderer.baseSize * 0.07f)
        canvas.drawRoundRect(x - cw / 2, oy + p.top - renderer.baseSize * 0.04f, x + cw / 2, oy + p.bottom + renderer.baseSize * 0.04f, cw / 2, cw / 2, cursorPaint)
    }

    /** X position of the cursor within this view, for keeping it scrolled into view. */
    fun cursorX(): Float? {
        val ed = editor ?: return null
        ensureLayout()
        val p = renderer.placementOf(ed.cursorRow) ?: return null
        return paddingLeft + p.xs[ed.cursorIndex.coerceIn(0, p.xs.size - 1)]
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (editor != null) postDelayed(blink, BLINK_MS)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(blink)
        super.onDetachedFromWindow()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val ed = editor ?: return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = event.x; downY = event.y; return true }
            MotionEvent.ACTION_UP -> {
                if (Math.abs(event.x - downX) < touchSlop && Math.abs(event.y - downY) < touchSlop) {
                    ensureLayout()
                    val hit = renderer.hitTest(event.x - paddingLeft, event.y - originY(), renderer.baseSize * 0.3f)
                    if (hit != null) {
                        ed.placeCursor(hit.first, hit.second)
                        contentChanged()
                        onCursorPlaced?.invoke()
                    }
                    performClick()
                }
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    companion object { const val BLINK_MS = 530L }
}
