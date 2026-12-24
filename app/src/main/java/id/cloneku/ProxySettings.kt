package id.cloneku

import android.content.Context
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import java.util.concurrent.Executors

/**
 * Proxy terapan milik user via AndroidX WebKit ProxyController.
 * Default OFF, tanpa kredensial tertanam. Bila perangkat/WebView tidak
 * mendukung PROXY_OVERRIDE, fungsi mengembalikan false agar UI bisa memberi tahu.
 */
object ProxySettings {

    fun isSupported(): Boolean = WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)

    fun apply(context: Context): Boolean {
        if (!isSupported()) return false
        val store = Store(context)
        val controller = ProxyController.getInstance()
        val executor = Executors.newSingleThreadExecutor()
        return if (store.proxyEnabled() && store.proxyHost().isNotBlank() && store.proxyPort() > 0) {
            val config = ProxyConfig.Builder()
                .addProxyRule("${store.proxyHost()}:${store.proxyPort()}")
                .build()
            controller.setProxyOverride(config, executor) { }
            true
        } else {
            controller.clearProxyOverride(executor) { }
            true
        }
    }

    fun statusText(context: Context): String {
        val store = Store(context)
        return if (store.proxyEnabled() && store.proxyHost().isNotBlank() && store.proxyPort() > 0) {
            "Proxy aktif"
        } else {
            "Proxy mati"
        }
    }
}
