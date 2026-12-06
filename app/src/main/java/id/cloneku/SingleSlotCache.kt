package id.cloneku

import android.os.Bundle
import android.webkit.WebView

/**
 * Cache satu WebView untuk fitur minimize tanpa reload:
 * WebView akun yang diminimalkan disimpan di sini dan dipasang ulang
 * saat akun yang sama dibuka lagi.
 */
object SingleSlotCache {
    var webView: WebView? = null
    var accountId: String? = null
    var serviceId: String? = null
    var stateBundle: Bundle? = null

    fun clear() {
        webView?.let { wv ->
            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        }
        webView = null
        accountId = null
        serviceId = null
        stateBundle = null
    }
}
