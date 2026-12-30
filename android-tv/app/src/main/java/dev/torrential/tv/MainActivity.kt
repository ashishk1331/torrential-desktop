package dev.torrential.tv

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.app.UiModeManager
import android.content.Context
import android.net.http.SslError
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat

class MainActivity : ComponentActivity() {
    private lateinit var root: FrameLayout
    private lateinit var webContainer: FrameLayout
    private lateinit var setupView: View
    private lateinit var errorView: View
    private lateinit var errorTitle: TextView
    private lateinit var errorMessage: TextView
    private lateinit var errorRetry: Button
    private lateinit var errorChangeServer: Button
    private lateinit var setupScreen: SetupScreen

    private var isTv: Boolean = false
    private var webView: WebView? = null
    private var currentOrigin: EngineOrigin? = null
    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var fullscreenContainer: FrameLayout? = null

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.setBackgroundDrawableResource(R.color.paper)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersiveMode()

        root = findViewById(R.id.root)
        webContainer = findViewById(R.id.webview_container)
        setupView = findViewById(R.id.setup_screen)
        errorView = findViewById(R.id.error_screen)
        errorTitle = findViewById(R.id.error_title)
        errorMessage = findViewById(R.id.error_message)
        errorRetry = findViewById(R.id.error_retry)
        errorChangeServer = findViewById(R.id.error_change_server)

        isTv = ScreenKind.of(
            (getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).currentModeType,
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK),
            resources.configuration.smallestScreenWidthDp,
        ) == DeviceClass.Tv
        requestedOrientation = if (isTv) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }

        setupScreen = SetupScreen(setupView) { origin -> connect(origin) }
        errorRetry.setOnClickListener { retryFromError() }
        errorChangeServer.setOnClickListener { changeServer() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack()
            }
        })

        currentOrigin = prefs.getString(KEY_ORIGIN, null)?.let { EngineOrigin.normalize(it).getOrNull() }
        if (currentOrigin == null) {
            showSetup(null)
        } else if (checkWebViewSupported()) {
            loadOrigin(currentOrigin!!)
        }
    }

    private fun connect(origin: EngineOrigin) {
        if (!checkWebViewSupported()) return
        currentOrigin = origin
        prefs.edit().putString(KEY_ORIGIN, origin.origin).apply()
        setupScreen.hide()
        loadOrigin(origin)
    }

    private fun loadOrigin(origin: EngineOrigin) {
        hideError()
        setupScreen.hide()
        webContainer.visibility = View.VISIBLE
        val view = ensureWebView() ?: return
        view.visibility = View.VISIBLE
        view.requestFocus()
        view.loadUrl(origin.url(isTv))
    }

    private fun retryFromError() {
        if (!checkWebViewSupported()) return
        val origin = currentOrigin
        if (origin == null) {
            showSetup(null)
        } else {
            destroyWebView()
            loadOrigin(origin)
        }
    }

    private fun handleBack() {
        if (fullscreenView != null) {
            hideCustomView()
            return
        }
        if (errorView.visibility == View.VISIBLE || setupView.visibility == View.VISIBLE) {
            finish()
            return
        }
        val view = webView
        if (view == null) {
            finish()
            return
        }
        view.evaluateJavascript(ESCAPE_SCRIPT) { result ->
            val consumed = result?.trim() == "true"
            if (!consumed) {
                if (view.canGoBack()) {
                    view.goBack()
                } else {
                    finish()
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(): WebView? {
        webView?.let { return it }
        val view = try {
            WebView(this)
        } catch (error: Exception) {
            showError(
                getString(R.string.error_webview_title),
                getString(R.string.error_webview_body, MIN_WEBVIEW_MAJOR),
            )
            return null
        }

        view.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        view.setBackgroundColor(getColor(R.color.paper))
        view.setBackgroundResource(R.color.paper)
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
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, false)
        }

        view.webViewClient = createWebViewClient()
        view.webChromeClient = createWebChromeClient()
        if (BuildConfig.DEBUG) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        webContainer.removeAllViews()
        webContainer.addView(view)
        webView = view
        return view
    }

    private fun createWebViewClient(): WebViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val destination = request.url?.toString() ?: return true
            val origin = currentOrigin ?: return true
            if (NavigationGuard.isAllowed(destination, origin)) return false
            if (NavigationGuard.isExternalHttp(destination)) {
                Toast.makeText(this@MainActivity, R.string.error_external_link, Toast.LENGTH_SHORT).show()
            }
            return true
        }

        @Deprecated("Deprecated in Java")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
            val origin = currentOrigin ?: return true
            if (NavigationGuard.isAllowed(url, origin)) return false
            if (NavigationGuard.isExternalHttp(url)) {
                Toast.makeText(this@MainActivity, R.string.error_external_link, Toast.LENGTH_SHORT).show()
            }
            return true
        }

        override fun onPageFinished(view: WebView, url: String?) {
            CookieManager.getInstance().flush()
            if (errorView.visibility != View.VISIBLE) {
                view.requestFocus()
            }
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame) return
            showConnectionError()
        }

        override fun onReceivedHttpError(
            view: WebView,
            request: WebResourceRequest,
            errorResponse: WebResourceResponse,
        ) {
            if (!request.isForMainFrame) return
            if (errorResponse.statusCode < 400) return
            showConnectionError()
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            showConnectionError()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail?): Boolean {
            destroyWebView()
            showConnectionError()
            return true
        }
    }

    private fun createWebChromeClient(): WebChromeClient = object : WebChromeClient() {
        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (fullscreenView != null) {
                callback.onCustomViewHidden()
                return
            }
            fullscreenView = view
            fullscreenCallback = callback
            val container = FrameLayout(this@MainActivity).apply {
                setBackgroundColor(Color.BLACK)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            view.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            container.addView(view)
            root.addView(container)
            fullscreenContainer = container
            applyImmersiveMode()
        }

        override fun onHideCustomView() {
            hideCustomView()
        }
    }

    private fun hideCustomView() {
        val container = fullscreenContainer ?: return
        val callback = fullscreenCallback
        fullscreenContainer = null
        fullscreenCallback = null
        fullscreenView = null
        root.removeView(container)
        callback?.onCustomViewHidden()
        applyImmersiveMode()
        webView?.requestFocus()
    }

    private fun showSetup(prefill: String?) {
        hideError()
        webContainer.visibility = View.GONE
        setupScreen.show(prefill)
    }

    private fun showConnectionError() {
        if (isFinishing || isDestroyed) return
        val origin = currentOrigin
        showError(
            getString(R.string.error_title),
            getString(R.string.error_connection, origin?.origin ?: ""),
        )
    }

    private fun showError(title: String, message: String) {
        setupScreen.hide()
        webContainer.visibility = View.GONE
        errorView.visibility = View.VISIBLE
        errorTitle.text = title
        errorMessage.text = message
        errorRetry.requestFocus()
    }

    private fun hideError() {
        errorView.visibility = View.GONE
    }

    private fun checkWebViewSupported(): Boolean {
        val major = currentWebViewMajor()
        if (major != null && major >= MIN_WEBVIEW_MAJOR) return true
        webContainer.visibility = View.GONE
        showError(
            getString(R.string.error_webview_title),
            getString(R.string.error_webview_body, MIN_WEBVIEW_MAJOR),
        )
        return false
    }

    private fun currentWebViewMajor(): Int? {
        return try {
            val packageInfo = WebViewCompat.getCurrentWebViewPackage(this) ?: return null
            val versionName = packageInfo.versionName ?: return null
            versionName.substringBefore('.').toIntOrNull()
        } catch (error: Exception) {
            null
        }
    }

    private fun changeServer() {
        destroyWebView()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
        prefs.edit().remove(KEY_ORIGIN).apply()
        currentOrigin = null
        showSetup(null)
    }

    private fun destroyWebView() {
        val view = webView ?: return
        webView = null
        webContainer.removeView(view)
        view.stopLoading()
        view.loadUrl(NavigationGuard.BLANK_PAGE)
        view.destroy()
    }

    private fun dispatchDomKey(key: String, code: String, keyCode: Int) {
        val view = webView ?: return
        val keyJson = jsString(key)
        val codeJson = jsString(code)
        val script = """
            (function () {
              var init = { key: $keyJson, code: $codeJson, keyCode: $keyCode, which: $keyCode, bubbles: true, cancelable: true };
              window.dispatchEvent(new KeyboardEvent('keydown', init));
              window.dispatchEvent(new KeyboardEvent('keyup', init));
            })();
        """.trimIndent()
        view.evaluateJavascript(script, null)
    }

    private fun jsString(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (errorView.visibility == View.VISIBLE || setupView.visibility == View.VISIBLE) {
            return super.onKeyDown(keyCode, event)
        }
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            -> {
                dispatchDomKey(" ", "Space", 32)
                return true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                dispatchDomKey("ArrowRight", "ArrowRight", 39)
                return true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                dispatchDomKey("ArrowLeft", "ArrowLeft", 37)
                return true
            }
            KeyEvent.KEYCODE_MENU -> {
                changeServer()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (errorView.visibility == View.VISIBLE || setupView.visibility == View.VISIBLE) {
            return super.onKeyUp(keyCode, event)
        }
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_MENU,
            -> return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    override fun onDestroy() {
        CookieManager.getInstance().flush()
        fullscreenContainer?.let { root.removeView(it) }
        fullscreenContainer = null
        fullscreenView = null
        fullscreenCallback = null
        destroyWebView()
        super.onDestroy()
    }

    private fun applyImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    companion object {
        private const val PREFS_NAME = "torrential_tv"
        private const val KEY_ORIGIN = "engine_origin"
        private const val MIN_WEBVIEW_MAJOR = 100

        private const val ESCAPE_SCRIPT =
            "(function(){var e=new KeyboardEvent('keydown',{key:'Escape',code:'Escape',keyCode:27,which:27,bubbles:true,cancelable:true});return !window.dispatchEvent(e);})()"
    }
}
