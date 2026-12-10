# Keep the methods the website calls through window.JodoCashApp.
-keepattributes JavascriptInterface
-keepclassmembers class com.jodocash.app.MainActivity$AppBridge {
    @android.webkit.JavascriptInterface <methods>;
}
