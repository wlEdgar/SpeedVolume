package com.example.speedvolume

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val auto = c.getSharedPreferences("cfg", Context.MODE_PRIVATE).getBoolean("autostart", false)
        val ok = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (auto && ok) c.startForegroundService(Intent(c, SpeedVolumeService::class.java))
    }
}
