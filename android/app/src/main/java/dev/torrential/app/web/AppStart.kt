package dev.torrential.app.web

/** Pure pieces of the one-mode app start path, kept testable without a device. */
object AppStart {
    const val APP_POLICY = "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self'; img-src 'self' data: blob:; media-src 'self' blob:; connect-src 'self'; font-src 'self'; worker-src 'self' blob:; object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'"

    fun choosePort(saved: Int, isFree: (Int) -> Boolean, freePort: () -> Int): Int {
        if (saved in 1..65535 && isFree(saved)) return saved
        if (isFree(47919)) return 47919
        return freePort()
    }

    /** The APK asset for a request the app answers itself, or null when the engine should answer. */
    fun assetFor(path: String): String? = when {
        isPage(path) -> "web/index.html"
        path.startsWith("/assets/") && !path.contains("..") -> "web$path"
        else -> null
    }

    private fun isPage(path: String): Boolean =
        path == "/index.html" ||
            path == "/" ||
            path == "/bookmarks" ||
            path == "/downloads" ||
            path == "/settings" ||
            path == "/devices" ||
            path == "/torrents" ||
            path.startsWith("/watch/") ||
            path.startsWith("/title/") ||
            path.startsWith("/play/")

    fun contentType(assetPath: String): String = when {
        assetPath.endsWith(".html") -> "text/html"
        assetPath.endsWith(".js") -> "text/javascript"
        assetPath.endsWith(".css") -> "text/css"
        assetPath.endsWith(".wasm") -> "application/wasm"
        assetPath.endsWith(".woff2") -> "font/woff2"
        else -> "application/octet-stream"
    }

    private fun quote(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    /** A short sentence the phone can show without exposing a file path or engine log. */
    fun failureMessage(reason: String): String =
        if (reason.contains("20 seconds", ignoreCase = true)) "Torrential took too long to start."
        else "Torrential could not start its engine."

    fun shouldPollOnResume(resumed: Boolean, finishing: Boolean, destroyed: Boolean): Boolean =
        resumed && !finishing && !destroyed

    enum class ResumeAction { Ready, ShowFailure, Poll, Idle }

    fun resumeAction(ready: Boolean, currentFailure: String?, storedError: String?): ResumeAction = when {
        ready -> ResumeAction.Ready
        currentFailure != null || !storedError.isNullOrBlank() -> ResumeAction.ShowFailure
        else -> ResumeAction.Poll
    }

    fun keepsScreenOn(resumed: Boolean, playing: Boolean): Boolean = resumed && playing

    fun failureScript(reason: String): String {
        val sentence = failureMessage(reason)
        return """
        (function(){
          document.documentElement.dataset.torrentialApp='failed';
          var old=document.getElementById('torrential-failure'); if(old) old.remove();
          var box=document.createElement('div'); box.id='torrential-failure'; box.setAttribute('role','alert');
          box.style.cssText='box-sizing:border-box;margin:0;padding:14px 16px;border:1px solid rgba(240,233,220,.2);border-radius:12px;background:#1d1a16;color:#f0e9dc;display:flex;flex-wrap:wrap;align-items:center;gap:12px;width:100%;overflow-wrap:anywhere;';
          var text=document.createElement('p'); text.textContent=${quote(sentence)};
          text.style.cssText='margin:0;min-width:0;flex:1 1 220px;white-space:normal;overflow-wrap:anywhere;line-height:1.4;';
          var retry=document.createElement('a'); retry.href='torrential-retry://start'; retry.textContent='Try again';
          retry.style.cssText='display:inline-flex;align-items:center;justify-content:center;min-height:44px;padding:0 12px;border-radius:8px;background:#f0e9dc;color:#14120f;font-size:14px;font-weight:500;text-decoration:none;';
          box.appendChild(text); box.appendChild(retry);
          function place(){
            var search=document.querySelector('search');
            if(!search || !search.parentNode) return false;
            search.parentNode.insertBefore(box, search);
            return true;
          }
          if(!place()){
            var waiting=setInterval(function(){
              if(place()) clearInterval(waiting);
            }, 50);
            setTimeout(function(){
              clearInterval(waiting);
              if(!place()){
                var main=document.querySelector('main')||document.body;
                main.insertBefore(box, main.firstChild);
              }
            }, 5000);
          }
          if(box.scrollIntoView) box.scrollIntoView({block:'nearest'});
        })();
    """.trimIndent()
    }
}
