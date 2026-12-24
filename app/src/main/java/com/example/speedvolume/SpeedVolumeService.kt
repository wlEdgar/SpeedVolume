package com.example.speedvolume

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.os.Build
import android.os.IBinder

class SpeedVolumeService : Service(), LocationListener {

    private lateinit var audio: AudioManager
    private lateinit var lm: LocationManager
    private var smoothed = 0f
    private var lastIndex = -1
    private var stream = AudioManager.STREAM_MUSIC
    private var rootMode = false
    private var steps = 8
    private var cur = 0
    private var lastSend = 0L

    // 設定：速度範圍 (km/h)、音量範圍 (%)
    private var minSpeed = 0f
    private var maxSpeed = 100f
    private var minVol = 20
    private var maxVol = 100

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val p = getSharedPreferences("cfg", Context.MODE_PRIVATE)
        minSpeed = p.getInt("minSpeed", 0).toFloat()
        maxSpeed = p.getInt("maxSpeed", 100).toFloat()
        minVol = p.getInt("minVol", 20)
        maxVol = p.getInt("maxVol", 100)
        stream = p.getInt("stream", AudioManager.STREAM_MUSIC)
        lastIndex = -1
        rootMode = p.getBoolean("root", false)
        steps = p.getInt("steps", 8)
        cur = 0

        audio = getSystemService(AUDIO_SERVICE) as AudioManager
        lm = getSystemService(LOCATION_SERVICE) as LocationManager
        startForegroundNow()
        requestUpdates()
        return START_STICKY
    }

    private fun startForegroundNow() {
        val ch = "speedvolume"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ch, "時速音量", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, ch)
            .setContentTitle("時速音量執行中")
            .setContentText("音量會依車速自動調整")
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(1, n)
    }

    @SuppressLint("MissingPermission")
    private fun requestUpdates() {
        try {
            lm.removeUpdates(this)
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this)
        } catch (e: Exception) { stopSelf() }
    }

    override fun onLocationChanged(loc: Location) {
        val kmh = if (loc.hasSpeed()) loc.speed * 3.6f else 0f
        // 指數平滑，避免 GPS 抖動造成音量忽大忽小
        smoothed = if (smoothed == 0f) kmh else smoothed * 0.7f + kmh * 0.3f
        val ratio = ((smoothed - minSpeed) / (maxSpeed - minSpeed)).coerceIn(0f, 1f)
        if (rootMode) { rootStep(ratio); return }
        val pct = minVol + (maxVol - minVol) * ratio
        val max = audio.getStreamMaxVolume(stream)
        val idx = Math.round(max * pct / 100f).coerceIn(0, max)
        if (idx != lastIndex) {
            try { audio.setStreamVolume(stream, idx, 0) } catch (e: Exception) {}
            lastIndex = idx
        }
        sendBroadcast(Intent("speedvolume.UPDATE").setPackage(packageName)
            .putExtra("kmh", smoothed).putExtra("pct", (idx * 100 / max)))
    }

    private fun rootStep(ratio: Float) {
        val target = Math.round(steps * ratio)
        val now = System.currentTimeMillis()
        if (target != cur && now - lastSend > 1500) {
            val d = target - cur
            RootShell.keys(if (d > 0) 24 else 25, Math.abs(d))
            cur = target
            lastSend = now
        }
        sendBroadcast(Intent("speedvolume.UPDATE").setPackage(packageName)
            .putExtra("kmh", smoothed).putExtra("pct", cur * 100 / steps))
    }

    override fun onDestroy() {
        lm.removeUpdates(this)
        super.onDestroy()
    }
}
