package com.ahmed.mawscan.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.ahmed.mawscan.scan.Quad
import kotlin.math.max
import kotlin.math.min

/**
 * Shows a page photo fitted into the view and lets the user drag the four
 * document corners. Coordinates are kept in bitmap space.
 */
class QuadView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private var bitmap: Bitmap? = null
    private var quad: Quad? = null
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var dragIndex = -1

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(10, 132, 255) // iOS blue #0A84FF
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(10, 132, 255) // iOS blue #0A84FF
        style = Paint.Style.FILL
    }
    private val shadePaint = Paint().apply {
        color = Color.argb(70, 10, 132, 255)
        style = Paint.Style.FILL
    }

    fun setImage(bmp: Bitmap, initialQuad: Quad) {
        bitmap = bmp
        quad = Quad(initialQuad.xs.copyOf(), initialQuad.ys.copyOf())
        requestLayout()
        invalidate()
    }

    fun getQuad(): Quad? = quad
    fun getBitmap(): Bitmap? = bitmap

    fun setQuad(q: Quad) {
        quad = Quad(q.xs.copyOf(), q.ys.copyOf())
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = bitmap ?: return
        val q = quad ?: return
        if (width == 0 || height == 0) return
        scale = min(width.toFloat() / bmp.width, height.toFloat() / bmp.height)
        offsetX = (width - bmp.width * scale) / 2
        offsetY = (height - bmp.height * scale) / 2
        canvas.drawBitmap(bmp, null, android.graphics.RectF(offsetX, offsetY, offsetX + bmp.width * scale, offsetY + bmp.height * scale), null)

        val path = android.graphics.Path()
        for (i in 0 until 4) {
            val vx = offsetX + q.xs[i] * scale
            val vy = offsetY + q.ys[i] * scale
            if (i == 0) path.moveTo(vx, vy) else path.lineTo(vx, vy)
        }
        path.close()
        canvas.drawPath(path, shadePaint)
        canvas.drawPath(path, linePaint)
        for (i in 0 until 4) {
            canvas.drawCircle(offsetX + q.xs[i] * scale, offsetY + q.ys[i] * scale, 18f, handlePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val bmp = bitmap ?: return false
        val q = quad ?: return false
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                dragIndex = -1
                var best = Float.MAX_VALUE
                for (i in 0 until 4) {
                    val vx = offsetX + q.xs[i] * scale
                    val vy = offsetY + q.ys[i] * scale
                    val d = (event.x - vx) * (event.x - vx) + (event.y - vy) * (event.y - vy)
                    if (d < best) { best = d; dragIndex = i }
                }
                if (best > 120f * 120f) dragIndex = -1
                return dragIndex >= 0
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragIndex >= 0) {
                    val bx = ((event.x - offsetX) / scale).coerceIn(0f, bmp.width.toFloat())
                    val by = ((event.y - offsetY) / scale).coerceIn(0f, bmp.height.toFloat())
                    q.xs[dragIndex] = bx
                    q.ys[dragIndex] = by
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragIndex = -1
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** Keep the quad ordered TL, TR, BR, BL after dragging: re-sort by sums/diffs. */
    fun normalizedQuad(): Quad? {
        val q = quad ?: return null
        val pts = (0 until 4).map { q.xs[it] to q.ys[it] }
        val tl = pts.minByOrNull { it.first + it.second }!!
        val br = pts.maxByOrNull { it.first + it.second }!!
        val tr = pts.maxByOrNull { it.first - it.second }!!
        val bl = pts.minByOrNull { it.first - it.second }!!
        return Quad(
            floatArrayOf(tl.first, tr.first, br.first, bl.first),
            floatArrayOf(tl.second, tr.second, br.second, bl.second)
        )
    }

    companion object {
        fun clamp(v: Float, lo: Float, hi: Float) = max(lo, min(hi, v))
    }
}
