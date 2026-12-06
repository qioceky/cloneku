package id.cloneku

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

class WebViewActivity : Activity() {

    private lateinit var store: Store
    private lateinit var service: ServiceDef
    private lateinit var account: Account
    private lateinit var webView: WebView
    private lateinit var downloadHelper: DownloadHelper
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraPhotoUri: Uri? = null
    private var pendingPermissionRequest: PermissionRequest? = null
    private var minimized = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        ProxySettings.apply(this)

        val serviceId = intent.getStringExtra(EXTRA_SERVICE_ID) ?: ""
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID) ?: ""
        service = store.serviceById(serviceId) ?: run { finish(); return }
        account = store.accounts().firstOrNull { it.id == accountId } ?: run { finish(); return }

        val root = GlassUi.column(this).apply {
            background = GlassUi.gradientBackground()
        }
        GlassUi.applyBarInsets(root, 0, 0, 0, 0)

        // Toolbar kaca: nama akun + Minimize + Tutup
        val toolbar = GlassUi.row(this).apply {
            layoutParams = GlassUi.matchWrap()
            setPadding(GlassUi.dp(this@WebViewActivity, 12), GlassUi.dp(this@WebViewActivity, 10),
                GlassUi.dp(this@WebViewActivity, 12), GlassUi.dp(this@WebViewActivity, 10))
        }
        val title = GlassUi.text(this, account.displayName(service.name), 16f, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        toolbar.addView(title)
        val minimizeBtn = GlassUi.iconButton(this, Fa.COMPRESS, "Minimize", dark = false).apply {
            layoutParams = GlassUi.wrapWrap()
            setOnClickListener { minimize() }
        }
        toolbar.addView(minimizeBtn)
        val closeBtn = GlassUi.iconButton(this, Fa.XMARK, "Tutup", dark = true).apply {
            layoutParams = GlassUi.wrapWrap()
            GlassUi.margins(this, GlassUi.dp(this@WebViewActivity, 8), 0, 0, 0)
            setOnClickListener { closeAndHarvest() }
        }
        toolbar.addView(closeBtn)
        root.addView(toolbar)

        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            layoutParams = GlassUi.matchWrap()
            max = 100
            visibility = android.view.View.GONE
        }
        root.addView(progress)

        // WebView: pakai cache minimize bila akun sama, selain itu buat baru + tukar cookie.
        val cached = SingleSlotCache.webView
        if (cached != null && SingleSlotCache.accountId == account.id &&
            SingleSlotCache.serviceId == service.id
        ) {
            webView = cached
            (webView.parent as? ViewGroup)?.removeView(webView)
            minimized = false
        } else {
            if (cached != null) SingleSlotCache.clear()
            webView = createWebView()
            swapCookiesIn()
            val state = SingleSlotCache.stateBundle
            if (savedInstanceState != null) {
                webView.restoreState(savedInstanceState)
            } else if (state != null && SingleSlotCache.accountId == account.id) {
                webView.restoreState(state)
            } else {
                webView.loadUrl(service.url)
            }
        }
        webView.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        )
        root.addView(webView)

        downloadHelper = DownloadHelper(this, webView)
        attachClients(progress)

        setContentView(root)
    }

    private fun createWebView(): WebView = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = false
        settings.allowContentAccess = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    }

    private fun attachClients(progress: ProgressBar) {
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (url.startsWith("blob:") || url.startsWith("data:")) return false
                val host = request.url.host
                if (hostAllowed(host, service.hosts)) return false
                // Host di luar allowlist -> browser eksternal
                return runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, request.url))
                    true
                }.getOrDefault(false)
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                downloadHelper.injectBlobCapture()
            }

            override fun onReceivedHttpAuthRequest(
                view: WebView,
                handler: HttpAuthHandler,
                host: String,
                realm: String
            ) {
                // Hanya jawab auth untuk host proxy user sendiri.
                if (store.proxyEnabled() && host.equals(store.proxyHost(), ignoreCase = true) &&
                    store.proxyUsername().isNotBlank()
                ) {
                    handler.proceed(store.proxyUsername(), store.proxyPassword())
                } else {
                    handler.cancel()
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility =
                    if (newProgress in 1..99) android.view.View.VISIBLE else android.view.View.GONE
            }

            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean {
                this@WebViewActivity.filePathCallback?.onReceiveValue(null)
                this@WebViewActivity.filePathCallback = filePathCallback
                openFileChooser(fileChooserParams)
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val originHost = request.origin?.host
                if (!hostAllowed(originHost, service.hosts)) {
                    request.deny()
                    return
                }
                val needed = mutableListOf<String>()
                request.resources.forEach { res ->
                    when (res) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                            if (ContextCompat.checkSelfPermission(this@WebViewActivity, Manifest.permission.CAMERA)
                                != PackageManager.PERMISSION_GRANTED
                            ) needed.add(Manifest.permission.CAMERA)
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                            if (ContextCompat.checkSelfPermission(this@WebViewActivity, Manifest.permission.RECORD_AUDIO)
                                != PackageManager.PERMISSION_GRANTED
                            ) needed.add(Manifest.permission.RECORD_AUDIO)
                    }
                }
                if (needed.isEmpty()) {
                    request.grant(request.resources)
                } else {
                    pendingPermissionRequest = request
                    requestPermissions(needed.toTypedArray(), REQ_WEB_PERMISSION)
                }
            }
        }

        webView.addJavascriptInterface(downloadHelper.bridge, DownloadHelper.BRIDGE_NAME)
        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            downloadHelper.handleDownload(url, userAgent, contentDisposition, mimeType)
        }
    }

    // ---------- Tukar cookie ----------
    private fun swapCookiesIn() {
        val cm = CookieManager.getInstance()
        cm.removeAllCookies(null)
        cm.flush()
        val stored = store.cookiesOf(account)
        stored.forEach { (host, header) ->
            val url = "https://$host"
            CookieIO.headerToPairs(header).forEach { (name, value) ->
                cm.setCookie(url, "$name=$value; Domain=$host; Path=/")
            }
        }
        cm.flush()
    }

    private fun harvestCookies() {
        val cm = CookieManager.getInstance()
        val result = mutableMapOf<String, String>()
        service.hosts.forEach { host ->
            val header = cm.getCookie("https://$host")
            if (!header.isNullOrBlank()) result[host] = header
        }
        // Host halaman saat ini juga dipanen bila di dalam allowlist.
        webView.url?.let { current ->
            val host = hostOf(current)
            if (host != null && hostAllowed(host, service.hosts) && !result.containsKey(host)) {
                cm.getCookie(current)?.let { if (it.isNotBlank()) result[host] = it }
            }
        }
        if (result.isNotEmpty()) store.saveCookies(account, result)
        cm.flush()
    }

    // ---------- Minimize / tutup ----------
    private fun minimize() {
        harvestCookies()
        (webView.parent as? ViewGroup)?.removeView(webView)
        SingleSlotCache.webView = webView
        SingleSlotCache.accountId = account.id
        SingleSlotCache.serviceId = service.id
        val bundle = Bundle()
        webView.saveState(bundle)
        SingleSlotCache.stateBundle = bundle
        minimized = true
        Toast.makeText(this, "Diminimalkan — buka akun yang sama untuk lanjut tanpa reload", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun closeAndHarvest() {
        harvestCookies()
        if (SingleSlotCache.accountId == account.id) SingleSlotCache.clear()
        finish()
    }

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack()
        else minimize()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::webView.isInitialized) webView.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        if (::webView.isInitialized && !minimized) harvestCookies()
    }

    override fun onDestroy() {
        if (::webView.isInitialized && !minimized) {
            harvestCookies()
            webView.removeJavascriptInterface(DownloadHelper.BRIDGE_NAME)
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        super.onDestroy()
    }

    // ---------- File chooser + kamera ----------
    private fun openFileChooser(params: WebChromeClient.FileChooserParams) {
        val intents = mutableListOf<Intent>()

        // Foto kamera
        runCatching {
            val photoFile = File.createTempFile(
                "cloneku-", ".jpg",
                File(cacheDir, "camera").apply { mkdirs() }
            )
            cameraPhotoUri = FileProvider.getUriForFile(
                this, "id.cloneku.fileprovider", photoFile
            )
            val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, cameraPhotoUri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            intents.add(cameraIntent)
        }

        val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = params.acceptTypes.firstOrNull { it.isNotBlank() } ?: "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            if (params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
        }

        val chooser = Intent.createChooser(contentIntent, "Pilih file")
        chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, intents.toTypedArray())
        runCatching { startActivityForResult(chooser, REQ_FILE_CHOOSER) }
            .onFailure {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = null
            }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_FILE_CHOOSER) return
        val callback = filePathCallback ?: return
        filePathCallback = null
        if (resultCode != RESULT_OK) {
            callback.onReceiveValue(null)
            return
        }
        val results = mutableListOf<Uri>()
        val clip = data?.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) results.add(clip.getItemAt(i).uri)
        } else if (data?.data != null) {
            results.add(data.data!!)
        } else if (cameraPhotoUri != null) {
            results.add(cameraPhotoUri!!)
        }
        callback.onReceiveValue(if (results.isEmpty()) null else results.toTypedArray())
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_WEB_PERMISSION) return
        val request = pendingPermissionRequest ?: return
        pendingPermissionRequest = null
        if (grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            request.grant(request.resources)
        } else {
            request.deny()
        }
    }

    companion object {
        const val EXTRA_SERVICE_ID = "service_id"
        const val EXTRA_ACCOUNT_ID = "account_id"
        private const val REQ_FILE_CHOOSER = 2001
        private const val REQ_WEB_PERMISSION = 2002
    }
}
