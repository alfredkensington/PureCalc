package app.purecalc.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import app.purecalc.R
import app.purecalc.core.engine.CalcError
import app.purecalc.core.engine.Evaluation
import app.purecalc.core.engine.ResultParser
import app.purecalc.core.model.Row
import app.purecalc.data.HistoryEntry
import app.purecalc.data.Palette
import kotlin.math.abs

/** Callbacks from a history row to the screen that owns the list. */
interface HistoryActions {
    fun pasteInput(entry: HistoryEntry)
    fun pasteResult(entry: HistoryEntry, row: Row)
    fun showMenu(entry: HistoryEntry, anchor: View)
    fun toggleForm(entry: HistoryEntry)
    fun swipedAway(entry: HistoryEntry)
}

/**
 * One calculation in the history: the input on the first line, then "=" and the result
 * (or an error) right-aligned below, with an exact/decimal toggle when both forms differ.
 * Swiping the row sideways removes it.
 */
@SuppressLint("ViewConstructor")
class HistoryItemView(
    context: Context,
    private val palette: Palette,
    private val style: MathStyle,
    textSizePx: Float,
    private val actions: HistoryActions,
) : FrameLayout(context) {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val inputScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; isFillViewport = false }
    private val inputView = MathView(context, style, textSizePx * 0.82f, editing = false)
    private val toggle = TextView(context)
    private val equals = TextView(context)
    private val resultScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; isFillViewport = true }
    private val resultView = MathView(context, style, textSizePx, editing = false)
    private val errorView = TextView(context)
    private var entry: HistoryEntry? = null
    private var resultRow: Row = Row()

    init {
        val padH = context.dpi(20f)
        content.setPadding(padH, context.dpi(10f), padH, context.dpi(10f))
        inputView.setPadding(0, 0, context.dpi(8f), 0)
        inputScroll.addView(inputView)
        content.addView(inputScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        toggle.apply {
            textSize = 12f
            typeface = Fonts.medium(context)
            setTextColor(palette.accent)
            gravity = Gravity.CENTER
            setPadding(context.dpi(10f), context.dpi(4f), context.dpi(10f), context.dpi(4f))
            background = pressable(roundTint(palette.accent), palette.keyPressed, context.dp(12f))
            setOnClickListener { entry?.let { actions.toggleForm(it) } }
        }
        line.addView(toggle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = context.dpi(8f) })
        equals.apply {
            text = "="
            textSize = 22f
            typeface = Fonts.regular(context)
            setTextColor(palette.textSecondary)
        }
        line.addView(equals)
        val resultHolder = LinearLayout(context).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        resultHolder.addView(resultView)
        resultScroll.addView(resultHolder, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        line.addView(resultScroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dpi(8f) })
        errorView.apply {
            textSize = 16f
            typeface = Fonts.medium(context)
            setTextColor(palette.error)
            gravity = Gravity.END
        }
        line.addView(errorView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        content.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val divider = View(context).apply { setBackgroundColor(palette.separator) }
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(divider, LayoutParams(LayoutParams.MATCH_PARENT, 1, Gravity.BOTTOM).apply { marginStart = padH })

        inputView.setOnClickListener { entry?.let { actions.pasteInput(it) } }
        resultView.setOnClickListener { entry?.let { e -> if (!resultRow.isEmpty) actions.pasteResult(e, resultRow) } }
        val long = OnLongClickListener { v -> entry?.let { actions.showMenu(it, v) }; true }
        inputView.setOnLongClickListener(long)
        resultView.setOnLongClickListener(long)
        content.setOnLongClickListener(long)
    }

    private fun roundTint(c: Int) = (c and 0x00FFFFFF) or 0x1F000000

    fun bind(e: HistoryEntry, exactFirst: Boolean) {
        entry = e
        translationX = 0f
        alpha = 1f
        inputView.setRow(e.input)
        val err = e.error
        if (err != null) {
            toggle.visibility = GONE
            equals.visibility = GONE
            resultScroll.visibility = GONE
            errorView.visibility = VISIBLE
            errorView.text = context.getString(errorText(err))
            resultRow = Row()
            return
        }
        errorView.visibility = GONE
        equals.visibility = VISIBLE
        resultScroll.visibility = VISIBLE
        val distinct = Evaluation(e.exact, e.decimal).hasDistinctForms
        val showExact = e.showExact ?: exactFirst
        toggle.visibility = if (distinct) VISIBLE else GONE
        toggle.text = context.getString(if (showExact) R.string.exact else R.string.decimal)
        val text = if (showExact || !distinct) e.exact else e.decimal
        resultRow = toRow(text ?: "", decimal = !showExact && distinct)
        resultView.setRow(resultRow)
        resultScroll.post { resultScroll.fullScroll(FOCUS_RIGHT) }
    }

    // ------------------------------------------------------------------ swipe to delete

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = ev.rawX; downY = ev.rawY; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (abs(dx) > slop * 2 && abs(dx) > abs(dy) * 2 && !childCanScroll(ev, dx)) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
        }
        return false
    }

    private fun childCanScroll(ev: MotionEvent, dx: Float): Boolean {
        val r = Rect()
        for (sv in listOf(inputScroll, resultScroll)) {
            if (sv.visibility != VISIBLE) continue
            sv.getGlobalVisibleRect(r)
            if (r.contains(ev.rawX.toInt(), ev.rawY.toInt()) && sv.canScrollHorizontally(if (dx > 0) -1 else 1)) return true
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!dragging) return super.onTouchEvent(ev)
        val dx = ev.rawX - downX
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                translationX = dx
                alpha = 1f - minOf(1f, abs(dx) / width) * 0.7f
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                val e = entry
                if (abs(dx) > width * 0.35f && e != null) {
                    animate().translationX(if (dx > 0) width.toFloat() else -width.toFloat()).alpha(0f).setDuration(160)
                        .withEndAction { actions.swipedAway(e) }.start()
                } else {
                    animate().translationX(0f).alpha(1f).setDuration(160).start()
                }
            }
        }
        return true
    }

    companion object {
        fun toRow(text: String, decimal: Boolean): Row = try {
            ResultParser.toRow(text, decimal)
        } catch (_: Exception) {
            Row.of(text)
        }

        fun errorText(e: CalcError): Int = when (e) {
            CalcError.INVALID_INPUT -> R.string.error_invalid_input
            CalcError.DIVISION_BY_ZERO -> R.string.error_division_by_zero
            CalcError.FACTORIAL_NON_NATURAL -> R.string.error_factorial
            CalcError.VALUE_OUT_OF_RANGE -> R.string.error_out_of_range
            CalcError.MATRIX_PRODUCT_BAD_SIZE -> R.string.error_matrix_product
            CalcError.DETERMINANT_NON_SQUARE -> R.string.error_determinant
            CalcError.MATRIX_NOT_INVERTIBLE -> R.string.error_matrix_inverse
            CalcError.MOD_NON_INTEGER -> R.string.error_mod
            CalcError.ONLY_USER_VARIABLES_CAN_BE_SET -> R.string.error_only_user_variables
            CalcError.CANCELLED -> R.string.error_cancelled
            CalcError.UNKNOWN -> R.string.error_unknown
        }
    }
}
