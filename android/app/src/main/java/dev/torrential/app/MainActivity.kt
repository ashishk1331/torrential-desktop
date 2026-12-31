package dev.torrential.app

import android.annotation.SuppressLint
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import dev.torrential.app.engine.EngineProtocol
import dev.torrential.app.engine.EngineService
import dev.torrential.app.engine.IncomingTorrentSender
import dev.torrential.app.intents.IncomingTorrent
import dev.torrential.app.intents.IntentRouter
import dev.torrential.app.web.AppCookie
import dev.torrential.app.web.AppStart
import dev.torrential.app.web.MediaKeys
import dev.torrential.app.policy.PolicyStore
import dev.torrential.app.policy.SettingsActivity
import dev.torrential.app.storage.DownloadStore
import dev.torrential.app.web.WebViewConfig
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.net.URLEncoder

class MainActivity : ComponentActivity() {
    private lateinit var root: FrameLayout
    private lateinit var webContainer: FrameLayout
    private val prefs by lazy { getSharedPreferences("torrential_engine", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())

    private var isTv: Boolean = false
    private var resumed: Boolean = false
    private var webView: WebView? = null
    private var port: Int = EngineProtocol.DEFAULT_PORT
    private var secret: String = ""
    private var fullscreenView: View? = null
    private var frontCallback: WebChromeClient.CustomViewCallback? = null
    private var fullscreenContainer: FrameLayout? = null
    private var pendingIncoming: IncomingTorrent? = null
    private var readyPoll: Runnable? = null
    private var currentFailure: String? = null
    private var videoPlaying: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.setBackgroundDrawableResource(R.color.paper)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        root = findViewById(R.id.root)
        root.setBackgroundResource(R.color.paper)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            if (fullscreenView != null || isTv) {
                view.setPadding(0, 0, 0, 0)
                insets
            } else {
                val bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout() or
                        WindowInsetsCompat.Type.ime(),
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsetsCompat.CONSUMED
            }
        }
        webContainer = findViewById(R.id.webview_container)
        isTv = ScreenKind.of(
            (getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).currentModeType,
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK),
            resources.configuration.smallestScreenWidthDp,
        ) == DeviceClass.Tv
        requestedOrientation = if (isTv) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        applyWindowMode()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleBack()
        })
        pendingIncoming = IntentRouter.read(intent)
        startEngineAndPage()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incoming = IntentRouter.read(intent) ?: return
        if (prefs.getBoolean(EngineService.KEY_READY, false)) IntentRouter.confirm(this, incoming) { openIncoming(it) }
        else pendingIncoming = incoming
    }

    private fun startEngineAndPage() {
        currentFailure = null
        if (!checkWebViewSupported()) return
        prefs.edit().putBoolean(EngineService.KEY_READY, false).remove(EngineService.KEY_ERROR).apply()
        val endpoint = EngineService.endpoint(this)
        port = endpoint.port
        secret = endpoint.secret
        val view = ensureWebView() ?: return
        view.visibility = View.VISIBLE
        val origin = "http://127.0.0.1:$port"
        val header = AppCookie.header(secret)
        if (header == null) {
            EngineService.start(this)
            view.loadUrl(WebViewConfig.urlFor(EngineOrigin("http", "127.0.0.1", port), isTv))
            pollEngineReady()
            return
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setCookie(origin, header, ValueCallback { _ ->
                EngineService.start(this@MainActivity)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        view.loadUrl(WebViewConfig.urlFor(EngineOrigin("http", "127.0.0.1", port), isTv))
                        pollEngineReady()
                    }
                }
            })
        }
    }

    private fun pollEngineReady() {
        readyPoll?.let { handler.removeCallbacks(it) }
        val startedAt = System.currentTimeMillis()
        val poll = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) return
                if (prefs.getBoolean(EngineService.KEY_READY, false)) {
                    markReady()
                    return
                }
                val error = prefs.getString(EngineService.KEY_ERROR, null)
                if (!error.isNullOrBlank()) {
                    showEngineFailure(error)
                    return
                }
                if (System.currentTimeMillis() - startedAt > 20_000) {
                    showEngineFailure("The engine did not start within 20 seconds.")
                    return
                }
                handler.postDelayed(this, 150)
            }
        }
        readyPoll = poll
        handler.post(poll)
    }

    private fun markReady() {
        currentFailure = null
        webView?.evaluateJavascript("document.documentElement.dataset.torrentialApp='ready'", null)
        pendingIncoming?.let { incoming ->
            pendingIncoming = null
            IntentRouter.confirm(this, incoming) { openIncoming(it) }
        }
    }

    private fun showEngineFailure(reason: String) {
        val view = webView ?: return
        val sentence = AppStart.failureMessage(reason)
        currentFailure = sentence
        view.evaluateJavascript("document.documentElement.dataset.torrentialApp='failed'", null)
        view.evaluateJavascript(AppStart.failureScript(sentence), null)
    }

    private fun retryEngine() {
        readyPoll?.let { handler.removeCallbacks(it) }
        currentFailure = null
        webView?.evaluateJavascript("var old=document.getElementById('torrential-failure');if(old)old.remove();document.documentElement.dataset.torrentialApp='starting';", null)
        val token = EngineService.stop(this)
        Thread {
            EngineService.awaitStopped(token, 15_000)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) startEngineAndPage()
            }
        }.start()
    }

    private fun openIncoming(incoming: IncomingTorrent) {
        val view = webView ?: return
        if (!DownloadStore.hasRoom(this, PolicyStore(this).storagePolicy())) {
            Toast.makeText(this, "Not enough free space for downloads", Toast.LENGTH_LONG).show()
            return
        }
        when (incoming) {
            is IncomingTorrent.Magnet -> {
                val encoded = URLEncoder.encode(incoming.uri, "UTF-8").replace("+", "%20")
                view.loadUrl("http://127.0.0.1:$port/watch/$encoded")
            }
            is IncomingTorrent.TorrentFile -> {
                val dir = DownloadStore.downloadDirectory(this)
                Thread {
                    val id = IncomingTorrentSender.send(applicationContext, incoming.uri, port, secret, dir)
                    runOnUiThread {
                        if (id == null) {
                            Toast.makeText(this, "Could not add that torrent file", Toast.LENGTH_LONG).show()
                        } else {
                            view.loadUrl("http://127.0.0.1:$port/watch/$id")
                        }
                    }
                }.start()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(): WebView? {
        webView?.let { return it }
        val view = try {
            WebView(this)
        } catch (_: Exception) {
            Toast.makeText(this, "Android System WebView is missing or too old", Toast.LENGTH_LONG).show()
            return null
        }
        view.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        view.setBackgroundColor(getColor(R.color.paper))
        view.overScrollMode = View.OVER_SCROLL_NEVER
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            builtInZoomControls = false
            displayZoomControls = false
            // A film may take longer to load than the few seconds for which a tap counts, and only our own pages open here.
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, false)
        }
        view.webViewClient = createWebViewClient()
        view.webChromeClient = createWebChromeClient()
        view.addJavascriptInterface(PlaybackBridge(), "Torrential")
        view.setDownloadListener { url, _, _, _, _ -> saveToDevice(url) }
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
        webContainer.removeAllViews()
        webContainer.addView(view)
        webView = view
        return view
    }

    private fun createWebViewClient(): WebViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val uri = request.url ?: return null
            if (request.method != "GET") {
                if (uri.path == "/api/play") {
                    if (!prefs.getBoolean("asked_download", false)) {
                        prefs.edit().putBoolean("asked_download", true).apply()
                        runOnUiThread { askDownloadPermissions() }
                    }
                }
                return null
            }
            if (uri.host != "127.0.0.1" || uri.port != port) return null
            val path = uri.path ?: return null
            val assetPath = AppStart.assetFor(path) ?: return null
            return try {
                val bytes = assets.open(assetPath).use { it.readBytes() }
                val type = AppStart.contentType(assetPath)
                val headers = mutableMapOf(
                    "Cache-Control" to "no-store",
                    "X-Content-Type-Options" to "nosniff",
                )
                if (type == "text/html") headers["Content-Security-Policy"] = AppStart.APP_POLICY
                WebResourceResponse(type, "utf-8", 200, "OK", headers, ByteArrayInputStream(bytes))
            } catch (_: Exception) {
                WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val destination = request.url?.toString() ?: return true
            if (destination.startsWith("torrential-retry://")) {
                retryEngine()
                return true
            }
            if (destination.startsWith("torrential-engine-failed://")) {
                showEngineFailure(currentFailure ?: "The engine is not running.")
                return true
            }
            if (destination.startsWith("torrential-settings://")) {
                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
                return true
            }
            val origin = EngineOrigin("http", "127.0.0.1", port)
            if (NavigationGuard.isAllowed(destination, origin)) return false
            if (NavigationGuard.isExternalHttp(destination)) {
                if (isTv) {
                    Toast.makeText(this@MainActivity, "Open that link on a phone or computer.", Toast.LENGTH_SHORT).show()
                } else {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(destination)))
                    } catch (_: Exception) {
                    }
                }
            }
            return true
        }

        @Deprecated("Deprecated in Java")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
            shouldOverrideUrlLoading(view, object : WebResourceRequest {
                override fun getUrl(): Uri = Uri.parse(url)
                override fun isForMainFrame(): Boolean = true
                override fun isRedirect(): Boolean = false
                override fun hasGesture(): Boolean = false
                override fun getMethod(): String = "GET"
                override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
            })

        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
            videoPlaying = false
            updateKeepScreenOn()
        }

        override fun onPageFinished(view: WebView, url: String?) {
            CookieManager.getInstance().flush()
            when {
                currentFailure != null -> showEngineFailure(currentFailure!!)
                prefs.getBoolean(EngineService.KEY_READY, false) -> markReady()
                else -> view.evaluateJavascript("document.documentElement.dataset.torrentialApp='starting'", null)
            }
            view.requestFocus()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) {
                // The page and its assets are served from the APK, so a main-frame error means something else broke.
                showEngineFailure(if (isTv) "The Torrential page could not be opened." else "The Torrential page could not be opened.")
            }
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            if (request.isForMainFrame && errorResponse.statusCode >= 400) showEngineFailure("The Torrential page answered HTTP ${errorResponse.statusCode}.")
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            showEngineFailure("The page could not open a secure connection.")
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail?): Boolean {
            destroyWebView()
            ensureWebView()?.let { v ->
                v.visibility = View.VISIBLE
                startEngineAndPage()
            }
            return true
        }
    }

    private fun createWebChromeClient(): WebChromeClient = object : WebChromeClient() {
        /** Android's own poster is a big gray play sign, which would stand behind the player's messages. */
        override fun getDefaultVideoPoster(): android.graphics.Bitmap =
            android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (fullscreenView != null) {
                callback.onCustomViewHidden()
                return
            }
            fullscreenView = view
            frontCallback = callback
            val container = FrameLayout(this@MainActivity).apply {
                setBackgroundColor(Color.BLACK)
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            view.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            container.addView(view)
            root.addView(container)
            fullscreenContainer = container
            wasPortrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            handler.removeCallbacks(freeOrientation)
            updateKeepScreenOn()
            applyWindowMode()
            chooseFullscreenOrientation()
        }

        override fun onHideCustomView() = hideCustomView()
    }

    private fun hideCustomView() {
        val container = fullscreenContainer ?: return
        val callback = frontCallback
        fullscreenContainer = null
        frontCallback = null
        fullscreenView = null
        root.removeView(container)
        callback?.onCustomViewHidden()
        restoreOrientation()
        applyWindowMode()
        updateKeepScreenOn()
        webView?.requestFocus()
    }

    private fun chooseFullscreenOrientation() {
        if (isTv) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            return
        }
        webView?.evaluateJavascript("(function(){var v=document.querySelector('video');return v&&v.videoWidth&&v.videoHeight?(v.videoWidth+'x'+v.videoHeight):'';})()") { raw ->
            val parts = raw?.trim('"').orEmpty().split('x')
            val wide = parts.size == 2 && (parts[0].toIntOrNull() ?: 0) >= (parts[1].toIntOrNull() ?: 0)
            requestedOrientation = if (wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    private var wasPortrait = false
    private val freeOrientation = Runnable { requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }

    /**
     * Turns back to how the phone was before fullscreen, then lets it turn freely. A phone lying flat reports no
     * direction, so without the first step it would stay sideways.
     */
    private fun restoreOrientation() {
        if (isTv) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            return
        }
        if (!wasPortrait) {
            freeOrientation.run()
            return
        }
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        handler.postDelayed(freeOrientation, 1500)
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            when (MediaKeys.command(event.keyCode)) {
                MediaKeys.Command.Toggle -> dispatchDomKey(" ", "Space", 32)
                MediaKeys.Command.Forward -> dispatchDomKey("ArrowRight", "ArrowRight", 39)
                MediaKeys.Command.Rewind -> dispatchDomKey("ArrowLeft", "ArrowLeft", 37)
                null -> return super.dispatchKeyEvent(event)
            }
            return true
        }
        if (event.action == KeyEvent.ACTION_UP && MediaKeys.command(event.keyCode) != null) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            startActivity(Intent(this, dev.torrential.app.policy.SettingsActivity::class.java))
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun dispatchDomKey(key: String, code: String, keyCode: Int) {
        val view = webView ?: return
        val script = "window.dispatchEvent(new KeyboardEvent('keydown',{key:${JSONObject.quote(key)},code:${JSONObject.quote(code)},keyCode:$keyCode,which:$keyCode,bubbles:true,cancelable:true}))"
        view.evaluateJavascript(script, null)
    }

    private fun handleBack() {
        if (fullscreenView != null) {
            hideCustomView()
            return
        }
        val view = webView
        if (view == null) {
            finish()
            return
        }
        view.evaluateJavascript("(function(){var e=new KeyboardEvent('keydown',{key:'Escape',code:'Escape',keyCode:27,which:27,bubbles:true,cancelable:true});return !window.dispatchEvent(e);})()") { result ->
            if (result?.trim() == "true") return@evaluateJavascript
            if (view.canGoBack()) view.goBack() else finish()
        }
    }

    private fun applyWindowMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (fullscreenView != null || isTv) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        ViewCompat.requestApplyInsets(root)
        passCutout(webView)
    }

    private fun checkWebViewSupported(): Boolean {
        if (WebViewConfig.isWebViewSupported(currentWebViewMajor())) return true
        showNativeMessage("Update Android System WebView to use Torrential.")
        return false
    }

    private fun currentWebViewMajor(): Int? {
        return try {
            val packageInfo = WebViewCompat.getCurrentWebViewPackage(this) ?: return null
            WebViewConfig.parseMajor(packageInfo.versionName)
        } catch (_: Exception) {
            null
        }
    }

    private fun showNativeMessage(message: String) {
        webContainer.removeAllViews()
        val view = TextView(this).apply {
            text = message
            textSize = 18f
            setTextColor(getColor(R.color.ink))
            setPadding(48, 48, 48, 48)
        }
        webContainer.addView(view)
    }

    private inner class PlaybackBridge {
        @JavascriptInterface
        fun setPlaying(playing: Boolean) {
            runOnUiThread {
                videoPlaying = playing
                updateKeepScreenOn()
            }
        }
    }

    private fun updateKeepScreenOn() {
        if (AppStart.keepsScreenOn(resumed, videoPlaying)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun passCutout(view: WebView?) {
        if (view == null) return
        if (fullscreenView == null) {
            view.evaluateJavascript(
                "(function(){var s=document.documentElement.style;s.removeProperty('--edge-left');s.removeProperty('--edge-top');s.removeProperty('--edge-right');s.removeProperty('--edge-bottom');})();",
                null,
            )
            return
        }
        val insets = ViewCompat.getRootWindowInsets(root) ?: return
        val cutout = insets.displayCutout ?: return
        val left = cutout.safeInsetLeft
        val top = cutout.safeInsetTop
        val right = cutout.safeInsetRight
        val bottom = cutout.safeInsetBottom
        val script = """
            (function(){
              var s = document.documentElement.style;
              s.setProperty('--edge-left', 'max(12px, ${left}px)');
              s.setProperty('--edge-top', 'max(12px, ${top}px)');
              s.setProperty('--edge-right', 'max(12px, ${right}px)');
              s.setProperty('--edge-bottom', 'max(12px, ${bottom}px)');
            })();
        """.trimIndent()
        view.evaluateJavascript(script, null)
    }

    private fun saveToDevice(url: String) {
        val uri = Uri.parse(url)
        if (uri.host != "127.0.0.1" || uri.port != port) return
        val name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "download"
        Thread {
            val temp = File(cacheDir, "save-$name")
            try {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 60_000
                    if (secret.isNotEmpty()) setRequestProperty("Cookie", "${AppCookie.NAME}=$secret")
                }
                connection.inputStream.use { input -> temp.outputStream().use { input.copyTo(it) } }
                val saved = DownloadStore.saveToMediaStore(applicationContext, temp, name)
                runOnUiThread {
                    if (saved != null) Toast.makeText(this, "Saved to Movies/Torrential", Toast.LENGTH_SHORT).show()
                    else Toast.makeText(this, "Could not save that file", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                runOnUiThread { Toast.makeText(this, "Could not save that file", Toast.LENGTH_SHORT).show() }
            } finally {
                temp.delete()
            }
        }.start()
    }

    private fun askDownloadPermissions() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        try {
            val power = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            if (!power.isIgnoringBatteryOptimizations(packageName)) {
                startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            }
        } catch (_: Exception) {
        }
    }

    private fun destroyWebView() {
        val view = webView ?: return
        webView = null
        videoPlaying = false
        updateKeepScreenOn()
        webContainer.removeView(view)
        view.stopLoading()
        view.loadUrl(NavigationGuard.BLANK_PAGE)
        view.destroy()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        applyWindowMode()
        updateKeepScreenOn()
        if (AppStart.shouldPollOnResume(resumed, isFinishing, isDestroyed)) {
            when (AppStart.resumeAction(prefs.getBoolean(EngineService.KEY_READY, false), currentFailure, prefs.getString(EngineService.KEY_ERROR, null))) {
                AppStart.ResumeAction.Ready -> markReady()
                AppStart.ResumeAction.ShowFailure -> showEngineFailure(currentFailure ?: prefs.getString(EngineService.KEY_ERROR, null) ?: "The engine is not running.")
                AppStart.ResumeAction.Poll -> pollEngineReady()
                AppStart.ResumeAction.Idle -> {}
            }
        }
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        CookieManager.getInstance().flush()
        readyPoll?.let { handler.removeCallbacks(it) }
        updateKeepScreenOn()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyWindowMode()
        passCutout(webView)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyWindowMode()
    }

    override fun onDestroy() {
        handler.removeCallbacks(freeOrientation)
        readyPoll?.let { handler.removeCallbacks(it) }
        CookieManager.getInstance().flush()
        fullscreenContainer?.let { root.removeView(it) }
        fullscreenContainer = null
        fullscreenView = null
        frontCallback = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        destroyWebView()
        super.onDestroy()
    }
}
