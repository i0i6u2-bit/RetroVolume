package com.example.retrovolume

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

class RetroKnobView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onVolumeChanged: ((Float) -> Unit)? = null
    var onCenterClick: (() -> Unit)? = null

    private var progress = 0.5f
    private var lastStep = 50
    private var lastAngle = 0f
    private var isDragging = false

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
        isFakeBoldText = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val outerRadius = min(cx, cy) * 0.92f
        val knobRadius = outerRadius * 0.76f

        basePaint.shader = null
        basePaint.color = Color.parseColor("#CC14171C")
        canvas.drawCircle(cx, cy, outerRadius, basePaint)

        val totalTicks = 36
        for (i in 0..totalTicks) {
            val fraction = i.toFloat() / totalTicks
            val angleRad = Math.toRadians(135.0 + fraction * 270.0)
            tickPaint.color = if (fraction <= progress) Color.parseColor("#00E5FF") else Color.parseColor("#3A404A")
            canvas.drawLine(
                cx + (cos(angleRad) * (outerRadius * 0.84f)).toFloat(),
                cy + (sin(angleRad) * (outerRadius * 0.84f)).toFloat(),
                cx + (cos(angleRad) * (outerRadius * 0.94f)).toFloat(),
                cy + (sin(angleRad) * (outerRadius * 0.94f)).toFloat(),
                tickPaint
            )
        }

        val colors = intArrayOf(
            Color.parseColor("#4A5058"),
            Color.parseColor("#A5ACB8"),
            Color.parseColor("#353A40"),
            Color.parseColor("#9299A6"),
            Color.parseColor("#4A5058")
        )
        basePaint.shader = SweepGradient(cx, cy, colors, null)
        canvas.drawCircle(cx, cy, knobRadius, basePaint)

        basePaint.shader = null
        basePaint.color = Color.parseColor("#181B20")
        canvas.drawCircle(cx, cy, knobRadius * 0.62f, basePaint)

        textPaint.textSize = knobRadius * 0.36f
        val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText("${(progress * 100).toInt()}", cx, textY, textPaint)

        val currentAngleRad = Math.toRadians(135.0 + progress * 270.0)
        ledPaint.strokeWidth = 8f
        canvas.drawLine(
            cx + (cos(currentAngleRad) * (knobRadius * 0.68f)).toFloat(),
            cy + (sin(currentAngleRad) * (knobRadius * 0.68f)).toFloat(),
            cx + (cos(currentAngleRad) * (knobRadius * 0.92f)).toFloat(),
            cy + (sin(currentAngleRad) * (knobRadius * 0.92f)).toFloat(),
            ledPaint
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val cx = width / 2f
        val cy = height / 2f
        val dist = hypot(event.x - cx, event.y - cy)
        val angle = Math.toDegrees(atan2((event.y - cy).toDouble(), (event.x - cx).toDouble())).toFloat()

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                if (dist < width * 0.22f) {
                    isDragging = false
                    return false
                }
                isDragging = true
                lastAngle = angle
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isDragging) return false
                var delta = angle - lastAngle
                if (delta > 180) delta -= 360
                if (delta < -180) delta += 360

                progress = (progress + delta / 270f).coerceIn(0f, 1f)
                lastAngle = angle

                val currentStep = (progress * 100).toInt()
                if (currentStep != lastStep) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    lastStep = currentStep
                }
                onVolumeChanged?.invoke(progress)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    fun setProgress(value: Float) {
        progress = value.coerceIn(0f, 1f)
        lastStep = (progress * 100).toInt()
        invalidate()
    }
}
