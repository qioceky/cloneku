package id.cloneku

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Path
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.util.Locale
import kotlin.math.max

/**
 * Chrome WebView premium (v1.3.0): toolbar permukaan GlassUi (tile layanan,
 * nama akun, layanan + host aktif), tombol Minimize berlabel, menu aksi
 * lembar bawah, progress tipis indigo, dan state error ramah.
 *
 * Perilaku keamanan TIDAK berubah dari v1.2.0: minimize tanpa reload,
 * download 3 lapis, upload/kamera, izin kamera/mik hanya host allowlist,
 * host luar ke browser eksternal, dan SSL tidak pernah di-override
 * (onReceivedSslError selalu cancel — perilaku bawaan Android, kini eksplisit
 * agar bisa menampilkan pesan ramah tanpa jalan pintas "lanjutkan").
 *
 * Semua warna dibaca dari token GlassUi saat view dibuat, jadi tema gelap
 * runtime (lane 6) ikut tanpa warna terang yang dipatok di sini.
 */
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
    private var closed = false

    // State chrome (UI saja; tidak menyentuh cookie/izin/download).
    private var rootView: View? = null
    private var chromeToolbar: ChromeToolbar? = null
    private var chromeProgress: ChromeProgress? = null
    private var chromeState: ChromeStateOverlay? = null
    private var chromeLoading: ChromeLoading? = null
    private var firstLoadPending = false
    private var loading = false
    private var userStoppedLoading = false
    private var currentUrl: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Tema runtime (lane 6): isi token GlassUi + ikon bar sebelum UI dibangun,
        // juga bila Activity ini dipulihkan langsung tanpa lewat MainActivity.
        ThemeManager.apply(this)
        store = Store(this)
        ProxySettings.apply(this)

        val serviceId = intent.getStringExtra(EXTRA_SERVICE_ID) ?: ""
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID) ?: ""
        service = store.serviceById(serviceId) ?: run { finish(); return }
        account = store.accounts().firstOrNull { it.id == accountId } ?: run { finish(); return }

        val root = GlassUi.column(this).apply {
            background = GlassUi.appBackground()
        }
        rootView = root
        applyBarAndCutoutInsets(root)

        val (serviceGlyph, serviceBrands) = Fa.serviceIcon(service.id)
        val palette = VisualDecor.servicePalette(service.id)
        val toolbar = ChromeUi.toolbar(
            this, serviceGlyph, serviceBrands,
            accountName = account.displayName(service.name),
            serviceName = service.name,
            onMinimize = { minimize() },
            onMenu = { showActionSheet() },
            tileGradient = intArrayOf(palette.solid, palette.accent)
        )
        chromeToolbar = toolbar
        root.addView(toolbar.view)

        // WebView: pakai cache minimize bila akun sama, selain itu buat baru + tukar cookie.
        val cached = SingleSlotCache.webView
        if (cached != null && SingleSlotCache.accountId == account.id &&
            SingleSlotCache.serviceId == service.id
        ) {
            webView = cached
            (webView.parent as? ViewGroup)?.removeView(webView)
            minimized = false
            firstLoadPending = false
        } else {
            if (cached != null) SingleSlotCache.clear()
            firstLoadPending = true
            webView = createWebView()
            val state = SingleSlotCache.stateBundle
            val restoreFrom = savedInstanceState
                ?: state?.takeIf { SingleSlotCache.accountId == account.id }
            // Cookie dipasang sesudah removeAllCookies selesai (async), baru
            // halaman dimuat — urutan lama bisa menghapus sesi yang baru dipasang.
            swapCookiesIn {
                if (closed || isFinishing) return@swapCookiesIn
                if (restoreFrom != null) webView.restoreState(restoreFrom)
                else webView.loadUrl(service.url)
            }
        }
        // Latar awal mengikuti tema agar tidak ada kilat putih di tema gelap.
        webView.setBackgroundColor(GlassUi.BG)
        currentUrl = webView.url
        updateSubtitle(currentUrl)

        // Area konten: WebView + progress melayang di tepi atas + overlay error.
        val content = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        webView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        content.addView(webView)
        val progress = ChromeUi.progress(this)
        chromeProgress = progress
        content.addView(progress.view)
        if (firstLoadPending) {
            val loadingOverlay = ChromeUi.loadingOverlay(
                this, serviceGlyph, serviceBrands,
                serviceName = service.name,
                accountName = account.displayName(service.name),
                tileGradient = intArrayOf(palette.solid, palette.accent)
            )
            chromeLoading = loadingOverlay
            content.addView(loadingOverlay.view)
            loadingOverlay.show()
        }
        val stateOverlay = ChromeUi.stateOverlay(
            this,
            onRetry = {
                hideError()
                if (webView.url.isNullOrBlank()) webView.loadUrl(service.url)
                else webView.reload()
            },
            onMinimize = { minimize() }
        )
        chromeState = stateOverlay
        content.addView(stateOverlay.view)
        root.addView(content)

        downloadHelper = DownloadHelper(this, webView)
        attachClients()

        setContentView(root)
        PremiumToast.register(this, 24)
    }

    // ---------- Chrome: toolbar ----------

    private fun updateSubtitle(url: String?) {
        val host = url?.let { hostOf(it) }
        chromeToolbar?.updateHost(host)
        chromeToolbar?.setSecure(
            when {
                url.isNullOrBlank() || url == "about:blank" -> null
                url.startsWith("https://") -> true
                url.startsWith("http://") -> false
                else -> null
            }
        )
    }

    /**
     * Inset status bar + navigation bar + display cutout. Root diberi padding
     * sebesar inset terbesar per sisi, jadi toolbar tidak tertutup status bar
     * dan konten WebView berhenti di atas gesture/navigation bar.
     */
    private fun applyBarAndCutoutInsets(view: View) {
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(
                max(bars.left, cutout.left),
                max(bars.top, cutout.top),
                max(bars.right, cutout.right),
                max(bars.bottom, cutout.bottom)
            )
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }

    // ---------- Chrome: progress tipis ----------

    private fun onLoadProgress(progress: Int) {
        loading = progress in 1..99
        chromeToolbar?.setLoading(loading)
        chromeProgress?.setProgress(progress)
    }

    // ---------- Chrome: state error / offline ----------

    private fun hideError() {
        chromeState?.hide()
        chromeToolbar?.setError(false)
    }

    private fun showMainFrameError(errorCode: Int) {
        firstLoadPending = false
        chromeLoading?.hide()
        chromeToolbar?.setError(true)
        val host = currentUrl?.let { hostOf(it) }
        when (errorCode) {
            WebViewClient.ERROR_HOST_LOOKUP,
            WebViewClient.ERROR_CONNECT,
            WebViewClient.ERROR_TIMEOUT,
            WebViewClient.ERROR_IO -> chromeState?.show(
                ChromeStateKind.OFFLINE,
                "Tidak bisa memuat halaman",
                "Koneksi ke ${service.name} gagal. Periksa internetmu, lalu coba lagi — " +
                    "sesi akun ini tetap tersimpan.",
                host
            )
            WebViewClient.ERROR_FAILED_SSL_HANDSHAKE -> chromeState?.show(
                ChromeStateKind.SSL,
                "Koneksi aman gagal diverifikasi",
                "Sertifikat keamanan situs tidak bisa dipastikan, jadi halaman tidak dibuka. " +
                    "Coba lagi nanti atau periksa jaringan yang kamu pakai.",
                host
            )
            else -> chromeState?.show(
                ChromeStateKind.ERROR,
                "Halaman gagal dimuat",
                "Terjadi gangguan saat membuka ${service.name}. Coba muat ulang; " +
                    "sesi akun ini tetap tersimpan.",
                host
            )
        }
    }

    // ---------- Chrome: menu aksi (lembar bawah) ----------

    private fun showActionSheet() {
        val url = currentUrl?.takeIf { it.isNotBlank() && it != "about:blank" }
        val isHttp = url != null && (url.startsWith("https://") || url.startsWith("http://"))
        val host = url?.let { hostOf(it) }
        val bottomInset = rootView?.let {
            ViewCompat.getRootWindowInsets(it)
                ?.getInsets(WindowInsetsCompat.Type.systemBars())?.bottom
        } ?: 0

        val actions = mutableListOf<PremiumDialog.SheetAction>()
        if (loading) {
            actions += PremiumDialog.SheetAction(
                label = "Berhenti memuat",
                description = "Hentikan pemuatan halaman ini",
                iconView = { ctx ->
                    ChromeStrokeIcon(ctx, ChromeStrokeIcon.Kind.STOP, GlassUi.TILE_INK)
                },
                onClick = {
                    userStoppedLoading = true
                    webView.stopLoading()
                    onLoadProgress(100)
                }
            )
        } else {
            actions += PremiumDialog.SheetAction(
                label = "Muat ulang",
                description = "Muat ulang halaman ini",
                iconView = { ctx ->
                    ChromeStrokeIcon(ctx, ChromeStrokeIcon.Kind.REFRESH, GlassUi.TILE_INK)
                },
                onClick = {
                    hideError()
                    if (webView.url.isNullOrBlank()) webView.loadUrl(service.url)
                    else webView.reload()
                }
            )
        }
        if (isHttp && url != null) {
            actions += PremiumDialog.SheetAction(
                label = "Salin tautan",
                description = host ?: "Tautan halaman ini",
                iconView = { ctx ->
                    ChromeStrokeIcon(ctx, ChromeStrokeIcon.Kind.COPY, GlassUi.TILE_INK)
                },
                onClick = { copyLink(url) }
            )
            actions += PremiumDialog.SheetAction(
                label = "Buka di browser",
                description = "Di luar CloneKu, tanpa sesi akun ini",
                glyph = Fa.OPEN_EXTERNAL,
                onClick = { openExternal(url) }
            )
            downloadableExtension(url)?.let { ext ->
                actions += PremiumDialog.SheetAction(
                    label = "Unduh berkas ini",
                    description = "Berkas .$ext dari halaman ini",
                    iconView = { ctx ->
                        ChromeStrokeIcon(ctx, ChromeStrokeIcon.Kind.DOWNLOAD, GlassUi.TILE_INK)
                    },
                    onClick = {
                        val mime = MimeTypeMap.getSingleton()
                            .getMimeTypeFromExtension(ext) ?: ""
                        downloadHelper.handleDownload(
                            url, webView.settings.userAgentString ?: "", "", mime
                        )
                    }
                )
            }
        }
        actions += PremiumDialog.SheetAction(
            label = "Tutup akun",
            description = "Sesi disimpan; halaman ditutup",
            glyph = Fa.XMARK,
            destructive = true,
            dividerBefore = true,
            onClick = { closeAndHarvest() }
        )
        PremiumDialog.bottomSheet(
            this,
            title = account.displayName(service.name),
            subtitle = if (host.isNullOrBlank()) service.name else "${service.name} • $host",
            actions = actions,
            bottomInsetPx = bottomInset
        )
    }

    private fun copyLink(url: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null) {
            PremiumToast.show(this, "Tidak bisa menyalin tautan", ToastKind.ERROR)
            return
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("tautan", url))
        // Android 13+ menampilkan pemberitahuan salin sendiri.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            PremiumToast.show(this, "Tautan disalin", ToastKind.SUKSES)
        }
    }

    private fun openExternal(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure {
                PremiumToast.show(this, "Tidak ada browser untuk membuka tautan", ToastKind.PERINGATAN)
            }
    }

    /** Ekstensi berkas yang masuk akal diunduh dari URL saat ini, atau null. */
    private fun downloadableExtension(url: String): String? {
        val path = runCatching { Uri.parse(url).path }.getOrNull() ?: return null
        val ext = path.substringAfterLast('.', "").lowercase(Locale.US)
        return ext.takeIf { it in DOWNLOADABLE_EXTENSIONS }
    }

    // ---------- WebView ----------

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

    private fun attachClients() {
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (url.startsWith("blob:") || url.startsWith("data:")) return false
                if (!request.isForMainFrame) return false
                val host = request.url.host
                if (hostAllowed(host, service.hosts)) return false
                // Host di luar allowlist -> browser eksternal
                return runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, request.url))
                    true
                }.getOrDefault(false)
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                userStoppedLoading = false
                currentUrl = url
                updateSubtitle(url)
                hideError()
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                currentUrl = url
                updateSubtitle(url)
                if (firstLoadPending) {
                    firstLoadPending = false
                    chromeLoading?.hide()
                }
                downloadHelper.injectBlobCapture()
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                currentUrl = url
                updateSubtitle(url)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                super.onReceivedError(view, request, error)
                // Hanya error frame utama yang jadi state layar; subresource
                // (gambar/skrip gagal) tidak boleh menutupi halaman.
                if (!request.isForMainFrame) return
                if (userStoppedLoading) {
                    userStoppedLoading = false
                    return
                }
                currentUrl = request.url.toString()
                updateSubtitle(currentUrl)
                showMainFrameError(error.errorCode)
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                // TIDAK PERNAH proceed: sertifikat tidak valid = halaman ditolak.
                handler.cancel()
                showMainFrameError(WebViewClient.ERROR_FAILED_SSL_HANDSHAKE)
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
                onLoadProgress(newProgress)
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
    private fun swapCookiesIn(onReady: () -> Unit) {
        val cm = CookieManager.getInstance()
        // removeAllCookies async: pasang cookie akun ini hanya di callback-nya,
        // kalau tidak penghapusan bisa mendarat sesudah pemasangan (logout acak).
        cm.removeAllCookies {
            val stored = store.cookiesOf(account)
            stored.forEach { (host, header) ->
                val url = "https://$host"
                CookieIO.headerToPairs(header).forEach { (name, value) ->
                    cm.setCookie(url, "$name=$value; Domain=$host; Path=/")
                }
            }
            cm.flush()
            runOnUiThread(onReady)
        }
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
        PremiumToast.show(this, "Diminimalkan — buka akun yang sama untuk lanjut tanpa reload", ToastKind.INFO)
        finish()
    }

    private fun closeAndHarvest() {
        harvestCookies()
        closed = true
        if (SingleSlotCache.webView === webView) {
            // WebView yang sedang tampil dihancurkan onDestroy; cache cukup
            // dilepas agar onPause/onDestroy tidak menyentuh WebView ter-destroy.
            SingleSlotCache.webView = null
            SingleSlotCache.accountId = null
            SingleSlotCache.serviceId = null
            SingleSlotCache.stateBundle = null
        } else if (SingleSlotCache.accountId == account.id) {
            SingleSlotCache.clear()
        }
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
        if (::webView.isInitialized && !minimized && !closed) harvestCookies()
    }

    override fun onDestroy() {
        if (::webView.isInitialized && !minimized) {
            if (!closed) harvestCookies()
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

        /** Ekstensi yang pantas ditawari "Unduh berkas ini" di menu aksi. */
        private val DOWNLOADABLE_EXTENSIONS = setOf(
            "mp4", "m4v", "webm", "mov", "mp3", "m4a", "wav", "ogg",
            "pdf", "zip", "jpg", "jpeg", "png", "gif", "webp"
        )
    }
}

