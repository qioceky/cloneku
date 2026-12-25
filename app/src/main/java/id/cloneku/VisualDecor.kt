package id.cloneku

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.view.animation.PathInterpolator

/**
 * Dekorasi visual bersama CloneKu: latar header halus, tile berwarna khas
 * layanan, chip, dan section header berikon.
 *
 * Semua warna dibaca dari token runtime [GlassUi] saat view dibangun, jadi
 * tema Terang/Gelap/Sistem ikut otomatis. Dekorasi digambar Canvas/drawable
 * statis yang murah (blob radial redup + pola titik), tanpa blur berlapis,
 * tanpa animasi berulang. Komponen di sini murni tampilan dan boleh dipakai
 * layar mana pun; tidak membaca Store dan tidak menyimpan state.
 */
object VisualDecor {

    /** True bila token runtime [GlassUi] sedang palet gelap. */
    fun isDark(): Boolean {
        val bg = GlassUi.BG
        val luminance = 0.299 * Color.red(bg) + 0.587 * Color.green(bg) + 0.114 * Color.blue(bg)
        return luminance < 128.0
    }

    /**
     * Tinta teks sekunder yang aman di dua tema. Token [GlassUi.SUB] terang
     * cukup kontras, tetapi beberapa permukaan lama memakai abu hardcode
     * terang yang jeblok di tema gelap — pakai fungsi ini, bukan konstanta.
     */
    fun mutedInk(): Int =
        if (isDark()) Color.parseColor("#B6BDD1") else Color.parseColor("#5F6779")

    /** Warna yang sama dengan alpha baru (0–255). */
    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    /** Campur dua warna; [fraction] 0 = [from], 1 = [to]. */
    fun blend(from: Int, to: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        fun channel(a: Int, b: Int): Int = (a + (b - a) * f).toInt().coerceIn(0, 255)
        return Color.rgb(
            channel(Color.red(from), Color.red(to)),
            channel(Color.green(from), Color.green(to)),
            channel(Color.blue(from), Color.blue(to))
        )
    }

    // ---------------------------------------------------------- palet layanan

    /**
     * Warna khas satu layanan untuk tile/avatar/aksen.
     *
     * @param tileBg latar tile lembut (keadaan biasa)
     * @param tileInk ikon/teks di atas [tileBg]
     * @param solid warna jenuh untuk keadaan aktif/tombol utama layanan;
     *   dipilih cukup gelap agar teks putih di atasnya terbaca
     * @param accent garis aksen/bar kapasitas (boleh lebih terang dari [solid])
     */
    data class ServicePalette(
        val tileBg: Int,
        val tileInk: Int,
        val solid: Int,
        val accent: Int
    ) {
        /** Ujung gradasi avatar/tile: [tileBg] digeser ke arah [solid]. */
        val tileBgDeep: Int get() = blend(tileBg, solid, 0.22f)

        /** Ujung gradasi permukaan solid: sedikit lebih terang dari [solid]. */
        val solidLight: Int get() = blend(solid, Color.WHITE, 0.16f)
    }

    /**
     * Palet per layanan bawaan + kustom (teal). Varian gelap memakai tint
     * dalam + tinta pastel sekeluarga agar ikon tetap terbaca; warna solid
     * dipertahankan sama di dua tema supaya identitas layanan stabil.
     */
    fun servicePalette(serviceId: String): ServicePalette {
        val dark = isDark()
        fun hex(light: String, darkHex: String): Int =
            Color.parseColor(if (dark) darkHex else light)
        return when (serviceId) {
            "instagram" -> ServicePalette(
                tileBg = hex("#FDECEF", "#3F1D2B"),
                tileInk = hex("#BE185D", "#F9A8D4"),
                solid = Color.parseColor("#C2185B"),
                accent = Color.parseColor("#E1306C")
            )
            "facebook" -> ServicePalette(
                tileBg = hex("#E7F0FE", "#16283F"),
                tileInk = hex("#0B5ED7", "#93C5FD"),
                solid = Color.parseColor("#1668D8"),
                accent = Color.parseColor("#1877F2")
            )
            "tiktok" -> ServicePalette(
                // Gelap + teal: tile hampir hitam, ikon teal terang.
                tileBg = hex("#111827", "#1F2937"),
                tileInk = Color.parseColor("#5EEAD4"),
                solid = Color.parseColor("#111827"),
                accent = Color.parseColor("#14B8A6")
            )
            "youtube" -> ServicePalette(
                tileBg = hex("#FDECEC", "#3F1D1D"),
                tileInk = hex("#B91C1C", "#FCA5A5"),
                solid = Color.parseColor("#C81E1E"),
                accent = Color.parseColor("#E02424")
            )
            "x" -> ServicePalette(
                tileBg = hex("#ECEEF2", "#2A3142"),
                tileInk = hex("#111827", "#F3F4F6"),
                solid = hex("#111827", "#374151"),
                accent = hex("#111827", "#9CA3AF")
            )
            "threads" -> ServicePalette(
                tileBg = hex("#EEF1F6", "#232936"),
                tileInk = hex("#334155", "#CBD5E1"),
                solid = Color.parseColor("#1E293B"),
                accent = hex("#475569", "#94A3B8")
            )
            "muse" -> ServicePalette(
                tileBg = GlassUi.TILE_BG,
                tileInk = GlassUi.TILE_INK,
                solid = GlassUi.ACCENT,
                accent = GlassUi.ACCENT
            )
            else -> ServicePalette(
                // Layanan kustom: teal.
                tileBg = hex("#E6F4F1", "#123B38"),
                tileInk = hex("#0F766E", "#5EEAD4"),
                solid = Color.parseColor("#0F766E"),
                accent = Color.parseColor("#14B8A6")
            )
        }
    }

    // ------------------------------------------------------------- permukaan

    /** Gradasi diagonal halus dua warna untuk tile/avatar/tombol. */
    fun gradientDrawable(
        context: Context,
        start: Int,
        end: Int,
        radiusDp: Int,
        strokeColor: Int? = null
    ): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(start, end)
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = GlassUi.dp(context, radiusDp).toFloat()
        if (strokeColor != null) setStroke(GlassUi.dp(context, 1), strokeColor)
    }

    /** Ripple lembut terpotong mengikuti radius permukaan di bawahnya. */
    fun ripple(
        context: Context,
        radiusDp: Int,
        base: Drawable?,
        rippleColor: Int = withAlpha(GlassUi.ACCENT, 38)
    ): Drawable {
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = GlassUi.dp(context, radiusDp).toFloat()
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), base, mask)
    }

    /**
     * Tile ikon layanan berwarna khas. Keadaan [expanded]/aktif memakai
     * gradasi solid + ikon putih; keadaan biasa tint lembut + ikon berwarna
     * layanan. Dekoratif untuk pembaca layar (label ada di teks sebelahnya).
     */
    fun serviceTile(
        context: Context,
        service: ServiceDef,
        sizeDp: Int = 50,
        radiusDp: Int = 15,
        glyphSizeSp: Float = 21f,
        expanded: Boolean = false
    ): TextView {
        val palette = servicePalette(service.id)
        val (glyph, isBrands) = Fa.serviceIcon(service.id)
        return faIcon(
            context, glyph, glyphSizeSp,
            if (expanded) Color.WHITE else palette.tileInk,
            brandsFont = isBrands
        ).apply {
            background = if (expanded) {
                gradientDrawable(context, palette.solidLight, palette.solid, radiusDp)
            } else {
                gradientDrawable(
                    context, palette.tileBg, palette.tileBgDeep, radiusDp,
                    strokeColor = withAlpha(palette.accent, if (isDark()) 90 else 56)
                )
            }
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, sizeDp), GlassUi.dp(context, sizeDp)
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    /**
     * Bar kapasitas berkarakter: rel tint lembut setinggi 6dp, isi gradasi
     * warna layanan; [full] mengganti isi jadi amber peringatan. Lebar isi
     * memakai bobot layout, jadi tidak perlu mengukur piksel.
     */
    fun capacityBar(
        context: Context,
        fraction: Float,
        palette: ServicePalette,
        full: Boolean = false
    ): View {
        val f = fraction.coerceIn(0f, 1f)
        val track = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassUi.dp(context, 999).toFloat()
                setColor(withAlpha(palette.accent, if (isDark()) 52 else 34))
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val height = GlassUi.dp(context, 6)
        if (f > 0f) {
            val fillStart = if (full) GlassUi.STAR else palette.accent
            val fillEnd = if (full) blend(GlassUi.STAR, Color.WHITE, 0.18f) else palette.solid
            track.addView(View(context).apply {
                background = gradientDrawable(context, fillStart, fillEnd, 999)
                // Isi sangat kecil tetap terlihat sebagai titik awal.
                layoutParams = LinearLayout.LayoutParams(0, height, f.coerceAtLeast(0.04f))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
        }
        if (f < 1f) {
            track.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, height, (1f - f).coerceAtLeast(0.001f))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
        }
        return track
    }

    // ------------------------------------------------------------------ chip

    /**
     * Pegangan chip ikon + label yang gayanya bisa diperbarui di tempat
     * (mis. chip proxy header) tanpa membangun ulang view.
     */
    class ChipHandle internal constructor(
        val view: LinearLayout,
        private val icon: TextView,
        private val label: TextView,
        private val dot: View
    ) {
        /** Perbarui label + gaya aktif (gradasi aksen + titik hidup). */
        fun setState(text: String, active: Boolean) {
            val ctx = view.context
            label.text = text
            val fg = if (active) GlassUi.ACCENT_INK else GlassUi.INK
            icon.setTextColor(fg)
            label.setTextColor(fg)
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(
                    if (active) Color.parseColor("#4ADE80")
                    else withAlpha(mutedInk(), 160)
                )
            }
            view.background = ripple(
                ctx, 999,
                if (active) {
                    gradientDrawable(
                        ctx,
                        blend(GlassUi.ACCENT, Color.WHITE, 0.14f),
                        GlassUi.ACCENT,
                        999
                    )
                } else {
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = GlassUi.dp(ctx, 999).toFloat()
                        setColor(GlassUi.CARD)
                        setStroke(GlassUi.dp(ctx, 1), GlassUi.BORDER)
                    }
                },
                rippleColor = if (active) Color.argb(64, 255, 255, 255)
                else withAlpha(GlassUi.ACCENT, 36)
            )
        }
    }

    /**
     * Chip pill ikon + titik status + label, target sentuh >= 48dp bila
     * [onClick] diisi. Label satu baris elipsis agar aman di 320dp.
     */
    fun chip(
        context: Context,
        glyph: String,
        label: String,
        active: Boolean = false,
        onClick: (() -> Unit)? = null
    ): ChipHandle {
        val icon = faIcon(context, glyph, 13f, GlassUi.INK).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val dot = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 7), GlassUi.dp(context, 7)
            ).apply { setMargins(GlassUi.dp(context, 7), 0, 0, 0) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val text = TextView(context).apply {
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            // WRAP_CONTENT (bukan bobot): chip sendiri selebar isinya, dan
            // elipsis tetap bekerja karena induk membatasi lebar maksimum.
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(GlassUi.dp(context, 7), 0, 0, 0) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val row = GlassUi.row(context).apply {
            minimumHeight = GlassUi.dp(context, 48)
            setPadding(
                GlassUi.dp(context, 14), GlassUi.dp(context, 8),
                GlassUi.dp(context, 14), GlassUi.dp(context, 8)
            )
            if (onClick != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
                pressScale(this)
            }
            addView(icon)
            addView(dot)
            addView(text)
        }
        return ChipHandle(row, icon, text, dot).also { it.setState(label, active) }
    }

    // --------------------------------------------------------- section header

    /**
     * Kepala bagian berikon: tile kecil berwarna aksen, judul tebal,
     * subjudul opsional, dan chip hitungan opsional di kanan. Judul dan
     * subjudul satu baris elipsis; chip tidak mendesak judul sampai hilang
     * karena judul berbobot dan chip lebar secukupnya.
     */
    fun sectionHeader(
        context: Context,
        glyph: String,
        title: String,
        subtitle: String? = null,
        trailingLabel: String? = null,
        brandsFont: Boolean = false
    ): View {
        val row = GlassUi.row(context).apply { layoutParams = GlassUi.matchWrap() }
        row.addView(
            faIcon(context, glyph, 15f, GlassUi.TILE_INK, brandsFont = brandsFont).apply {
                background = gradientDrawable(
                    context, GlassUi.TILE_BG,
                    blend(GlassUi.TILE_BG, GlassUi.ACCENT, 0.18f), 11,
                    strokeColor = withAlpha(GlassUi.ACCENT, if (isDark()) 90 else 48)
                )
                layoutParams = LinearLayout.LayoutParams(
                    GlassUi.dp(context, 36), GlassUi.dp(context, 36)
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        )
        val col = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
            setPadding(GlassUi.dp(context, 11), 0, GlassUi.dp(context, 8), 0)
        }
        col.addView(GlassUi.text(context, title, 16f, bold = true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (subtitle != null) {
            col.addView(
                GlassUi.text(context, subtitle, 12.5f, bold = false, color = mutedInk()).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    GlassUi.margins(this, 0, GlassUi.dp(context, 2), 0, 0)
                }
            )
        }
        row.addView(col)
        if (trailingLabel != null) {
            row.addView(
                GlassUi.text(context, trailingLabel, 12f, bold = true, color = GlassUi.TILE_INK)
                    .apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = GlassUi.dp(context, 999).toFloat()
                            setColor(GlassUi.TILE_BG)
                        }
                        setPadding(
                            GlassUi.dp(context, 10), GlassUi.dp(context, 4),
                            GlassUi.dp(context, 10), GlassUi.dp(context, 4)
                        )
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }
            )
        }
        return row
    }

    // -------------------------------------------------------- latar dekoratif

    /**
     * Latar dekoratif halus untuk di belakang header/panel: dua blob radial
     * redup (aksen + teal netral) dan pola titik tipis di sudut kanan atas.
     * Digambar sekali per ukuran (statis, tanpa blur, tanpa animasi);
     * view ini memenuhi induknya dan tidak menangkap sentuhan.
     *
     * Pasang sebagai anak pertama FrameLayout, konten sesudahnya. Bila
     * induk membulatkan sudut, beri induk clipToOutline agar blob terpotong
     * mengikuti radius.
     */
    fun decorView(context: Context, dots: Boolean = true): View =
        DecorView(context, dots).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    private class DecorView(context: Context, private val dots: Boolean) : View(context) {

        /**
         * Dekorasi tidak boleh menentukan ukuran induk. Tanpa ini, anak
         * MATCH_PARENT di dalam FrameLayout WRAP_CONTENT (panel header
         * Beranda) diukur sebesar ruang yang tersedia, panel memanjang
         * memenuhi layar, dan statistik/pencarian/daftar/navbar terdorong
         * keluar layar (bug v1.4.0 dari screenshot pengguna). Ukuran ukur
         * nol membuat tinggi panel ditentukan kontennya; saat layout,
         * FrameLayout tetap merentangkan anak MATCH_PARENT ini memenuhi
         * panel, jadi blob/titik tetap tergambar penuh.
         */
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            setMeasuredDimension(0, 0)
        }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dark = isDark()
        private val accentBlob = withAlpha(GlassUi.ACCENT, if (dark) 54 else 34)
        private val tealBlob = withAlpha(
            Color.parseColor("#14B8A6"), if (dark) 40 else 26
        )
        private val dotColor = withAlpha(GlassUi.ACCENT, if (dark) 66 else 44)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            // Blob aksen kanan atas, blob teal kiri bawah: gradasi radial
            // ke transparan memberi tepi lembut tanpa blur sungguhan.
            blob(canvas, w * 0.92f, -h * 0.25f, w * 0.62f, accentBlob)
            blob(canvas, -w * 0.08f, h * 1.05f, w * 0.52f, tealBlob)

            if (dots) {
                paint.shader = null
                paint.color = dotColor
                val step = GlassUi.dp(context, 14).toFloat()
                val radius = GlassUi.dp(context, 1).toFloat().coerceAtLeast(1.2f)
                val startX = w - step * 5.5f
                var rowIndex = 0
                var y = step * 0.9f
                while (y < h * 0.72f && rowIndex < 4) {
                    var x = startX + if (rowIndex % 2 == 0) 0f else step / 2f
                    while (x < w - step * 0.4f) {
                        canvas.drawCircle(x, y, radius, paint)
                        x += step
                    }
                    y += step
                    rowIndex++
                }
            }
        }

        private fun blob(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
            if (radius <= 0f) return
            paint.shader = RadialGradient(
                cx, cy, radius,
                color, Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, paint)
            paint.shader = null
        }
    }

    /**
     * Ilustrasi empty state: ikon besar dalam tile gradasi, dikelilingi
     * cincin lembut. Murni dekoratif; teks penjelasan ada di bawahnya.
     */
    fun emptyArt(
        context: Context,
        glyph: String,
        brandsFont: Boolean = false,
        serviceId: String? = null
    ): View {
        val palette = serviceId?.let { servicePalette(it) }
        val tileBg = palette?.tileBg ?: GlassUi.TILE_BG
        val tileDeep = palette?.tileBgDeep
            ?: blend(GlassUi.TILE_BG, GlassUi.ACCENT, 0.20f)
        val ink = palette?.tileInk ?: GlassUi.TILE_INK
        val frame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 84), GlassUi.dp(context, 84)
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        frame.addView(View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(withAlpha(tileDeep, if (isDark()) 110 else 90))
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        frame.addView(
            faIcon(context, glyph, 26f, ink, brandsFont = brandsFont).apply {
                background = gradientDrawable(
                    context, tileBg, tileDeep, 18,
                    strokeColor = withAlpha(ink, if (isDark()) 110 else 64)
                )
                layoutParams = FrameLayout.LayoutParams(
                    GlassUi.dp(context, 60), GlassUi.dp(context, 60),
                    Gravity.CENTER
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        )
        return frame
    }

    // ----------------------------------------------------------------- gerak

    private val EASE_OUT = PathInterpolator(0.23f, 1f, 0.32f, 1f)

    /** True bila pengguna mematikan animasi di pengaturan sistem. */
    fun isReducedMotion(context: Context): Boolean =
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)

    /**
     * Umpan balik tekan hemat: skala ringan saat disentuh, kembali saat
     * lepas (140 ms ease-out). Listener mengembalikan false agar klik dan
     * aksesibilitas tetap jalan; dilewati bila animasi sistem dimatikan.
     * Jangan pasang dua kali pada view yang sama.
     */
    fun pressScale(view: View, pressedScale: Float = 0.98f) {
        view.setOnTouchListener { v, event ->
            if (!isReducedMotion(v.context)) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> v.animate()
                        .scaleX(pressedScale).scaleY(pressedScale)
                        .setDuration(140L).setInterpolator(EASE_OUT).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate()
                        .scaleX(1f).scaleY(1f)
                        .setDuration(140L).setInterpolator(EASE_OUT).start()
                }
            }
            false
        }
    }
}
