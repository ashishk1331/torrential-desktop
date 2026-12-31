package dev.torrential.app.policy

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/** Writes the engine's network file from Android's connectivity and the user's policy. */
class NetworkMonitor(private val context: Context, private val store: PolicyStore) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val file = File(File(context.filesDir, "engine").apply { mkdirs() }, "network.json")
    private val handler = Handler(Looper.getMainLooper())
    @Volatile
    private var started = false
    @Volatile
    private var hold = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = update()
        override fun onLost(network: Network) = update()
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = update()
        override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) = update()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!started) return
            update()
            handler.postDelayed(this, 2_000)
        }
    }

    fun start() {
        if (started) return
        started = true
        try {
            connectivity?.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
        }
        handler.post(tick)
    }

    fun stop() {
        started = false
        handler.removeCallbacks(tick)
        try {
            connectivity?.unregisterNetworkCallback(callback)
        } catch (_: Exception) {
        }
    }

    fun isHeld(): Boolean = hold

    fun update() {
        val network = connectivity?.activeNetwork
        val capabilities = network?.let { connectivity.getNetworkCapabilities(it) }
        val link = network?.let { connectivity.getLinkProperties(it) }
        val battery = context.getSystemService(BatteryManager::class.java)
        val charging = battery?.isCharging == true
        val batteryLevel = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
        val metered = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) != true
        val policy = store.networkPolicy()
        hold = (policy.unmeteredOnly && metered) ||
            (policy.chargingOnly && !charging) ||
            (policy.pauseOnLowBattery && batteryLevel <= 15)
        val json = JSONObject()
        val dns = JSONArray()
        link?.dnsServers?.forEach { address ->
            if (address is Inet4Address || !address.isLinkLocalAddress) dns.put(address.hostAddress ?: "")
        }
        json.put("dns", dns)
        val interfaces = JSONArray()
        try {
            for (iface in NetworkInterface.getNetworkInterfaces()) {
                if (!iface.isUp || iface.isLoopback) continue
                val addresses = iface.inetAddresses.toList()
                val ip = addresses.firstOrNull { it is Inet4Address }?.hostAddress
                    ?: addresses.firstOrNull()?.hostAddress ?: continue
                interfaces.put(JSONObject().put("name", iface.name).put("ip", ip))
            }
        } catch (_: Exception) {
        }
        json.put("interfaces", interfaces)
        json.put("hold", hold)
        val temp = File(file.parentFile, "network.json.tmp")
        temp.writeText(json.toString())
        if (!temp.renameTo(file)) {
            file.writeText(json.toString())
            temp.delete()
        }
    }
}
