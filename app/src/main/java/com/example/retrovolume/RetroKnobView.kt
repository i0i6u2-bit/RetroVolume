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

    enum class Skin { FENDER, HIFI_2000 }

    var currentSkin: Skin = Skin.FENDER
        set(value) {
            field = value
            invalidate()
        }

    var isDocked: Boolean = false
        set(value) {
            field = value
            alpha = if (value) 0.55f else 1.0f
            invalidate()
        }

    var onVolumeChanged: ((Float) -> Unit)? = null
    var onMoveDelta: ((Int, Int) -> Unit)? = null
    var onDoubleTapCenter: (() -> Unit)? = null
    var onInteraction: (() -> Unit)? = null
    var onUndockRequest: (() -> Unit)? = null

    private var progress = 0.5f
    private var lastStep = 50
    private var lastAngle = 0f
    private var mode = 0

    private var lastRawX = 0f
    private var lastRawY = 0f
    private var lastClickTime = 0L

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EAE6DF")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EAE6DF")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val ledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (currentSkin == Skin.FENDER) {
            drawFenderSkin(canvas)
        } else {
            drawHiFiSkin(canvas)
        }
    }

    private fun drawFenderSkin(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val skirtRadius = min(cx, cy) * 0.92f
        val capRadius = skirtRadius * 0.62f

        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#66000000")
        canvas.drawCircle(cx, cy + 8f, skirtRadius, paint)

        // Вращение по часовой стрелке при увеличении громкости (progress 0 -> 1)
        val knobRotation = progress * 270f
        canvas.save()
        canvas.rotate(knobRotation, cx, cy)

        paint.color = Color.parseColor("#16171A")
        canvas.drawCircle(cx, cy, skirtRadius, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f
        paint.color = Color.parseColor("#383B42")
        canvas.drawCircle(cx, cy, skirtRadius - 1.5f, paint)
        paint.style = Paint.Style.FILL

        // Цифры от 1 до 10 против часовой стрелки, чтобы при повороте ручки по часовой
        // к нижней точке (60°) последовательно подходили 1, 2, 3 ... 10
        numberPaint.textSize = skirtRadius * 0.17f
        val numberRadius = (skirtRadius + capRadius) * 0.51f
        for (i in 1..10) {
            val deg = 60.0 - (i - 1) * 30.0
            val rad = Math.toRadians(deg)
            val nx = cx + (cos(rad) * numberRadius).toFloat()
            val ny = cy + (sin(rad) * numberRadius).toFloat()

            canvas.save()
            canvas.rotate((deg - 90.0).toFloat(), nx, ny)
            val offset = (numberPaint.descent() + numberPaint.ascent()) / 2f
            canvas.drawText(i.toString(), nx, ny - offset, numberPaint)
            canvas.restore()
        }

        val teethCount = 44
        val toothOuter = capRadius * 1.07f
        val toothInner = capRadius * 0.96f
        val toothPath = Path()
        for (i in 0 until teethCount * 2) {
            val r = if (i % 2 == 0) toothOuter else toothInner
            val angle = (i * Math.PI) / teethCount
            val px = cx + (cos(angle) * r).toFloat()
            val py = cy + (sin(angle) * r).toFloat()
            if (i == 0) toothPath.moveTo(px, py) else toothPath.lineTo(px, py)
        }
        toothPath.close()

        paint.shader = LinearGradient(
            cx - capRadius, cy - capRadius,
            cx + capRadius, cy + capRadius,
            Color.parseColor("#3B3E45"),
            Color.parseColor("#101114"),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(toothPath, paint)
        paint.shader = null

        paint.color = Color.parseColor("#1C1D21")
        canvas.drawCircle(cx, cy, capRadius * 0.95f, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.parseColor("#2E3138")
        canvas.drawCircle(cx, cy, capRadius * 0.94f, paint)
        paint.style = Paint.Style.FILL

        textPaint.color = Color.parseColor("#EAE6DF")
        textPaint.textSize = capRadius * 0.31f
        textPaint.letterSpacing = 0.06f
        val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText("VOLUME", cx, textY, textPaint)

        canvas.restore()

        val markerRad = Math.toRadians(60.0)
        val mx = cx + (cos(markerRad) * (skirtRadius * 0.94f)).toFloat()
        val my = cy + (sin(markerRad) * (skirtRadius * 0.94f)).toFloat()
        paint.color = Color.parseColor("#EAE6DF")
        canvas.drawCircle(mx, my, 4f, paint)
    }

    private fun drawHiFiSkin(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val outerRadius = min(cx, cy) * 0.92f
        val knobRadius = outerRadius * 0.76f

        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#CC14171C")
        canvas.drawCircle(cx, cy, outerRadius, paint)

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
        paint.shader = SweepGradient(cx, cy, colors, null)
        canvas.drawCircle(cx, cy, knobRadius, paint)

        paint.shader = null
        paint.color = Color.parseColor("#181B20")
        canvas.drawCircle(cx, cy, knobRadius * 0.62f, paint)

        textPaint.color = Color.parseColor("#00E5FF")
        textPaint.letterSpacing = 0f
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
        onInteraction?.invoke()

        if (isDocked) {
            if (event.action == MotionEvent.ACTION_UP) {
                onUndockRequest?.invoke()
            }
            return true
        }

        val cx = width / 2f
        val cy = height / 2f
        val dist = hypot(event.x - cx, event.y - cy)
        val angle = Math.toDegrees(atan2((event.y - cy).toDouble(), (event.x - cx).toDouble())).toFloat()

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                if (dist < width * 0.24f) {
                    mode = 2
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    val now = System.currentTimeMillis()
                    if (now - lastClickTime < 300) {
                        onDoubleTapCenter?.invoke()
                    }
                    lastClickTime = now
                } else {
                    mode = 1
                    lastAngle = angle
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (mode == 1) {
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
                } else if (mode == 2) {
                    val dx = (event.rawX - lastRawX).toInt()
                    val dy = (event.rawY - lastRawY).toInt()
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    onMoveDelta?.invoke(dx, dy)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mode = 0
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
