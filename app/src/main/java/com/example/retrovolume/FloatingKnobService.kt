package com.example.retrovolume

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.media.AudioManager
import android.media.audiofx.DynamicsProcessing
import android.os.Build
import android.os.IBinder
import android.view.*
import kotlin.math.ceil
import kotlin.math.log10

class FloatingKnobService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var knobView: RetroKnobView
    private lateinit var audioManager: AudioManager
    private var dynamicsProcessing: DynamicsProcessing? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        initAudioProcessor()
        setupFloatingKnob()
    }

    private fun startForegroundNotification() {
        val channelId = "retro_volume_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Ретро-регулятор громкости", NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("RetroVolume активен")
            .setContentText("Потяните за центр для перемещения, крутите ободок для громкости")
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .build()

        startForeground(1, notification)
    }

    private fun initAudioProcessor() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2, false, 0, false, 0, false, 0, false
                ).build()
                dynamicsProcessing = DynamicsProcessing(0, 0, config).apply { enabled = true }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun setupFloatingKnob() {
        val sizePx = (160 * resources.displayMetrics.density).toInt()

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        knobView = RetroKnobView(this)
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        knobView.setProgress(curVol.toFloat() / maxVol)

        knobView.onVolumeChanged = { progress -> applySmoothVolume(progress) }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var lastClickTime = 0L

        knobView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY

                    val now = System.currentTimeMillis()
                    if (now - lastClickTime < 300) {
                        stopSelf()
                    }
                    lastClickTime = now
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(knobView, params)
                    true
                }
                else -> false
            }
        }

        windowManager.addView(knobView, params)
    }

    private fun applySmoothVolume(progress: Float) {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (progress <= 0.005f) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            return
        }
        val exactStep = progress * maxVol
        val targetSystemStep = ceil(exactStep).toInt().coerceIn(1, maxVol)

        if (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) != targetSystemStep) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetSystemStep, 0)
        }

        val subStepRatio = exactStep / targetSystemStep
        val gainDb = (20.0 * log10(subStepRatio.toDouble())).toFloat().coerceIn(-15f, 0f)
        dynamicsProcessing?.setInputGainAllChannelsTo(gainDb)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::knobView.isInitialized) windowManager.removeView(knobView)
        dynamicsProcessing?.setInputGainAllChannelsTo(0f)
        dynamicsProcessing?.release()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
