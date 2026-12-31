# The page calls the methods of the bridge by name, to keep the screen on while a film plays.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
