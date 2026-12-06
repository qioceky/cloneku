# CloneKu: aturan R8.
# JS bridge unduhan (DownloadHelper) dipanggil dari JavaScript WebView —
# method beranotasi @JavascriptInterface tidak boleh diacak/dihapus.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
