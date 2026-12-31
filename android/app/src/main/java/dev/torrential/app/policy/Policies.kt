package dev.torrential.app.policy

import android.content.Context
import android.content.SharedPreferences

data class NetworkPolicy(
    val unmeteredOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val pauseOnLowBattery: Boolean = false,
)

data class StoragePolicy(
    val minimumFreeBytes: Long = 512L * 1024 * 1024,
)

class PolicyStore(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("torrential_policy", Context.MODE_PRIVATE)

    var unmeteredOnly: Boolean
        get() = prefs.getBoolean("unmetered_only", true)
        set(value) = prefs.edit().putBoolean("unmetered_only", value).apply()

    var chargingOnly: Boolean
        get() = prefs.getBoolean("charging_only", false)
        set(value) = prefs.edit().putBoolean("charging_only", value).apply()

    var pauseOnLowBattery: Boolean
        get() = prefs.getBoolean("pause_on_low_battery", false)
        set(value) = prefs.edit().putBoolean("pause_on_low_battery", value).apply()

    var minimumFreeGiB: Int
        get() = prefs.getInt("minimum_free_gib", 1)
        set(value) = prefs.edit().putInt("minimum_free_gib", value).apply()

    fun networkPolicy(): NetworkPolicy = NetworkPolicy(unmeteredOnly, chargingOnly, pauseOnLowBattery)
    fun storagePolicy(): StoragePolicy = StoragePolicy(minimumFreeBytes = minimumFreeGiB.toLong() * 1024 * 1024 * 1024)
}
