package com.example.retrovolume

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("retro_prefs", Context.MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.parseColor("#14161A"))
            setPadding(56, 80, 56, 56)
        }

        val title = TextView(this).apply {
            text = "RetroVolume"
            setTextColor(Color.WHITE)
            textSize = 26f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 16)
        }

        val subtitle = TextView(this).apply {
            text = "• Крутите ободок для плавной громкости\n• Тяните за центр, чтобы двигать\n• Двойной тап по центру закрывает виджет"
            setTextColor(Color.parseColor("#9AA1AB"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }

        val skinLabel = TextView(this).apply {
            text = "Стиль регулятора:"
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(0, 0, 0, 12)
        }

        val radioGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(0, 0, 0, 36)
        }

        val rbFender = RadioButton(this).apply {
            text = "Гитарная ручка (Fender Top Hat)"
            setTextColor(Color.WHITE)
            id = 1001
        }
        val rbHiFi = RadioButton(this).apply {
            text = "Музыкальный центр 2000-х (Hi-Fi LED)"
            setTextColor(Color.WHITE)
            id = 1002
        }
        radioGroup.addView(rbFender)
        radioGroup.addView(rbHiFi)

        val savedSkin = prefs.getString("knob_skin", "FENDER")
        radioGroup.check(if (savedSkin == "HIFI_2000") 1002 else 1001)
        radioGroup.setOnCheckedChangeListener { _, checkedId ->
            val skin = if (checkedId == 1002) "HIFI_2000" else "FENDER"
            prefs.edit().putString("knob_skin", skin).apply()
            updateRunningService()
        }

        val currentSize = prefs.getInt("knob_size_dp", 180)
        val sizeLabel = TextView(this).apply {
            text = "Размер ручки: $currentSize dp"
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(0, 0, 0, 8)
        }

        val sizeSeekBar = SeekBar(this).apply {
            max = 140
            progress = currentSize - 120
            setPadding(0, 0, 0, 36)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    val dp = 120 + value
                    sizeLabel.text = "Размер ручки: $dp dp"
                    prefs.edit().putInt("knob_size_dp", dp).apply()
                    updateRunningService()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val dockSwitch = Switch(this).apply {
            text = "Прятать к краю экрана через 3 сек."
            setTextColor(Color.WHITE)
            textSize = 16f
            isChecked = prefs.getBoolean("auto_dock", true)
            setPadding(0, 0, 0, 56)
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("auto_dock", isChecked).apply()
                updateRunningService()
            }
        }

        val btnStart = Button(this).apply {
            text = "Запустить регулятор"
            textSize = 16f
            setOnClickListener { checkPermissionAndStart() }
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(skinLabel)
        root.addView(radioGroup)
        root.addView(sizeLabel)
        root.addView(sizeSeekBar)
        root.addView(dockSwitch)
        root.addView(btnStart)

        setContentView(root)
    }

    private fun updateRunningService() {
        if (Settings.canDrawOverlays(this)) {
            val intent = Intent(this, FloatingKnobService::class.java)
            startService(intent)
        }
    }

    private fun checkPermissionAndStart() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } else {
            val serviceIntent = Intent(this, FloatingKnobService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            finish()
        }
    }
}
