package id.cloneku

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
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
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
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
    private var subtitleView: TextView? = null
    private var progressTrack: View? = null
    private var progressFill: View? = null
    private var errorOverlay: View? = null
    private var errorTitle: TextView? = null
    private var errorDesc: TextView? = null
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

        root.addView(buildToolbar())
        // Garis rambut pemisah toolbar / konten.
        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, GlassUi.dp(this@WebViewActivity, 1))
            setBackgroundColor(GlassUi.BORDER)
        })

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
        content.addView(buildProgress())
        content.addView(buildErrorOverlay())
        root.addView(content)

        downloadHelper = DownloadHelper(this, webView)
        attachClients()

        setContentView(root)
    }

    // ---------- Chrome: toolbar ----------

    private fun buildToolbar(): View {
        val toolbar = GlassUi.row(this).apply {
            layoutParams = GlassUi.matchWrap()
            setBackgroundColor(GlassUi.CARD)
            setPadding(
                GlassUi.dp(this@WebViewActivity, 12), GlassUi.dp(this@WebViewActivity, 8),
                GlassUi.dp(this@WebViewActivity, 12), GlassUi.dp(this@WebViewActivity, 8)
            )
        }

        // Tile layanan (ikon merek dari subset FA yang memang terpasang).
        val (glyph, brands) = Fa.serviceIcon(service.id)
        val tile = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(this@WebViewActivity, 40), GlassUi.dp(this@WebViewActivity, 40)
            )
            background = GlassUi.tile(this@WebViewActivity, 12)
            addView(faIcon(this@WebViewActivity, glyph, 18f, GlassUi.TILE_INK, brands).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            })
        }
        toolbar.addView(tile)

        val titles = GlassUi.column(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            GlassUi.margins(
                this, GlassUi.dp(this@WebViewActivity, 10), 0,
                GlassUi.dp(this@WebViewActivity, 8), 0
            )
        }
        titles.addView(GlassUi.text(this, account.displayName(service.name), 15f, bold = true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        subtitleView = GlassUi.text(this, service.name, 12f, bold = false, color = GlassUi.SUB).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titles.addView(subtitleView)
        toolbar.addView(titles)

        // Minimize: berlabel jelas, target sentuh 48dp, tanpa reload saat dibuka lagi.
        val minimizeBtn = GlassUi.iconButton(
            this, Fa.COMPRESS, "Minimize", dark = false,
            iconSizeSp = 14f, labelSizeSp = 14f
        ).apply {
            layoutParams = GlassUi.wrapWrap()
            minimumHeight = GlassUi.dp(this@WebViewActivity, 48)
            contentDescription = "Minimize — kembali tanpa memuat ulang halaman"
            setOnClickListener { minimize() }
        }
        pressFeedback(minimizeBtn)
        toolbar.addView(minimizeBtn)

        // Menu aksi: target 48x48dp.
        val menuBtn = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(this@WebViewActivity, 48), GlassUi.dp(this@WebViewActivity, 48)
            ).apply { setMargins(GlassUi.dp(this@WebViewActivity, 8), 0, 0, 0) }
            background = GlassUi.pill(this@WebViewActivity, active = false)
            isClickable = true
            isFocusable = true
            contentDescription = "Menu aksi halaman"
            addView(faIcon(this@WebViewActivity, Fa.ELLIPSIS, 16f, GlassUi.INK).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            })
            setOnClickListener { showActionSheet() }
        }
        pressFeedback(menuBtn)
        toolbar.addView(menuBtn)

        return toolbar
    }

    private fun updateSubtitle(url: String?) {
        val host = url?.let { hostOf(it) }
        subtitleView?.text = if (host.isNullOrBlank()) service.name else "${service.name} • $host"
    }

    /** Umpan balik tekan halus (scale 0,97) tanpa menelan klik. */
    private fun pressFeedback(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f)
                    .setDuration(100).setInterpolator(DecelerateInterpolator()).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate()
                    .scaleX(1f).scaleY(1f)
                    .setDuration(140).setInterpolator(DecelerateInterpolator()).start()
            }
            false
        }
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

    private fun buildProgress(): View {
        val track = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, GlassUi.dp(this@WebViewActivity, 3),
                Gravity.TOP
            )
            setBackgroundColor(ColorUtils.setAlphaComponent(GlassUi.BORDER, 140))
            visibility = View.GONE
        }
        val fill = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(GlassUi.ACCENT)
            pivotX = 0f
            scaleX = 0f
        }
        track.addView(fill)
        progressTrack = track
        progressFill = fill
        return track
    }

    private fun onLoadProgress(progress: Int) {
        val track = progressTrack ?: return
        val fill = progressFill ?: return
        loading = progress in 1..99
        when {
            progress in 1..99 -> {
                track.visibility = View.VISIBLE
                track.alpha = 1f
                fill.animate().cancel()
                fill.animate()
                    .scaleX(max(progress, 4) / 100f)
                    .setDuration(160)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
            progress >= 100 -> {
                fill.animate().cancel()
                fill.animate().scaleX(1f).setDuration(120)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        if (!loading) {
                            track.animate().alpha(0f).setDuration(180)
                                .withEndAction {
                                    track.visibility = View.GONE
                                    track.alpha = 1f
                                    fill.scaleX = 0f
                                }.start()
                        }
                    }.start()
            }
            else -> {
                track.visibility = View.GONE
                fill.scaleX = 0f
            }
        }
    }

    // ---------- Chrome: state error / offline ----------

    private fun buildErrorOverlay(): View {
        val overlay = GlassUi.column(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            background = GlassUi.appBackground()
            gravity = Gravity.CENTER
            setPadding(
                GlassUi.dp(this@WebViewActivity, 32), GlassUi.dp(this@WebViewActivity, 24),
                GlassUi.dp(this@WebViewActivity, 32), GlassUi.dp(this@WebViewActivity, 24)
            )
            isClickable = true
            isFocusable = true
            visibility = View.GONE
        }

        val tile = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(this@WebViewActivity, 56), GlassUi.dp(this@WebViewActivity, 56)
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
            background = GlassUi.tile(this@WebViewActivity, 16)
            addView(faIcon(this@WebViewActivity, Fa.GLOBE, 24f, GlassUi.TILE_INK).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            })
        }
        overlay.addView(tile)

        errorTitle = GlassUi.text(this, "Tidak bisa memuat halaman", 18f, bold = true).apply {
            gravity = Gravity.CENTER
            GlassUi.margins(this, 0, GlassUi.dp(this@WebViewActivity, 16), 0, 0)
        }
        overlay.addView(errorTitle)

        errorDesc = GlassUi.text(
            this,
            "Periksa koneksi internetmu, lalu coba lagi. Sesi akun ini tetap tersimpan.",
            14f, bold = false, color = GlassUi.SUB
        ).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.3f)
            GlassUi.margins(this, 0, GlassUi.dp(this@WebViewActivity, 8), 0, 0)
        }
        overlay.addView(errorDesc)

        val buttons = GlassUi.row(this).apply {
            layoutParams = GlassUi.wrapWrap()
            gravity = Gravity.CENTER
            GlassUi.margins(this, 0, GlassUi.dp(this@WebViewActivity, 20), 0, 0)
        }
        val retryBtn = GlassUi.darkButton(this, "Coba lagi").apply {
            layoutParams = GlassUi.wrapWrap()
            minimumHeight = GlassUi.dp(this@WebViewActivity, 48)
            setPadding(
                GlassUi.dp(this@WebViewActivity, 22), GlassUi.dp(this@WebViewActivity, 10),
                GlassUi.dp(this@WebViewActivity, 22), GlassUi.dp(this@WebViewActivity, 10)
            )
            setOnClickListener {
                hideError()
                if (webView.url.isNullOrBlank()) webView.loadUrl(service.url) else webView.reload()
            }
        }
        pressFeedback(retryBtn)
        buttons.addView(retryBtn)
        val minimizeBtn = GlassUi.glassButton(this, "Minimize").apply {
            layoutParams = GlassUi.wrapWrap()
            minimumHeight = GlassUi.dp(this@WebViewActivity, 48)
            setPadding(
                GlassUi.dp(this@WebViewActivity, 20), GlassUi.dp(this@WebViewActivity, 10),
                GlassUi.dp(this@WebViewActivity, 20), GlassUi.dp(this@WebViewActivity, 10)
            )
            GlassUi.margins(this, GlassUi.dp(this@WebViewActivity, 10), 0, 0, 0)
            setOnClickListener { minimize() }
        }
        pressFeedback(minimizeBtn)
        buttons.addView(minimizeBtn)
        overlay.addView(buttons)

        errorOverlay = overlay
        return overlay
    }

    private fun showError(title: String, desc: String) {
        errorTitle?.text = title
        errorDesc?.text = desc
        errorOverlay?.visibility = View.VISIBLE
    }

    private fun hideError() {
        errorOverlay?.visibility = View.GONE
    }

    private fun showMainFrameError(errorCode: Int) {
        when (errorCode) {
            WebViewClient.ERROR_HOST_LOOKUP,
            WebViewClient.ERROR_CONNECT,
            WebViewClient.ERROR_TIMEOUT,
            WebViewClient.ERROR_IO -> showError(
                "Tidak bisa memuat halaman",
                "Koneksi ke ${service.name} gagal. Periksa internetmu, lalu coba lagi — " +
                    "sesi akun ini tetap tersimpan."
            )
            WebViewClient.ERROR_FAILED_SSL_HANDSHAKE -> showError(
                "Koneksi aman gagal diverifikasi",
                "Sertifikat keamanan situs tidak bisa dipastikan, jadi halaman tidak dibuka. " +
                    "Coba lagi nanti atau periksa jaringan yang kamu pakai."
            )
            else -> showError(
                "Halaman gagal dimuat",
                "Terjadi gangguan saat membuka ${service.name}. Coba muat ulang; " +
                    "sesi akun ini tetap tersimpan."
            )
        }
    }

    // ---------- Chrome: menu aksi (lembar bawah) ----------

    private fun showActionSheet() {
        val url = currentUrl?.takeIf { it.isNotBlank() && it != "about:blank" }
        val isHttp = url != null && (url.startsWith("https://") || url.startsWith("http://"))
        val host = url?.let { hostOf(it) }

        val dialog = Dialog(this)
        val sheet = GlassUi.column(this).apply {
            background = rounded(GlassUi.CARD, GlassUi.BORDER, 24)
            setPadding(0, GlassUi.dp(this@WebViewActivity, 10), 0, GlassUi.dp(this@WebViewActivity, 8))
        }
        // Pegangan lembar.
        sheet.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(this@WebViewActivity, 36), GlassUi.dp(this@WebViewActivity, 4)
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, 0, 0, GlassUi.dp(this@WebViewActivity, 8))
            }
            background = rounded(ColorUtils.setAlphaComponent(GlassUi.SUB, 110), Color.TRANSPARENT, 2)
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            isVerticalScrollBarEnabled = false
        }
        val body = GlassUi.column(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(
                GlassUi.dp(this@WebViewActivity, 8), 0,
                GlassUi.dp(this@WebViewActivity, 8), 0
            )
        }
        scroll.addView(body)
        sheet.addView(scroll)

        // Kepala lembar: akun + host aktif.
        val header = GlassUi.column(this).apply {
            setPadding(
                GlassUi.dp(this@WebViewActivity, 12), GlassUi.dp(this@WebViewActivity, 2),
                GlassUi.dp(this@WebViewActivity, 12), GlassUi.dp(this@WebViewActivity, 8)
            )
        }
        header.addView(GlassUi.text(this, account.displayName(service.name), 16f, bold = true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        header.addView(
            GlassUi.text(
                this,
                if (host.isNullOrBlank()) service.name else "${service.name} • $host",
                12f, bold = false, color = GlassUi.SUB
            ).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        body.addView(header)

        fun addRow(icon: View, label: String, sub: String, action: () -> Unit) {
            val row = GlassUi.row(this).apply {
                layoutParams = GlassUi.matchWrap()
                minimumHeight = GlassUi.dp(this@WebViewActivity, 56)
                setPadding(
                    GlassUi.dp(this@WebViewActivity, 12), GlassUi.dp(this@WebViewActivity, 8),
                    GlassUi.dp(this@WebViewActivity, 12), GlassUi.dp(this@WebViewActivity, 8)
                )
                background = rowBackground()
                isClickable = true
                isFocusable = true
                contentDescription = label
                setOnClickListener {
                    dialog.dismiss()
                    action()
                }
            }
            val iconTile = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    GlassUi.dp(this@WebViewActivity, 38), GlassUi.dp(this@WebViewActivity, 38)
                )
                background = GlassUi.tile(this@WebViewActivity, 11)
                addView(icon.apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                })
            }
            row.addView(iconTile)
            val texts = GlassUi.column(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                GlassUi.margins(this, GlassUi.dp(this@WebViewActivity, 12), 0, 0, 0)
            }
            texts.addView(GlassUi.text(this, label, 15f, bold = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            texts.addView(GlassUi.text(this, sub, 12f, bold = false, color = GlassUi.SUB).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            row.addView(texts)
            body.addView(row)
        }

        if (loading) {
            addRow(StrokeIconView(this, StrokeIconView.Kind.STOP, GlassUi.ACCENT), "Berhenti memuat", "Hentikan pemuatan halaman ini") {
                userStoppedLoading = true
                webView.stopLoading()
                onLoadProgress(100)
            }
        } else {
            addRow(StrokeIconView(this, StrokeIconView.Kind.REFRESH, GlassUi.ACCENT), "Muat ulang", "Muat ulang halaman ini") {
                hideError()
                if (webView.url.isNullOrBlank()) webView.loadUrl(service.url) else webView.reload()
            }
        }

        if (isHttp && url != null) {
            addRow(StrokeIconView(this, StrokeIconView.Kind.COPY, GlassUi.ACCENT), "Salin tautan", host ?: "Tautan halaman ini") {
                copyLink(url)
            }
            addRow(
                faIcon(this, Fa.OPEN_EXTERNAL, 16f, GlassUi.TILE_INK),
                "Buka di browser",
                "Di luar CloneKu, tanpa sesi akun ini"
            ) {
                openExternal(url)
            }
            // Unduh hanya bila URL saat ini memang berkas yang bisa diunduh,
            // bukan halaman web biasa (mengunduh HTML tidak ada gunanya).
            downloadableExtension(url)?.let { ext ->
                addRow(
                    StrokeIconView(this, StrokeIconView.Kind.DOWNLOAD, GlassUi.ACCENT),
                    "Unduh berkas ini",
                    "Berkas .$ext dari halaman ini"
                ) {
                    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: ""
                    downloadHelper.handleDownload(
                        url, webView.settings.userAgentString ?: "", "", mime
                    )
                }
            }
        }

        // Pemisah sebelum aksi menutup.
        body.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, GlassUi.dp(this@WebViewActivity, 1)
            ).apply {
                setMargins(
                    GlassUi.dp(this@WebViewActivity, 12), GlassUi.dp(this@WebViewActivity, 6),
                    GlassUi.dp(this@WebViewActivity, 12), GlassUi.dp(this@WebViewActivity, 6)
                )
            }
            setBackgroundColor(GlassUi.BORDER)
        })
        addRow(
            faIcon(this, Fa.XMARK, 16f, GlassUi.TILE_INK),
            "Tutup akun",
            "Sesi disimpan; halaman ditutup"
        ) {
            closeAndHarvest()
        }

        // Lembar melayang: margin sisi + di atas navigation bar.
        val bottomInset = rootView?.let {
            ViewCompat.getRootWindowInsets(it)
                ?.getInsets(WindowInsetsCompat.Type.systemBars())?.bottom
        } ?: 0
        val wrap = FrameLayout(this).apply {
            setPadding(
                GlassUi.dp(this@WebViewActivity, 12), 0,
                GlassUi.dp(this@WebViewActivity, 12),
                GlassUi.dp(this@WebViewActivity, 12) + bottomInset
            )
            addView(sheet)
        }

        dialog.setContentView(wrap)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            attributes = attributes.apply {
                width = WindowManager.LayoutParams.MATCH_PARENT
                height = WindowManager.LayoutParams.WRAP_CONTENT
                dimAmount = 0.35f
            }
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.show()
        // Masuk halus dari bawah (ease-out, di bawah 300ms).
        sheet.alpha = 0f
        sheet.translationY = GlassUi.dp(this, 24).toFloat()
        sheet.animate().alpha(1f).translationY(0f)
            .setDuration(220)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun copyLink(url: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null) {
            Toast.makeText(this, "Tidak bisa menyalin tautan", Toast.LENGTH_SHORT).show()
            return
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("tautan", url))
        // Android 13+ menampilkan pemberitahuan salin sendiri.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, "Tautan disalin", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openExternal(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure {
                Toast.makeText(this, "Tidak ada browser untuk membuka tautan", Toast.LENGTH_SHORT).show()
            }
    }

    /** Ekstensi berkas yang masuk akal diunduh dari URL saat ini, atau null. */
    private fun downloadableExtension(url: String): String? {
        val path = runCatching { Uri.parse(url).path }.getOrNull() ?: return null
        val ext = path.substringAfterLast('.', "").lowercase(Locale.US)
        return ext.takeIf { it in DOWNLOADABLE_EXTENSIONS }
    }

    private fun rounded(fill: Int, stroke: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = GlassUi.dp(this@WebViewActivity, radiusDp).toFloat()
            setColor(fill)
            if (stroke != Color.TRANSPARENT) setStroke(GlassUi.dp(this@WebViewActivity, 1), stroke)
        }

    private fun rowBackground(): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_pressed),
            rounded(GlassUi.TILE_BG, Color.TRANSPARENT, 16)
        )
        addState(
            intArrayOf(android.R.attr.state_focused),
            rounded(GlassUi.TILE_BG, Color.TRANSPARENT, 16)
        )
        addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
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
        Toast.makeText(this, "Diminimalkan — buka akun yang sama untuk lanjut tanpa reload", Toast.LENGTH_SHORT).show()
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

/**
 * Ikon stroke kecil yang digambar sendiri untuk aksi menu (muat ulang, salin,
 * unduh, berhenti). Font Awesome yang terpasang adalah subset 19 glif dan
 * tidak memuat ikon-ikon ini, jadi memakainya akan tampil sebagai kotak tofu.
 * Geometri mengikuti kisi 24 unit ala ikon stroke umum, ujung membulat.
 */
private class StrokeIconView(
    context: Context,
    private val kind: Kind,
    color: Int
) : View(context) {

    enum class Kind { REFRESH, STOP, COPY, DOWNLOAD }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color
    }

    init {
        val size = GlassUi.dp(context, 20)
        minimumWidth = size
        minimumHeight = size
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = GlassUi.dp(context, 20)
        setMeasuredDimension(
            resolveSize(size, widthMeasureSpec),
            resolveSize(size, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = minOf(width, height) / 24f
        canvas.save()
        canvas.translate((width - 24f * scale) / 2f, (height - 24f * scale) / 2f)
        canvas.scale(scale, scale)
        when (kind) {
            Kind.REFRESH -> {
                // Busur hampir penuh dengan celah di kanan atas + mata panah.
                canvas.drawArc(RectF(4f, 4f, 20f, 20f), 40f, 300f, false, paint)
                val head = Path().apply {
                    moveTo(19.5f, 4.5f)
                    lineTo(19.5f, 9.5f)
                    lineTo(14.5f, 9.5f)
                }
                canvas.drawPath(head, paint)
            }
            Kind.STOP -> {
                canvas.drawRoundRect(RectF(7f, 7f, 17f, 17f), 2f, 2f, paint)
            }
            Kind.COPY -> {
                canvas.drawRoundRect(RectF(9f, 9f, 20f, 20f), 2f, 2f, paint)
                val front = Path().apply {
                    moveTo(5f, 15f)
                    lineTo(4f, 15f)
                    arcTo(RectF(2f, 11f, 6f, 15f), 90f, 90f)
                    lineTo(2f, 4f)
                    arcTo(RectF(2f, 2f, 6f, 6f), 180f, 90f)
                    lineTo(13f, 2f)
                    arcTo(RectF(11f, 2f, 15f, 6f), 270f, 90f)
                    lineTo(15f, 5f)
                }
                canvas.drawPath(front, paint)
            }
            Kind.DOWNLOAD -> {
                val arrow = Path().apply {
                    moveTo(12f, 3f)
                    lineTo(12f, 15f)
                    moveTo(7f, 10.5f)
                    lineTo(12f, 15.5f)
                    lineTo(17f, 10.5f)
                }
                canvas.drawPath(arrow, paint)
                val tray = Path().apply {
                    moveTo(4f, 16.5f)
                    lineTo(4f, 20f)
                    lineTo(20f, 20f)
                    lineTo(20f, 16.5f)
                }
                canvas.drawPath(tray, paint)
            }
        }
        canvas.restore()
    }
}
