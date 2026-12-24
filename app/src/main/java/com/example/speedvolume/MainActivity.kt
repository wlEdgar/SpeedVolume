package com.example.speedvolume

import android.Manifest
import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.AdapterView
import android.widget.*

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button
    private var running = false

    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            status.text = "目前時速：%.0f km/h\n目前音量：%d%%".format(
                i.getFloatExtra("kmh", 0f), i.getIntExtra("pct", 0))
        }
    }

    private fun slider(root: LinearLayout, label: String, key: String, min: Int, max: Int, def: Int, unit: String) {
        val p = getSharedPreferences("cfg", MODE_PRIVATE)
        val tv = TextView(this).apply { textSize = 16f; setPadding(0, 32, 0, 0) }
        val sb = SeekBar(this)
        sb.max = max - min
        sb.progress = p.getInt(key, def) - min
        fun upd() { tv.text = "$label：${sb.progress + min} $unit" }
        upd()
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, v: Int, u: Boolean) {
                upd(); p.edit().putInt(key, v + min).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        root.addView(tv); root.addView(sb)
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }
        root.addView(TextView(this).apply { text = "時速音量"; textSize = 28f })
        root.addView(TextView(this).apply {
            text = "車速越快，音樂音量越大。請先在音樂 App 開始播放。"
            setPadding(0, 16, 0, 0)
        })
        slider(root, "起始速度（此速度以下為最小音量）", "minSpeed", 0, 60, 0, "km/h")
        slider(root, "最高速度（此速度以上為最大音量）", "maxSpeed", 30, 160, 100, "km/h")
        slider(root, "最小音量", "minVol", 0, 100, 20, "%")
        slider(root, "最大音量", "maxVol", 0, 100, 100, "%")

        val p = getSharedPreferences("cfg", MODE_PRIVATE)
        val types = intArrayOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_ALARM, AudioManager.STREAM_VOICE_CALL)
        val names = arrayOf("媒體音量（預設）", "系統音量", "鬧鐘音量", "通話音量")
        root.addView(TextView(this).apply { text = "要調整的音量通道（CarPlay 無效時請換一個，用下方測試）"; setPadding(0, 32, 0, 0) })
        root.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, names)
            setSelection(types.indexOf(p.getInt("stream", AudioManager.STREAM_MUSIC)).coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(a: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    p.edit().putInt("stream", types[pos]).apply()
                }
                override fun onNothingSelected(a: AdapterView<*>?) {}
            }
        })
        root.addView(Button(this).apply {
            text = "測試：音量先降到最小，2 秒後升到最大"
            setOnClickListener {
                val am = getSystemService(AUDIO_SERVICE) as AudioManager
                val st = p.getInt("stream", AudioManager.STREAM_MUSIC)
                try {
                    am.setStreamVolume(st, 0, AudioManager.FLAG_SHOW_UI)
                    Handler(Looper.getMainLooper()).postDelayed({
                        try { am.setStreamVolume(st, am.getStreamMaxVolume(st), AudioManager.FLAG_SHOW_UI) } catch (e: Exception) {}
                    }, 2000)
                } catch (e: Exception) { Toast.makeText(this@MainActivity, "此通道無法調整", Toast.LENGTH_SHORT).show() }
            }
        })
        root.addView(CheckBox(this).apply {
            text = "使用 Root 模擬音量鍵（系統音量無效時開啟）"
            isChecked = p.getBoolean("root", false)
            setOnCheckedChangeListener { _, c -> p.edit().putBoolean("root", c).apply() }
        })
        root.addView(TextView(this).apply {
            text = "Root 模式：開始前請把車機音量調到你要的「低速音量」，App 以此為基準往上加格數。"
            setPadding(0, 8, 0, 0)
        })
        slider(root, "Root 模式最多往上加幾格音量", "steps", 1, 30, 8, "格")
        root.addView(Button(this).apply {
            text = "Root 測試：音量+3 格，2 秒後 -3 格"
            setOnClickListener {
                RootShell.keys(24, 3) { ok ->
                    runOnUiThread { Toast.makeText(this@MainActivity,
                        if (ok) "已送出，請聽音量是否變大再變小" else "失敗：此車機沒有 root 權限", Toast.LENGTH_LONG).show() }
                }
                Handler(Looper.getMainLooper()).postDelayed({ RootShell.keys(25, 3) }, 2000)
            }
        })
        root.addView(CheckBox(this).apply {
            text = "車機開機後自動啟動（不需手動開啟 App）"
            isChecked = p.getBoolean("autostart", false)
            setOnCheckedChangeListener { _, c -> p.edit().putBoolean("autostart", c).apply() }
        })

        status = TextView(this).apply {
            textSize = 20f; setPadding(0, 48, 0, 24); text = "尚未啟動"; setTextColor(Color.DKGRAY)
        }
        toggle = Button(this).apply { text = "開始"; setOnClickListener { onToggle() } }
        root.addView(status); root.addView(toggle)
        setContentView(ScrollView(this).apply { addView(root) })
        if (p.getBoolean("autostart", false) &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startForegroundService(Intent(this, SpeedVolumeService::class.java))
            running = true; toggle.text = "停止"; status.text = "等待 GPS 訊號…"
        }
    }

    private fun onToggle() {
        if (running) {
            stopService(Intent(this, SpeedVolumeService::class.java))
            running = false; toggle.text = "開始"; status.text = "已停止"
            return
        }
        val need = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) need += Manifest.permission.POST_NOTIFICATIONS
        if (need.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            requestPermissions(need.toTypedArray(), 1); return
        }
        startForegroundService(Intent(this, SpeedVolumeService::class.java))
        running = true; toggle.text = "停止"; status.text = "等待 GPS 訊號…"
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) onToggle()
        else Toast.makeText(this, "需要定位權限才能取得時速", Toast.LENGTH_LONG).show()
    }

    override fun onStart() {
        super.onStart()
        val f = IntentFilter("speedvolume.UPDATE")
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(rx, f, RECEIVER_NOT_EXPORTED) else registerReceiver(rx, f)
    }
    override fun onStop() { unregisterReceiver(rx); super.onStop() }
}
