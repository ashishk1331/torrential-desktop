package dev.torrential.app.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.torrential.app.MainActivity
import dev.torrential.app.policy.NetworkMonitor
import dev.torrential.app.policy.PolicyStore
import dev.torrential.app.policy.PowerController
import dev.torrential.app.policy.PowerState
import dev.torrential.app.web.AppCookie
import dev.torrential.app.web.AppStart
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL

/** Foreground service that keeps the on-device engine alive while downloads or playback need it. */
class EngineService : Service() {
    private lateinit var supervisor: EngineSupervisor
    private var networkMonitor: NetworkMonitor? = null
    private var power: PowerController? = null
    private var powerThread: Thread? = null
    @Volatile
    private var stopping = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEngine(intent.getLongExtra(EXTRA_STOP_TOKEN, -1L))
            return START_NOT_STICKY
        }
        val endpoint = endpoint(applicationContext)
        if (!::supervisor.isInitialized) {
            supervisor = EngineSupervisor(applicationContext, endpoint.port, endpoint.secret)
        }
        stopping = false
        val monitor = networkMonitor ?: NetworkMonitor(applicationContext, PolicyStore(applicationContext)).also {
            networkMonitor = it
            it.start()
        }
        monitor.update()
        val notification = notification("Starting Torrential engine")
        startForeground(NOTIFICATION_ID, notification)
        supervisor.setStatusListener { message ->
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, notification(message))
        }
        if (supervisor.isRunning) {
            status(true, null)
        } else {
            Thread {
                val started = supervisor.start()
                status(started, if (started) null else supervisor.lastFailure)
                val manager = getSystemService(NotificationManager::class.java)
                manager.notify(NOTIFICATION_ID, notification(if (started) "Torrential engine running" else "Torrential engine could not start"))
            }.start()
        }
        startPowerMonitor()
        return START_STICKY
    }

    private fun status(ready: Boolean, error: String?) {
        getSharedPreferences(STATUS_PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_READY, ready)
            .putString(KEY_ERROR, error)
            .apply()
    }

    private fun stopEngine(token: Long) {
        stopping = true
        powerThread?.interrupt()
        powerThread = null
        networkMonitor?.stop()
        networkMonitor = null
        Thread {
            try {
                if (::supervisor.isInitialized) supervisor.stop()
            } catch (_: Exception) {
            } finally {
                power?.release()
                power = null
                status(false, null)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopGate.complete(token)
                stopSelf()
            }
        }.start()
    }

    private fun startPowerMonitor() {
        if (powerThread?.isAlive == true) return
        val locks = power ?: PowerController(applicationContext).also { power = it }
        powerThread = Thread {
            while (!stopping) {
                val active = try {
                    PowerState.keepsLocks(activeJobStates())
                } catch (_: Exception) {
                    false
                }
                if (active) locks.acquire() else locks.release()
                try {
                    Thread.sleep(1_000)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }.apply {
            name = "torrential-power"
            isDaemon = true
            start()
        }
    }

    private fun activeJobStates(): List<String> {
        val endpoint = endpoint(applicationContext)
        val url = URL("http://127.0.0.1:${endpoint.port}/api/jobs")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 2_000
            readTimeout = 2_000
            if (AppCookie.isValidSecret(endpoint.secret)) setRequestProperty("Cookie", "${AppCookie.NAME}=${endpoint.secret}")
        }
        return try {
            if (connection.responseCode != 200) return emptyList()
            val body = connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            val jobs = JSONObject(body).optJSONArray("jobs") ?: return emptyList()
            val states = mutableListOf<String>()
            for (i in 0 until jobs.length()) {
                val state = jobs.optJSONObject(i)?.optString("state").orEmpty()
                if (state.isNotEmpty()) states.add(state)
            }
            states
        } finally {
            connection.disconnect()
        }
    }

    override fun onDestroy() {
        stopping = true
        powerThread?.interrupt()
        powerThread = null
        networkMonitor?.stop()
        networkMonitor = null
        power?.release()
        power = null
        if (::supervisor.isInitialized) {
            val current = supervisor
            Thread { current.stop() }.start()
        }
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Torrential engine",
                NotificationManager.IMPORTANCE_LOW,
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, EngineService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Torrential")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, getString(android.R.string.cancel), stop)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "torrential-engine"
        const val NOTIFICATION_ID = 47
        const val ACTION_STOP = "dev.torrential.app.engine.STOP"
        const val EXTRA_STOP_TOKEN = "dev.torrential.app.engine.STOP_TOKEN"
        const val STATUS_PREFS = "torrential_engine"
        const val KEY_READY = "ready"
        const val KEY_ERROR = "error"

        private val endpoints = EngineEndpointStore()
        private val stopGate = EngineStopGate()

        fun endpoint(context: Context): EngineEndpoint =
            endpoints.currentOrCreate({ choosePort(context) }, { EngineEnvironment.newSecret() })

        fun start(context: Context) {
            endpoint(context)
            val intent = Intent(context, EngineService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun stop(context: Context): Long {
            val token = stopGate.next()
            val intent = Intent(context, EngineService::class.java)
                .setAction(ACTION_STOP)
                .putExtra(EXTRA_STOP_TOKEN, token)
            context.startService(intent)
            return token
        }

        fun awaitStopped(token: Long, timeoutMs: Long): Boolean = stopGate.await(token, timeoutMs)

        private fun choosePort(context: Context): Int {
            val prefs = context.getSharedPreferences("torrential_app", Context.MODE_PRIVATE)
            val saved = prefs.getInt("engine_port", EngineProtocol.DEFAULT_PORT)
            val chosen = AppStart.choosePort(saved, { isFree(it) }, {
                try {
                    ServerSocket(0).use { it.localPort }
                } catch (_: Exception) {
                    EngineProtocol.DEFAULT_PORT
                }
            })
            prefs.edit().putInt("engine_port", chosen).apply()
            return chosen
        }

        private fun isFree(candidate: Int): Boolean = try {
            ServerSocket(candidate).use { true }
        } catch (_: Exception) {
            false
        }
    }
}
