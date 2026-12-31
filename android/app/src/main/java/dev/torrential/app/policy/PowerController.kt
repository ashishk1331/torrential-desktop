package dev.torrential.app.policy

import android.content.Context
import android.net.wifi.WifiManager
import android.os.PowerManager

/** Keeps the CPU and Wi-Fi awake only while the engine has work and policy allows it. */
class PowerController(context: Context) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    private var wake: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Synchronized
    fun acquire() {
        if (wake == null) {
            wake = power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "torrential:engine")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        if (wifiLock == null) {
            wifiLock = wifi?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "torrential:wifi")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    @Synchronized
    fun release() {
        try {
            wake?.release()
        } catch (_: Exception) {
        }
        wake = null
        try {
            wifiLock?.release()
        } catch (_: Exception) {
        }
        wifiLock = null
    }
}
