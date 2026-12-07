package app.purecalc.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Simple line icons drawn in code (no image assets needed). */
class IconView(context: Context, val icon: Icon, var color: Int) : View(context) {
    enum class Icon { BACKSPACE, SETTINGS, TRASH, MAIL, INFO, VARIABLES, CHEVRON_DOWN, CHEVRON_UP, DRAG }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Without this a wrap_content icon would take all the space it is offered.
        val natural = (24 * resources.displayMetrics.density).toInt()
        setMeasuredDimension(
            resolveSize(maxOf(natural, suggestedMinimumWidth), widthMeasureSpec),
            resolveSize(maxOf(natural, suggestedMinimumHeight), heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width - paddingLeft - paddingRight, height - paddingTop - paddingBottom).toFloat()
        if (s <= 0) return
        val ox = paddingLeft + (width - paddingLeft - paddingRight - s) / 2
        val oy = paddingTop + (height - paddingTop - paddingBottom - s) / 2
        canvas.save()
        canvas.translate(ox, oy)
        canvas.scale(s / 24f, s / 24f)
        paint.color = color
        paint.strokeWidth = 1.8f
        paint.style = Paint.Style.STROKE
        val p = Path()
        when (icon) {
            Icon.BACKSPACE -> {
                p.moveTo(8f, 5f); p.lineTo(20f, 5f); p.quadTo(22f, 5f, 22f, 7f); p.lineTo(22f, 17f)
                p.quadTo(22f, 19f, 20f, 19f); p.lineTo(8f, 19f); p.lineTo(2f, 12f); p.close()
                p.moveTo(11f, 9f); p.lineTo(17f, 15f); p.moveTo(17f, 9f); p.lineTo(11f, 15f)
            }
            Icon.SETTINGS -> {
                // Three sliders.
                for ((y, knob) in listOf(6f to 15f, 12f to 8f, 18f to 13f)) {
                    p.moveTo(3f, y); p.lineTo(21f, y)
                    p.addCircle(knob, y, 2.2f, Path.Direction.CW)
                }
            }
            Icon.TRASH -> {
                p.moveTo(4f, 6.5f); p.lineTo(20f, 6.5f)
                p.moveTo(9f, 6.5f); p.lineTo(9.5f, 3.5f); p.lineTo(14.5f, 3.5f); p.lineTo(15f, 6.5f)
                p.moveTo(6f, 6.5f); p.lineTo(7f, 20f); p.lineTo(17f, 20f); p.lineTo(18f, 6.5f)
                p.moveTo(10f, 10f); p.lineTo(10f, 16.5f); p.moveTo(14f, 10f); p.lineTo(14f, 16.5f)
            }
            Icon.MAIL -> {
                p.addRoundRect(RectF(3f, 5.5f, 21f, 18.5f), 2f, 2f, Path.Direction.CW)
                p.moveTo(3.5f, 7f); p.lineTo(12f, 13f); p.lineTo(20.5f, 7f)
            }
            Icon.INFO -> {
                p.addCircle(12f, 12f, 9f, Path.Direction.CW)
                p.moveTo(12f, 11f); p.lineTo(12f, 16.5f)
                p.addCircle(12f, 7.8f, 0.4f, Path.Direction.CW)
            }
            Icon.VARIABLES -> {
                p.moveTo(4f, 7f); p.cubicTo(7f, 7f, 7f, 17f, 10f, 17f)
                p.moveTo(10f, 7f); p.cubicTo(7f, 7f, 7f, 17f, 4f, 17f)
                p.moveTo(13f, 7f); p.lineTo(16.5f, 12f); p.moveTo(20f, 7f); p.lineTo(15f, 19f)
            }
            Icon.CHEVRON_DOWN -> { p.moveTo(6f, 9f); p.lineTo(12f, 15f); p.lineTo(18f, 9f) }
            Icon.CHEVRON_UP -> { p.moveTo(6f, 15f); p.lineTo(12f, 9f); p.lineTo(18f, 15f) }
            Icon.DRAG -> { paint.strokeWidth = 2.6f; p.moveTo(8f, 12f); p.lineTo(16f, 12f) }
        }
        canvas.drawPath(p, paint)
        canvas.restore()
    }
}
