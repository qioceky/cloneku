package id.cloneku

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils

/**
 * Komponen visual chrome WebView + dekorasi pengaturan (v1.4.0).
 *
 * Murni presentasi: tidak menyentuh WebView, cookie, izin, unduhan, atau
 * proxy. Pemanggil (WebViewActivity) memasang [ChromeToolbar.view],
 * [ChromeProgress.view], [ChromeStateOverlay.view], dan bila perlu
 * [ChromeLoading.view] ke hierarki yang sudah ada, lalu meneruskan peristiwa
 * yang memang sudah diterimanya (progress, host aktif, error frame utama)
 * ke metode update komponen. Logika pemuatan tidak berubah.
 *
 * Warna dibaca dari token [GlassUi] + nada semantik di bawah saat view
 * dibangun, jadi tema Terang/Gelap/Sistem ikut begitu Activity dibangun
 * ulang. Nada: indigo tampilan, teal akun, violet layanan kustom (hemat),
 * amber keamanan, merah lembut bahaya/cookie, biru data, abu tentang,
 * hijau status aman/aktif. Setiap pasangan tinta-di-atas-tint >= 4.5:1 di
 * kedua tema.
 *
 * Ikon garis digambar sendiri ([ChromeStrokeIcon]) karena subset Font
 * Awesome yang terpasang hanya 19 glif dan tidak memuat matahari/bulan/
 * gembok/wifi-mati; memakai glif di luar subset tampil sebagai kotak tofu.
 * Tanpa blur: permukaan padat + border tipis + elevasi kecil saja.
 */
object ChromeUi {

    enum class Tone { INDIGO, TEAL, VIOLET, AMBER, RED, BLUE, GRAY, GREEN }

    /** True bila palet aktif gelap (dibaca dari token, bukan dari mode tersimpan). */
    fun isDark(): Boolean {
        val bg = GlassUi.BG
        val luminance = (0.299 * Color.red(bg) +
            0.587 * Color.green(bg) +
            0.114 * Color.blue(bg)) / 255.0
        return luminance < 0.5
    }

    /** Latar tint lembut untuk tile/chip nada ini. */
    fun toneBg(tone: Tone): Int = Color.parseColor(
        if (isDark()) when (tone) {
            Tone.INDIGO -> "#262B4A"; Tone.TEAL -> "#123B38"; Tone.VIOLET -> "#2E2450"
            Tone.AMBER -> "#3D2E12"; Tone.RED -> "#3F1D22"; Tone.BLUE -> "#1B2C4D"
            Tone.GRAY -> "#262C3A"; Tone.GREEN -> "#14301F"
        } else when (tone) {
            Tone.INDIGO -> "#EEF2FF"; Tone.TEAL -> "#E6F7F4"; Tone.VIOLET -> "#F3EFFF"
            Tone.AMBER -> "#FFF4E0"; Tone.RED -> "#FDECEC"; Tone.BLUE -> "#E8F1FE"
            Tone.GRAY -> "#EEF1F5"; Tone.GREEN -> "#E7F6EC"
        }
    )

    /** Tinta ikon/teks nada ini di atas [toneBg] maupun di atas kartu. */
    fun toneInk(tone: Tone): Int = Color.parseColor(
        if (isDark()) when (tone) {
            Tone.INDIGO -> "#A5B4FC"; Tone.TEAL -> "#5EEAD4"; Tone.VIOLET -> "#C4B5FD"
            Tone.AMBER -> "#FCD34D"; Tone.RED -> "#FCA5A5"; Tone.BLUE -> "#93C5FD"
            Tone.GRAY -> "#B6BECF"; Tone.GREEN -> "#86EFAC"
        } else when (tone) {
            Tone.INDIGO -> "#4F46E5"; Tone.TEAL -> "#0F766E"; Tone.VIOLET -> "#6D28D9"
            Tone.AMBER -> "#B45309"; Tone.RED -> "#B91C1C"; Tone.BLUE -> "#1D4ED8"
            Tone.GRAY -> "#475569"; Tone.GREEN -> "#166534"
        }
    )

    /** Isi penuh nada ini; glif/teks putih di atasnya >= 5:1 di kedua tema. */
    fun toneSolid(tone: Tone): Int = Color.parseColor(
        when (tone) {
            Tone.INDIGO -> "#4F46E5"; Tone.TEAL -> "#0F766E"; Tone.VIOLET -> "#6D28D9"
            Tone.AMBER -> "#B45309"; Tone.RED -> "#B91C1C"; Tone.BLUE -> "#1D4ED8"
            Tone.GRAY -> "#475569"; Tone.GREEN -> "#15803D"
        }
    )

    /** True bila pengguna mematikan animasi sistem; komponen jadi statis. */
    fun reducedMotion(context: Context): Boolean =
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f

    private fun dp(context: Context, value: Int): Int = GlassUi.dp(context, value)

    internal fun rounded(fill: Int, radiusDp: Int, context: Context, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(dp(context, 1), stroke)
        }

    internal fun circle(fill: Int, stroke: Int? = null, strokeDp: Int = 1, context: Context): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (stroke != null) setStroke(dp(context, strokeDp), stroke)
        }

    /** Gradien merek indigo -> violet, dipakai hemat (tile utama, progress). */
    internal fun brandGradient(context: Context, radiusDp: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (isDark()) {
                intArrayOf(Color.parseColor("#4338CA"), Color.parseColor("#5B21B6"))
            } else {
                intArrayOf(Color.parseColor("#4F46E5"), Color.parseColor("#6D28D9"))
            }
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
        }

    /**
     * Tile ikon squircle berwarna nada. [filled] = isi penuh + glif putih
     * (hanya untuk aksi utama satu per grup, mis. tambah layanan).
     */
    fun toneTile(
        context: Context,
        glyph: String,
        tone: Tone,
        sizeDp: Int = 40,
        iconSp: Float = 16f,
        filled: Boolean = false,
        brandsFont: Boolean = false
    ): FrameLayout = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
        background = if (filled) {
            rounded(toneSolid(tone), 12, context)
        } else {
            rounded(toneBg(tone), 12, context)
        }
        addView(
            faIcon(
                context, glyph, iconSp,
                if (filled) Color.WHITE else toneInk(tone), brandsFont
            ).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        )
    }

    /** Kepala grup pengaturan: tile ikon kecil + judul + catatan hitungan. */
    fun sectionHeader(
        context: Context,
        glyph: String,
        tone: Tone,
        title: String,
        note: String? = null
    ): View {
        val row = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            setPadding(dp(context, 2), 0, dp(context, 2), dp(context, 10))
        }
        row.addView(toneTile(context, glyph, tone, sizeDp = 28, iconSp = 12.5f).apply {
            background = rounded(toneBg(tone), 9, context)
        })
        row.addView(
            GlassUi.text(context, title, 14.5f, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                ).apply { setMargins(dp(context, 10), 0, dp(context, 8), 0) }
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        if (note != null) {
            row.addView(ChromeStatusChip(context, note, tone, dot = false).view)
        }
        return row
    }

    /** Garis pemisah antarbaris, menjorok sejajar awal teks baris. */
    fun divider(context: Context, insetStartDp: Int = 68): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, dp(context, 1) / 2)
        ).apply { setMargins(dp(context, insetStartDp), 0, dp(context, 16), 0) }
        setBackgroundColor(GlassUi.BORDER)
    }

    /** Umpan balik tekan skala 0,97 tanpa menelan klik; diam bila reduced-motion. */
    fun pressScale(view: View, pressedScale: Float = 0.97f) {
        if (reducedMotion(view.context)) return
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate()
                    .scaleX(pressedScale).scaleY(pressedScale)
                    .setDuration(100).setInterpolator(DecelerateInterpolator()).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate()
                    .scaleX(1f).scaleY(1f)
                    .setDuration(140).setInterpolator(DecelerateInterpolator()).start()
            }
            false
        }
    }

    /** Ripple terpotong radius sudut di atas latar [base]. */
    fun boundedRipple(
        context: Context,
        base: Drawable?,
        radiusDp: Int,
        rippleColor: Int = PremiumUi.withAlpha(GlassUi.ACCENT, 36)
    ): Drawable = PremiumUi.pressableBackground(context, base, radiusDp, rippleColor)

    // ---------- Toolbar chrome ----------

    /**
     * Toolbar konteks akun/host. Ganti `buildToolbar()` + garis rambut di
     * bawahnya dengan [ChromeToolbar.view] (garis sudah termasuk), lalu:
     * - `updateSubtitle(url)` lama -> `toolbar.updateHost(hostOf(url))`
     *   (atau `toolbar.updateSubtitle(serviceName, host)`),
     * - di `onProgressChanged` -> `toolbar.setLoading(progress in 1..99)`,
     * - di error frame utama -> `toolbar.setError(true)`, di
     *   `onPageStarted` -> `toolbar.setError(false)`,
     * - opsional `toolbar.setSecure(url?.startsWith("https://"))` untuk
     *   ikon gembok di subjudul (null = sembunyikan).
     * Tombol Minimize berlabel; di layar < 380dp label disembunyikan agar
     * nama akun tidak terdesak (contentDescription tetap lengkap).
     * [tileGradient] opsional (2 warna) untuk menyelaraskan tile dengan
     * palet layanan di beranda; null = gradien merek indigo-violet.
     */
    fun toolbar(
        context: Context,
        serviceGlyph: String,
        brandsFont: Boolean,
        accountName: String,
        serviceName: String,
        onMinimize: () -> Unit,
        onMenu: () -> Unit,
        tileGradient: IntArray? = null,
        glyphColor: Int = Color.WHITE
    ): ChromeToolbar = ChromeToolbar(
        context, serviceGlyph, brandsFont, accountName, serviceName,
        onMinimize, onMenu, tileGradient, glyphColor
    )

    /**
     * Progress tipis 3dp melayang di tepi atas area konten. Pasang sebagai
     * anak FrameLayout konten sesudah WebView (Gravity.TOP sudah diatur).
     * `setProgress` menerima nilai `onProgressChanged` apa adanya:
     * 1..99 tampil, >=100 selesai lalu memudar, 0 sembunyi.
     */
    fun progress(context: Context): ChromeProgress = ChromeProgress(context)

    /**
     * Overlay state error/offline/SSL berilustrasi. Pasang sebagai anak
     * terakhir FrameLayout konten. [onRetry] dan [onMinimize] milik
     * pemanggil (muat ulang / minimize yang sudah ada). Tidak ada tombol
     * "lanjutkan" untuk SSL — hanya coba lagi dan minimize.
     */
    fun stateOverlay(
        context: Context,
        onRetry: () -> Unit,
        onMinimize: () -> Unit
    ): ChromeStateOverlay = ChromeStateOverlay(context, onRetry, onMinimize)

    /**
     * Overlay memuat untuk muatan pertama (sebelum halaman pertama tampil),
     * bukan untuk navigasi berikutnya agar halaman tidak tertutup.
     * Tampilkan saat Activity dibuat tanpa cache minimize, sembunyikan di
     * `onPageFinished` pertama dan di error frame utama.
     */
    fun loadingOverlay(
        context: Context,
        serviceGlyph: String,
        brandsFont: Boolean,
        serviceName: String,
        accountName: String,
        tileGradient: IntArray? = null,
        glyphColor: Int = Color.WHITE
    ): ChromeLoading = ChromeLoading(
        context, serviceGlyph, brandsFont, serviceName, accountName, tileGradient, glyphColor
    )

    // ---------- Lembar aksi (panel) ----------

    /** Pegangan lembar bawah. */
    fun sheetHandle(context: Context): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(context, 36), dp(context, 4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setMargins(0, 0, 0, dp(context, 8))
        }
        background = rounded(
            ColorUtils.setAlphaComponent(GlassUi.SUB, 110), 2, context
        )
    }

    /** Kepala lembar aksi: akun + layanan/host + chip keamanan. */
    fun sheetHeader(
        context: Context,
        accountName: String,
        serviceName: String,
        host: String?,
        secure: Boolean?
    ): View {
        val row = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            setPadding(dp(context, 12), dp(context, 2), dp(context, 12), dp(context, 10))
        }
        row.addView(toneTile(context, Fa.USER, Tone.TEAL, sizeDp = 40, iconSp = 16f))
        val texts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(context, 12), 0, dp(context, 8), 0)
        }
        texts.addView(GlassUi.text(context, accountName, 16f, bold = true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        texts.addView(
            GlassUi.text(
                context,
                if (host.isNullOrBlank()) serviceName else "$serviceName • $host",
                12.5f, bold = false, color = GlassUi.SUB
            ).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                GlassUi.margins(this, 0, dp(context, 1), 0, 0)
            }
        )
        row.addView(texts)
        when (secure) {
            true -> row.addView(
                ChromeStatusChip(context, "Aman", Tone.GREEN, dot = true).view
            )
            false -> row.addView(
                ChromeStatusChip(context, "Tidak aman", Tone.RED, dot = true).view
            )
            null -> Unit
        }
        return row
    }

    /**
     * Baris aksi lembar bawah: tile nada + label/subjudul, target >= 56dp.
     * [icon] bebas: [ChromeStrokeIcon] atau `faIcon(...)`, warnanya tanggung
     * jawab pemanggil (pakai [toneInk] agar selaras tile-nya).
     */
    fun sheetRow(
        context: Context,
        icon: View,
        tone: Tone,
        label: String,
        subtitle: String,
        danger: Boolean = false,
        onClick: () -> Unit
    ): View {
        val row = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            minimumHeight = dp(context, 56)
            setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
            background = boundedRipple(context, null, 16)
            isClickable = true
            isFocusable = true
            contentDescription = label
            setOnClickListener { onClick() }
        }
        val tile = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 38), dp(context, 38))
            background = rounded(toneBg(if (danger) Tone.RED else tone), 11, context)
            addView(icon.apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
        }
        row.addView(tile)
        val texts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(context, 12), 0, 0, 0)
        }
        texts.addView(
            GlassUi.text(
                context, label, 15f, bold = true,
                color = if (danger) toneInk(Tone.RED) else GlassUi.INK
            ).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        texts.addView(
            GlassUi.text(context, subtitle, 12.5f, bold = false, color = GlassUi.SUB).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                GlassUi.margins(this, 0, dp(context, 1), 0, 0)
            }
        )
        row.addView(texts)
        return row
    }

    /** Tombol aksi utama lebar penuh (52dp, aksen, ripple + skala tekan). */
    fun primaryAction(
        context: Context,
        label: String,
        glyph: String? = null,
        onClick: () -> Unit
    ): View {
        val button = PremiumUi.primaryButton(context, label, glyph, onClick)
        pressScale(button, 0.98f)
        return button
    }

    /** Tombol aksi sekunder lebar penuh (52dp, kartu berborder). */
    fun secondaryAction(
        context: Context,
        label: String,
        glyph: String? = null,
        onClick: () -> Unit
    ): View {
        val button = PremiumUi.secondaryButton(context, label, glyph, onClick)
        pressScale(button, 0.98f)
        return button
    }
}

/** Chip status/akun: titik nada opsional + label tebal kecil di pill tint. */
class ChromeStatusChip(
    context: Context,
    label: String,
    tone: ChromeUi.Tone,
    dot: Boolean = true
) {
    private val dotView: View = View(context)
    private val labelView: TextView = GlassUi.text(context, label, 12f, bold = true)

    val view: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(
            GlassUi.dp(context, 10), GlassUi.dp(context, 5),
            GlassUi.dp(context, 10), GlassUi.dp(context, 5)
        )
        addView(dotView.apply {
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 7), GlassUi.dp(context, 7)
            ).apply { setMargins(0, 0, GlassUi.dp(context, 6), 0) }
            visibility = if (dot) View.VISIBLE else View.GONE
        })
        addView(labelView.apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
    }

    init {
        setTone(tone)
    }

    fun setLabel(label: String) {
        labelView.text = label
    }

    fun setTone(tone: ChromeUi.Tone) {
        val ctx = view.context
        view.background = ChromeUi.rounded(ChromeUi.toneBg(tone), 999, ctx)
        dotView.background = ChromeUi.circle(ChromeUi.toneSolid(tone), context = ctx)
        labelView.setTextColor(ChromeUi.toneInk(tone))
    }
}

/** Toolbar chrome WebView; lihat [ChromeUi.toolbar] untuk cara pasang. */
class ChromeToolbar internal constructor(
    private val context: Context,
    serviceGlyph: String,
    brandsFont: Boolean,
    accountName: String,
    private var serviceName: String,
    onMinimize: () -> Unit,
    onMenu: () -> Unit,
    tileGradient: IntArray? = null,
    glyphColor: Int = Color.WHITE
) {
    private fun dp(value: Int): Int = GlassUi.dp(context, value)

    private val statusDot: View = View(context)
    private val lockIcon: ChromeStrokeIcon =
        ChromeStrokeIcon(context, ChromeStrokeIcon.Kind.LOCK, ChromeUi.toneInk(ChromeUi.Tone.GREEN), 12)
    private val subtitleView: TextView =
        GlassUi.text(context, serviceName, 12f, bold = false, color = GlassUi.SUB)

    val view: View

    init {
        val column = GlassUi.column(context).apply { layoutParams = GlassUi.matchWrap() }
        val bar = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            setBackgroundColor(GlassUi.CARD)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        // Tile layanan gradien merek + titik status di sudut bawah-kanan.
        val tileWrap = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        }
        tileWrap.addView(FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(dp(42), dp(42))
            background = if (tileGradient != null && tileGradient.size >= 2) {
                GradientDrawable(GradientDrawable.Orientation.TL_BR, tileGradient).apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(13).toFloat()
                }
            } else {
                ChromeUi.brandGradient(context, 13)
            }
            addView(faIcon(context, serviceGlyph, 18f, glyphColor, brandsFont).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
        })
        tileWrap.addView(statusDot.apply {
            layoutParams = FrameLayout.LayoutParams(dp(13), dp(13), Gravity.BOTTOM or Gravity.END)
            background = ChromeUi.circle(
                ChromeUi.toneSolid(ChromeUi.Tone.GREEN),
                stroke = GlassUi.CARD, strokeDp = 2, context = context
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        bar.addView(tileWrap)

        val titles = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(10), 0, dp(8), 0)
        }
        titles.addView(GlassUi.text(context, accountName, 15f, bold = true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        val subtitleRow = GlassUi.row(context)
        subtitleRow.addView(lockIcon.apply {
            layoutParams = LinearLayout.LayoutParams(dp(12), dp(12))
                .apply { setMargins(0, 0, dp(4), 0) }
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        subtitleRow.addView(subtitleView.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        titles.addView(subtitleRow)
        bar.addView(titles)

        // Minimize: berlabel di layar lega, ikon saja di layar sempit.
        val narrow = context.resources.configuration.screenWidthDp in 1 until 380
        val minimizeBtn = GlassUi.iconButton(
            context, Fa.COMPRESS, if (narrow) null else "Minimize", dark = false,
            iconSizeSp = 14f, labelSizeSp = 14f
        ).apply {
            layoutParams = GlassUi.wrapWrap()
            minimumHeight = dp(48)
            if (narrow) minimumWidth = dp(48)
            background = ChromeUi.boundedRipple(
                context, GlassUi.pill(context, active = false), 999
            )
            contentDescription = "Minimize — kembali tanpa memuat ulang halaman"
            setOnClickListener { onMinimize() }
        }
        ChromeUi.pressScale(minimizeBtn)
        bar.addView(minimizeBtn)

        val menuBtn = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                .apply { setMargins(dp(8), 0, 0, 0) }
            background = ChromeUi.boundedRipple(
                context, GlassUi.pill(context, active = false), 999
            )
            isClickable = true
            isFocusable = true
            contentDescription = "Menu aksi halaman"
            addView(faIcon(context, Fa.ELLIPSIS, 16f, GlassUi.INK).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            setOnClickListener { onMenu() }
        }
        ChromeUi.pressScale(menuBtn)
        bar.addView(menuBtn)

        column.addView(bar)
        // Garis rambut pemisah toolbar / konten (sudah termasuk di sini).
        column.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, dp(1) / 2)
            )
            setBackgroundColor(GlassUi.BORDER)
        })
        view = column
    }

    /** Perbarui host aktif di subjudul; null/kosong = nama layanan saja. */
    fun updateHost(host: String?) {
        subtitleView.text =
            if (host.isNullOrBlank()) serviceName else "$serviceName • $host"
    }

    /** Varian bila nama layanan ikut berubah (jarang; layanan tetap per Activity). */
    fun updateSubtitle(serviceName: String, host: String?) {
        this.serviceName = serviceName
        updateHost(host)
    }

    /** Titik status amber saat memuat, hijau saat selesai (bila tidak error). */
    fun setLoading(loading: Boolean) {
        if (error) return
        setDot(if (loading) ChromeUi.Tone.AMBER else ChromeUi.Tone.GREEN)
    }

    private var error = false

    /** Titik status merah selama overlay error tampil. */
    fun setError(error: Boolean) {
        this.error = error
        setDot(if (error) ChromeUi.Tone.RED else ChromeUi.Tone.GREEN)
    }

    /** Ikon gembok subjudul: true hijau, false merah, null sembunyikan. */
    fun setSecure(secure: Boolean?) {
        when (secure) {
            true -> {
                lockIcon.setColor(ChromeUi.toneInk(ChromeUi.Tone.GREEN))
                lockIcon.visibility = View.VISIBLE
            }
            false -> {
                lockIcon.setColor(ChromeUi.toneInk(ChromeUi.Tone.RED))
                lockIcon.visibility = View.VISIBLE
            }
            null -> lockIcon.visibility = View.GONE
        }
    }

    private fun setDot(tone: ChromeUi.Tone) {
        statusDot.background = ChromeUi.circle(
            ChromeUi.toneSolid(tone),
            stroke = GlassUi.CARD, strokeDp = 2, context = statusDot.context
        )
    }
}

/** Progress tipis chrome; lihat [ChromeUi.progress]. */
class ChromeProgress internal constructor(context: Context) {
    private val fill: View = View(context)
    private val reduced: Boolean = ChromeUi.reducedMotion(context)

    val view: FrameLayout = FrameLayout(context).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, GlassUi.dp(context, 3), Gravity.TOP
        )
        setBackgroundColor(ColorUtils.setAlphaComponent(GlassUi.BORDER, 140))
        visibility = View.GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        view.addView(fill.apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(GlassUi.ACCENT, ChromeUi.toneSolid(ChromeUi.Tone.TEAL))
            )
            pivotX = 0f
            scaleX = 0f
        })
    }

    /** Nilai `onProgressChanged` apa adanya (0..100). */
    fun setProgress(progress: Int) {
        when {
            progress in 1..99 -> {
                view.animate().cancel()
                view.visibility = View.VISIBLE
                view.alpha = 1f
                val target = maxOf(progress, 4) / 100f
                if (reduced) {
                    fill.animate().cancel()
                    fill.scaleX = target
                } else {
                    fill.animate().cancel()
                    fill.animate().scaleX(target).setDuration(160)
                        .setInterpolator(DecelerateInterpolator()).start()
                }
            }
            progress >= 100 -> {
                if (view.visibility != View.VISIBLE) return
                if (reduced) {
                    hide()
                    return
                }
                fill.animate().cancel()
                fill.animate().scaleX(1f).setDuration(120)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        view.animate().alpha(0f).setDuration(180)
                            .withEndAction { hide() }
                            .start()
                    }.start()
            }
            else -> hide()
        }
    }

    fun hide() {
        view.animate().cancel()
        fill.animate().cancel()
        view.visibility = View.GONE
        view.alpha = 1f
        fill.scaleX = 0f
    }
}

enum class ChromeStateKind { OFFLINE, ERROR, SSL }

/** Overlay error/offline/SSL; lihat [ChromeUi.stateOverlay]. */
class ChromeStateOverlay internal constructor(
    private val context: Context,
    onRetry: () -> Unit,
    onMinimize: () -> Unit
) {
    private fun dp(value: Int): Int = GlassUi.dp(context, value)

    private val medallionOuter: View = View(context)
    private val medallionInner: View = View(context)
    private val medallionIcon: ChromeStrokeIcon =
        ChromeStrokeIcon(context, ChromeStrokeIcon.Kind.WIFI_OFF, GlassUi.INK, 30)
    private val titleView: TextView = GlassUi.text(context, "", 19f, bold = true)
    private val descView: TextView =
        GlassUi.text(context, "", 14f, bold = false, color = GlassUi.SUB)
    private val hostChip: ChromeStatusChip =
        ChromeStatusChip(context, "", ChromeUi.Tone.GRAY, dot = false)
    private val sslNote: LinearLayout
    private val content: LinearLayout

    val view: View
    var isShowing: Boolean = false
        private set

    init {
        content = GlassUi.column(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(24), dp(28), dp(24))
        }

        // Medali ilustrasi: dua lingkaran tint bertumpuk + ikon garis besar.
        val medallion = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(92), dp(92)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        medallion.addView(medallionOuter.apply {
            layoutParams = FrameLayout.LayoutParams(dp(92), dp(92), Gravity.CENTER)
        })
        medallion.addView(medallionInner.apply {
            layoutParams = FrameLayout.LayoutParams(dp(68), dp(68), Gravity.CENTER)
        })
        medallion.addView(medallionIcon.apply {
            layoutParams = FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        content.addView(medallion)

        content.addView(titleView.apply {
            gravity = Gravity.CENTER
            GlassUi.margins(this, 0, dp(18), 0, 0)
        })
        content.addView(descView.apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.35f)
            GlassUi.margins(this, dp(4), dp(8), dp(4), 0)
        })
        content.addView(hostChip.view.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, dp(14), 0, 0)
            }
            visibility = View.GONE
        })

        // Catatan khusus SSL: halaman ditolak, tanpa jalan pintas lanjutkan.
        sslNote = GlassUi.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, dp(14), 0, 0)
            }
            background = ChromeUi.rounded(ChromeUi.toneBg(ChromeUi.Tone.RED), 999, context)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            visibility = View.GONE
            addView(
                ChromeStrokeIcon(
                    context, ChromeStrokeIcon.Kind.SHIELD_CHECK,
                    ChromeUi.toneInk(ChromeUi.Tone.RED), 14
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(14), dp(14))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            )
            addView(
                GlassUi.text(
                    context,
                    "Halaman ditolak demi keamanan akunmu",
                    12.5f, bold = true, color = ChromeUi.toneInk(ChromeUi.Tone.RED)
                ).apply { GlassUi.margins(this, dp(7), 0, 0, 0) }
            )
        }
        content.addView(sslNote)

        val buttons = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(24), 0, 0) }
        }
        buttons.addView(
            ChromeUi.primaryAction(context, "Coba lagi") { onRetry() }
                .apply { layoutParams = GlassUi.matchWrap() }
        )
        buttons.addView(
            ChromeUi.secondaryAction(context, "Minimize", Fa.COMPRESS) { onMinimize() }
                .apply {
                    layoutParams = GlassUi.matchWrap()
                    GlassUi.margins(this, 0, dp(10), 0, 0)
                }
        )
        content.addView(buttons)

        val scroll = ScrollView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(content)
        }
        view = FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            background = GlassUi.appBackground()
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            addView(scroll)
        }
    }

    /**
     * Tampilkan state. [host] opsional jadi chip konteks di bawah deskripsi.
     * Untuk [ChromeStateKind.SSL] catatan penolakan tampil dan tetap tidak
     * ada tombol lanjutkan — hanya "Coba lagi" dan "Minimize".
     */
    fun show(kind: ChromeStateKind, title: String, description: String, host: String? = null) {
        val ctx = view.context
        val (tone, icon) = when (kind) {
            ChromeStateKind.OFFLINE -> ChromeUi.Tone.AMBER to ChromeStrokeIcon.Kind.WIFI_OFF
            ChromeStateKind.ERROR -> ChromeUi.Tone.RED to ChromeStrokeIcon.Kind.ALERT
            ChromeStateKind.SSL -> ChromeUi.Tone.RED to ChromeStrokeIcon.Kind.LOCK
        }
        medallionOuter.background = ChromeUi.circle(
            ColorUtils.setAlphaComponent(ChromeUi.toneBg(tone), 150), context = ctx
        )
        medallionInner.background = ChromeUi.circle(ChromeUi.toneBg(tone), context = ctx)
        medallionIcon.setKind(icon)
        medallionIcon.setColor(ChromeUi.toneInk(tone))
        titleView.text = title
        descView.text = description
        if (host.isNullOrBlank()) {
            hostChip.view.visibility = View.GONE
        } else {
            hostChip.setLabel(host)
            hostChip.view.visibility = View.VISIBLE
        }
        sslNote.visibility = if (kind == ChromeStateKind.SSL) View.VISIBLE else View.GONE
        isShowing = true
        view.visibility = View.VISIBLE
        view.announceForAccessibility(title)
        if (!ChromeUi.reducedMotion(ctx)) {
            content.alpha = 0f
            content.translationY = dp(12).toFloat()
            content.animate().alpha(1f).translationY(0f)
                .setDuration(220).setInterpolator(DecelerateInterpolator()).start()
        } else {
            content.alpha = 1f
            content.translationY = 0f
        }
    }

    fun hide() {
        isShowing = false
        content.animate().cancel()
        view.visibility = View.GONE
    }
}

/** Overlay memuat pertama; lihat [ChromeUi.loadingOverlay]. */
class ChromeLoading internal constructor(
    private val context: Context,
    serviceGlyph: String,
    brandsFont: Boolean,
    serviceName: String,
    accountName: String,
    tileGradient: IntArray? = null,
    glyphColor: Int = Color.WHITE
) {
    private fun dp(value: Int): Int = GlassUi.dp(context, value)

    private val bars: List<View> = List(3) { View(context) }
    private var animator: android.animation.ValueAnimator? = null
    private val card: LinearLayout

    val view: FrameLayout = FrameLayout(context).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        background = GlassUi.appBackground()
        isClickable = true
        visibility = View.GONE
    }

    init {
        card = GlassUi.column(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply { setMargins(dp(28), 0, dp(28), 0) }
            background = GlassUi.card(context, 24)
            elevation = dp(2).toFloat()
            setPadding(dp(24), dp(26), dp(24), dp(24))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        card.addView(FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(58)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
            background = if (tileGradient != null && tileGradient.size >= 2) {
                GradientDrawable(GradientDrawable.Orientation.TL_BR, tileGradient).apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(17).toFloat()
                }
            } else {
                ChromeUi.brandGradient(context, 17)
            }
            addView(faIcon(context, serviceGlyph, 25f, glyphColor, brandsFont).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
        })
        card.addView(
            GlassUi.text(context, "Membuka $serviceName", 17f, bold = true).apply {
                gravity = Gravity.CENTER
                GlassUi.margins(this, 0, dp(16), 0, 0)
            }
        )
        card.addView(ChromeStatusChip(context, accountName, ChromeUi.Tone.TEAL).view.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, dp(10), 0, 0)
            }
        })
        // Kerangka baris konten: memberi rasa halaman sedang disiapkan.
        val widths = listOf(1f, 0.82f, 0.64f)
        bars.forEachIndexed { index, bar ->
            card.addView(bar.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(12)).apply {
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                    setMargins(0, if (index == 0) dp(22) else dp(10), 0, 0)
                }
                background = ChromeUi.rounded(GlassUi.TILE_BG, 6, context)
                pivotX = 0f
                scaleX = widths[index]
                alpha = 0.7f
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
        }
        card.addView(
            GlassUi.text(
                context,
                "Sesi akun ini terpisah — akun lain tidak ikut terbuka.",
                12.5f, bold = false, color = GlassUi.SUB
            ).apply {
                gravity = Gravity.CENTER
                setLineSpacing(0f, 1.3f)
                GlassUi.margins(this, dp(8), dp(18), dp(8), 0)
            }
        )
        view.addView(card)
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) = stopShimmer()
        })
    }

    fun show() {
        view.visibility = View.VISIBLE
        view.announceForAccessibility("Memuat halaman")
        if (!ChromeUi.reducedMotion(view.context)) {
            card.alpha = 0f
            card.translationY = dp(10).toFloat()
            card.animate().alpha(1f).translationY(0f)
                .setDuration(200).setInterpolator(DecelerateInterpolator()).start()
            startShimmer()
        }
    }

    fun hide() {
        stopShimmer()
        card.animate().cancel()
        view.visibility = View.GONE
    }

    private fun startShimmer() {
        if (animator?.isRunning == true) return
        animator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1100
            repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.REVERSE
            addUpdateListener { anim ->
                val phase = anim.animatedValue as Float
                bars.forEachIndexed { index, bar ->
                    val offset = (phase + index * 0.18f) % 1f
                    bar.alpha = 0.4f + 0.45f * offset
                }
            }
            start()
        }
    }

    private fun stopShimmer() {
        animator?.cancel()
        animator = null
    }
}

/**
 * Ikon garis 24-unit yang digambar sendiri (subset FA tidak memuatnya).
 * Geometri mengikuti kisi ikon stroke umum, ujung membulat, ketebalan
 * sebanding ukuran tampil.
 */
class ChromeStrokeIcon(
    context: Context,
    kind: Kind,
    color: Int,
    sizeDp: Int = 20
) : View(context) {

    enum class Kind {
        SUN, MOON, PHONE, WIFI_OFF, LOCK, SHIELD_CHECK, REFRESH, ALERT,
        CHECK, GLOBE, STOP, COPY, DOWNLOAD, CHEVRON_LEFT
    }

    private var kind: Kind = kind
    private val sizePx: Int = GlassUi.dp(context, sizeDp)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }

    init {
        minimumWidth = sizePx
        minimumHeight = sizePx
    }

    fun setKind(kind: Kind) {
        this.kind = kind
        invalidate()
    }

    fun setColor(color: Int) {
        paint.color = color
        fillPaint.color = color
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(sizePx, widthMeasureSpec),
            resolveSize(sizePx, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = minOf(width, height) / 24f
        if (scale <= 0f) return
        canvas.save()
        canvas.translate((width - 24f * scale) / 2f, (height - 24f * scale) / 2f)
        canvas.scale(scale, scale)
        when (kind) {
            Kind.SUN -> {
                canvas.drawCircle(12f, 12f, 4f, paint)
                val rays = Path()
                for (i in 0 until 8) {
                    val angle = Math.toRadians(i * 45.0)
                    val cos = kotlin.math.cos(angle).toFloat()
                    val sin = kotlin.math.sin(angle).toFloat()
                    rays.moveTo(12f + 6.5f * cos, 12f + 6.5f * sin)
                    rays.lineTo(12f + 9f * cos, 12f + 9f * sin)
                }
                canvas.drawPath(rays, paint)
            }
            Kind.MOON -> {
                // Sabit: busur luar lingkaran penuh + busur dalam cekung.
                val moon = Path().apply {
                    moveTo(21f, 12.79f)
                    arcTo(RectF(3f, 3f, 21f, 21f), 5f, 260f)
                    arcTo(RectF(10f, 0f, 24f, 14f), 214.7f, -159.4f)
                    close()
                }
                canvas.drawPath(moon, paint)
            }
            Kind.PHONE -> {
                canvas.drawRoundRect(RectF(7f, 2.5f, 17f, 21.5f), 2.5f, 2.5f, paint)
                canvas.drawLine(10.5f, 18.5f, 13.5f, 18.5f, paint)
            }
            Kind.WIFI_OFF -> {
                canvas.drawArc(RectF(3f, 9f, 21f, 27f), 225f, 90f, false, paint)
                canvas.drawArc(RectF(6.5f, 12.5f, 17.5f, 23.5f), 225f, 90f, false, paint)
                canvas.drawCircle(12f, 18f, 1.4f, fillPaint)
                canvas.drawLine(4f, 4f, 20f, 20f, paint)
            }
            Kind.LOCK -> {
                canvas.drawRoundRect(RectF(5f, 11f, 19f, 21f), 2f, 2f, paint)
                canvas.drawArc(RectF(8f, 4f, 16f, 14f), 180f, 180f, false, paint)
                canvas.drawLine(12f, 15f, 12f, 17.5f, paint)
            }
            Kind.SHIELD_CHECK -> {
                val shield = Path().apply {
                    moveTo(12f, 3f)
                    lineTo(19f, 5.5f)
                    lineTo(19f, 11f)
                    cubicTo(19f, 16f, 16f, 19.5f, 12f, 21f)
                    cubicTo(8f, 19.5f, 5f, 16f, 5f, 11f)
                    lineTo(5f, 5.5f)
                    close()
                }
                canvas.drawPath(shield, paint)
                val check = Path().apply {
                    moveTo(8.8f, 11.8f)
                    lineTo(11f, 14f)
                    lineTo(15.4f, 9.6f)
                }
                canvas.drawPath(check, paint)
            }
            Kind.REFRESH -> {
                canvas.drawArc(RectF(4f, 4f, 20f, 20f), 40f, 300f, false, paint)
                val head = Path().apply {
                    moveTo(19.5f, 4.5f)
                    lineTo(19.5f, 9.5f)
                    lineTo(14.5f, 9.5f)
                }
                canvas.drawPath(head, paint)
            }
            Kind.ALERT -> {
                val triangle = Path().apply {
                    moveTo(12f, 4f)
                    lineTo(21f, 20f)
                    lineTo(3f, 20f)
                    close()
                }
                canvas.drawPath(triangle, paint)
                canvas.drawLine(12f, 10f, 12f, 14.5f, paint)
                canvas.drawCircle(12f, 17.3f, 1.2f, fillPaint)
            }
            Kind.CHECK -> {
                val check = Path().apply {
                    moveTo(4.5f, 12.5f)
                    lineTo(9.5f, 17.5f)
                    lineTo(19.5f, 6.5f)
                }
                canvas.drawPath(check, paint)
            }
            Kind.GLOBE -> {
                canvas.drawCircle(12f, 12f, 8.5f, paint)
                canvas.drawOval(RectF(8.5f, 3.5f, 15.5f, 20.5f), paint)
                canvas.drawLine(3.5f, 12f, 20.5f, 12f, paint)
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
            Kind.CHEVRON_LEFT -> {
                val chevron = Path().apply {
                    moveTo(14.5f, 5f)
                    lineTo(8f, 12f)
                    lineTo(14.5f, 19f)
                }
                canvas.drawPath(chevron, paint)
            }
        }
        canvas.restore()
    }
}
