package com.example.retrovolume

import android.animation.ValueAnimator
import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.media.AudioManager
import android.media.audiofx.DynamicsProcessing
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.*
import android.view.animation.DecelerateInterpolator
import kotlin.math.ceil
import kotlin.math.log10

class FloatingKnobService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var knobView: RetroKnobView
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var audioManager: AudioManager
    private var dynamicsProcessing: DynamicsProcessing? = null

    private val handler = Handler(Looper.getMainLooper())
    private var autoDockEnabled = true
    private var undockedX = 0
    private var isInternalVolumeChange = false

    private val dockRunnable = Runnable { dockToNearestEdge() }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (isInternalVolumeChange) return
            if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                if (streamType == AudioManager.STREAM_MUSIC && ::knobView.isInitialized) {
                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    knobView.setProgress(curVol.toFloat() / maxVol)
                    dynamicsProcessing?.setInputGainAllChannelsTo(0f)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(volumeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(volumeReceiver, filter)
        }

        initAudioProcessor()
        setupFloatingKnob()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        applySettingsFromPrefs()
        return START_STICKY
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
            .setContentText("Крутите ободок для громкости, тяните центр для перемещения")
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
        val prefs = getSharedPreferences("retro_prefs", Context.MODE_PRIVATE)
        val sizeDp = prefs.getInt("knob_size_dp", 180)
        val sizePx = (sizeDp * resources.displayMetrics.density).toInt()

        params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        knobView = RetroKnobView(this)
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        knobView.setProgress(curVol.toFloat() / maxVol)

        knobView.onVolumeChanged = { progress -> applySmoothVolume(progress) }
        knobView.onMoveDelta = { dx, dy ->
            params.x += dx
            params.y += dy
            windowManager.updateViewLayout(knobView, params)
        }
        knobView.onDoubleTapCenter = { stopSelf() }
        knobView.onInteraction = { resetDockTimer() }
        knobView.onUndockRequest = { undockFromEdge() }

        windowManager.addView(knobView, params)
        applySettingsFromPrefs()
    }

    private fun applySettingsFromPrefs() {
        if (!::knobView.isInitialized) return
        val prefs = getSharedPreferences("retro_prefs", Context.MODE_PRIVATE)
        val skinName = prefs.getString("knob_skin", "FENDER")
        val sizeDp = prefs.getInt("knob_size_dp", 180)
        autoDockEnabled = prefs.getBoolean("auto_dock", true)

        knobView.currentSkin = if (skinName == "HIFI_2000") {
            RetroKnobView.Skin.HIFI_2000
        } else {
            RetroKnobView.Skin.FENDER
        }

        val sizePx = (sizeDp * resources.displayMetrics.density).toInt()
        params.width = sizePx
        params.height = sizePx
        if (knobView.isDocked) {
            knobView.isDocked = false
            params.x = 0
        }
        windowManager.updateViewLayout(knobView, params)
        resetDockTimer()
    }

    private fun resetDockTimer() {
        handler.removeCallbacks(dockRunnable)
        if (autoDockEnabled && !knobView.isDocked) {
            handler.postDelayed(dockRunnable, 3000L)
        }
    }

    private fun dockToNearestEdge() {
        if (!autoDockEnabled || knobView.isDocked) return
        val screenWidth = resources.displayMetrics.widthPixels
        val halfScreen = screenWidth / 2
        val peekWidth = (38 * resources.displayMetrics.density).toInt()

        undockedX = params.x
        val targetX = if (params.x >= 0) {
            halfScreen + (params.width / 2) - peekWidth
        } else {
            -halfScreen - (params.width / 2) + peekWidth
        }

        knobView.isDocked = true
        animateX(params.x, targetX)
    }

    private fun undockFromEdge() {
        if (!knobView.isDocked) return
        knobView.isDocked = false

        val screenWidth = resources.displayMetrics.widthPixels
        val maxSafeX = (screenWidth / 2) - (params.width / 2) - 20
        val targetX = undockedX.coerceIn(-maxSafeX, maxSafeX)

        animateX(params.x, targetX)
        resetDockTimer()
    }

    private fun animateX(fromX: Int, toX: Int) {
        ValueAnimator.ofInt(fromX, toX).apply {
            duration = 260
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                if (::knobView.isInitialized && knobView.isAttachedToWindow) {
                    params.x = anim.animatedValue as Int
                    windowManager.updateViewLayout(knobView, params)
                }
            }
            start()
        }
    }

    private fun applySmoothVolume(progress: Float) {
        isInternalVolumeChange = true
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (progress <= 0.005f) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            handler.postDelayed({ isInternalVolumeChange = false }, 150)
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

        handler.postDelayed({ isInternalVolumeChange = false }, 150)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(volumeReceiver) } catch (_: Exception) {}
        if (::knobView.isInitialized) windowManager.removeView(knobView)
        dynamicsProcessing?.setInputGainAllChannelsTo(0f)
        dynamicsProcessing?.release()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
