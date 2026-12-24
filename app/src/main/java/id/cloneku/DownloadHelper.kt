package id.cloneku

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebView
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.UUID

/**
 * Download video 3 lapis:
 * 1. Blob yang ditangkap sejak URL.createObjectURL dipanggil di halaman,
 *    dikirim lewat bridge JS (diguard id unduhan aktif).
 * 2. HttpURLConnection dipaksa lewat proxy user (bila proxy ON) + cookie + UA.
 * 3. DownloadManager langsung sebagai fallback terakhir.
 * Hasil disimpan ke Downloads/CloneKu/.
 */
class DownloadHelper(private val context: Context, private val webView: WebView) {

    @Volatile
    var activeDownloadId: String? = null
        private set

    private val store = Store(context)

    inner class BlobBridge {
        @JavascriptInterface
        fun onBlobData(downloadId: String, base64: String, mimeType: String, fileName: String) {
            if (downloadId != activeDownloadId) return
            activeDownloadId = null
            Thread {
                runCatching {
                    val bytes = Base64.decode(base64, Base64.DEFAULT)
                    val name = sanitizeFileName(fileName.ifBlank { "video-${System.currentTimeMillis()}.mp4" })
                    saveBytes(name, mimeType.ifBlank { "video/mp4" }, bytes)
                    toast("Unduhan selesai: $name")
                }.onFailure { toast("Unduhan gagal: ${it.message}") }
            }.start()
        }

        @JavascriptInterface
        fun onBlobError(downloadId: String, message: String) {
            if (downloadId != activeDownloadId) return
            activeDownloadId = null
            toast("Unduhan blob gagal: $message")
        }
    }

    val bridge = BlobBridge()

    /** JS penangkap blob: membungkus URL.createObjectURL sejak halaman dimuat. */
    fun injectBlobCapture() {
        webView.evaluateJavascript(BLOB_CAPTURE_JS, null)
    }

    fun handleDownload(url: String, userAgent: String, contentDisposition: String, mimeType: String) {
        val fileName = sanitizeFileName(
            URLUtil.guessFileName(url, contentDisposition, mimeType)
        )
        when {
            url.startsWith("blob:") -> {
                val id = UUID.randomUUID().toString()
                activeDownloadId = id
                val js = """
                    (function(){
                      try {
                        var b = window.__clonekuBlobs && window.__clonekuBlobs["$url"];
                        if (!b) { window.clonekuBlobBridge.onBlobError("$id", "blob tidak ditemukan"); return; }
                        var reader = new FileReader();
                        reader.onloadend = function(){
                          var s = reader.result || "";
                          var comma = s.indexOf(",");
                          var b64 = comma >= 0 ? s.substring(comma + 1) : s;
                          window.clonekuBlobBridge.onBlobData("$id", b64, b.type || "$mimeType", "$fileName");
                        };
                        reader.onerror = function(){ window.clonekuBlobBridge.onBlobError("$id", "gagal membaca blob"); };
                        reader.readAsDataURL(b);
                      } catch(e) { window.clonekuBlobBridge.onBlobError("$id", String(e)); }
                    })();
                """.trimIndent()
                webView.evaluateJavascript(js, null)
                toast("Mengunduh video...")
            }
            url.startsWith("http://") || url.startsWith("https://") -> {
                Thread {
                    val ok = runCatching { downloadViaHttp(url, userAgent, fileName, mimeType) }
                        .getOrDefault(false)
                    if (ok) toast("Unduhan selesai: $fileName")
                    else downloadViaManager(url, userAgent, fileName, mimeType)
                }.start()
            }
            else -> toast("Tautan unduhan tidak didukung")
        }
    }

    private fun downloadViaHttp(url: String, userAgent: String, fileName: String, mimeType: String): Boolean {
        val connection: HttpURLConnection = if (store.proxyEnabled() &&
            store.proxyHost().isNotBlank() && store.proxyPort() > 0
        ) {
            val proxy = Proxy(
                Proxy.Type.HTTP,
                InetSocketAddress(store.proxyHost(), store.proxyPort())
            )
            (URL(url).openConnection(proxy) as HttpURLConnection).apply {
                if (store.proxyUsername().isNotBlank()) {
                    val auth = store.proxyUsername() + ":" + store.proxyPassword()
                    val encoded = Base64.encodeToString(auth.toByteArray(), Base64.NO_WRAP)
                    setRequestProperty("Proxy-Authorization", "Basic $encoded")
                }
            }
        } else {
            URL(url).openConnection() as HttpURLConnection
        }
        connection.apply {
            connectTimeout = 30000
            readTimeout = 120000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", userAgent)
            CookieManager.getInstance().getCookie(url)?.let { setRequestProperty("Cookie", it) }
        }
        val code = connection.responseCode
        if (code !in 200..299) {
            connection.disconnect()
            return false
        }
        val type = connection.contentType?.substringBefore(";")?.trim()
            ?.ifBlank { null } ?: mimeType.ifBlank { "application/octet-stream" }
        connection.inputStream.use { input ->
            saveStream(fileName, type) { out -> input.copyTo(out) }
        }
        connection.disconnect()
        return true
    }

    private fun downloadViaManager(url: String, userAgent: String, fileName: String, mimeType: String) {
        runCatching {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType.ifBlank { null })
                addRequestHeader("User-Agent", userAgent)
                CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS, "CloneKu/$fileName"
                )
            }
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            toast("Mengunduh lewat DownloadManager: $fileName")
        }.onFailure { toast("Unduhan gagal: ${it.message}") }
    }

    private fun saveBytes(fileName: String, mimeType: String, bytes: ByteArray) {
        saveStream(fileName, mimeType) { it.write(bytes) }
    }

    private fun saveStream(fileName: String, mimeType: String, write: (OutputStream) -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/CloneKu")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Tidak bisa membuat file unduhan")
            resolver.openOutputStream(uri)?.use { write(it) }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "CloneKu"
            )
            if (!dir.exists()) dir.mkdirs()
            FileOutputStream(File(dir, fileName)).use { write(it) }
        }
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "unduhan.bin" }

    private fun toast(message: String) {
        // Aman dari thread latar; tampil di Activity foreground atau
        // jatuh ke pemberitahuan sistem bila aplikasi di latar.
        PremiumToast.show(context, message)
    }

    companion object {
        const val BRIDGE_NAME = "clonekuBlobBridge"

        val BLOB_CAPTURE_JS: String = """
            (function(){
              if (window.__clonekuCaptureInstalled) return;
              window.__clonekuCaptureInstalled = true;
              window.__clonekuBlobs = {};
              var origCreate = URL.createObjectURL.bind(URL);
              URL.createObjectURL = function(obj){
                var u = origCreate(obj);
                try { window.__clonekuBlobs[u] = obj; } catch(e) {}
                return u;
              };
              var origRevoke = URL.revokeObjectURL.bind(URL);
              URL.revokeObjectURL = function(u){ /* ditahan agar blob tetap bisa diunduh */ };
            })();
        """.trimIndent()
    }
}
