package pe.oro.ultralowvolume

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/**
 * Compact volume panel drawn by the accessibility service.
 * Drag vertically to adjust the virtual media volume.
 */
class VolumeOverlayView(
    context: Context,
    initialPercent: Int,
    private val onPercentChanged: (Int) -> Unit,
    private val onInteraction: () -> Unit
) : View(context) {

    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density

    private var percent = initialPercent.coerceIn(0, 100)
    private var dragging = false

    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(246, 15, 20, 26)
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(54, 66, 79)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(56, 189, 248)
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(251, 191, 36)
        strokeWidth = dp(2f)
        strokeCap = Paint.Cap.ROUND
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(148, 163, 184)
        textSize = dp(9f)
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(24f)
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
    }
    private val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(56, 189, 248)
        textSize = dp(9f)
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
    }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(148, 163, 184)
        textSize = dp(8f)
        textAlign = Paint.Align.CENTER
    }

    init {
        contentDescription = "Control personalizado de volumen multimedia. Desliza hacia arriba para subir y hacia abajo para bajar."
        isClickable = true
    }

    fun setPercent(value: Int) {
        val safe = value.coerceIn(0, 100)
        if (percent != safe) {
            percent = safe
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val centerX = width / 2f
        val panel = RectF(dp(2f), dp(2f), width - dp(2f), height - dp(2f))
        canvas.drawRoundRect(panel, dp(32f), dp(32f), panelPaint)

        canvas.drawText("VOLUMEN", centerX, dp(28f), titlePaint)
        canvas.drawText("$percent%", centerX, dp(63f), valuePaint)

        val trackTop = dp(91f)
        val trackBottom = height - dp(54f)
        val trackWidth = dp(9f)
        val track = RectF(
            centerX - trackWidth / 2f,
            trackTop,
            centerX + trackWidth / 2f,
            trackBottom
        )
        canvas.drawRoundRect(track, trackWidth, trackWidth, trackPaint)

        val fillHeight = (trackBottom - trackTop) * percent / 100f
        if (fillHeight > 0f) {
            val fill = RectF(
                track.left,
                trackBottom - fillHeight,
                track.right,
                trackBottom
            )
            canvas.drawRoundRect(fill, trackWidth, trackWidth, fillPaint)
        }

        // Marker at the end of the ultra-low section (35%).
        val ultraLowY = trackBottom - (trackBottom - trackTop) * 0.35f
        canvas.drawLine(centerX - dp(13f), ultraLowY, centerX + dp(13f), ultraLowY, tickPaint)

        val thumbY = trackBottom - fillHeight
        canvas.drawCircle(centerX, thumbY, dp(11f), fillPaint)
        canvas.drawCircle(centerX, thumbY, dp(5f), thumbPaint)

        canvas.drawText("100", centerX, trackTop - dp(9f), smallPaint)
        canvas.drawText("0", centerX, trackBottom + dp(19f), smallPaint)
        canvas.drawText(
            when {
                percent == 0 -> "SILENCIO"
                percent <= 35 -> "ULTRA BAJO"
                else -> "NORMAL"
            },
            centerX,
            height - dp(19f),
            footerPaint
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = true
                onInteraction()
                updateFromTouch(event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging) {
                    onInteraction()
                    updateFromTouch(event.y)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) updateFromTouch(event.y)
                dragging = false
                onInteraction()
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                onInteraction()
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun updateFromTouch(y: Float) {
        val top = dp(91f)
        val bottom = height - dp(54f)
        val usableHeight = (bottom - top).coerceAtLeast(1f)
        val fraction = (1f - ((y - top) / usableHeight)).coerceIn(0f, 1f)
        val next = (fraction * 100f).roundToInt().coerceIn(0, 100)
        if (next != percent) {
            percent = next
            invalidate()
            onPercentChanged(next)
        }
    }
}
