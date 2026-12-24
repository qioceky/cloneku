package id.cloneku

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Design system premium CloneKu v1.3.0 — evolusi Modern Minimal Soft
 * (pilihan user: latar #F3F6FB, kartu putih radius 20, aksen indigo #4F46E5).
 *
 * Prinsip: hierarki jelas, ruang lega, aksen hemat (indigo hanya untuk aksi
 * utama + status aktif), state lengkap (pressed/ripple, fokus, disabled,
 * kosong, memuat, galat), target sentuh >= 48dp. Tanpa Liquid Glass dan
 * tanpa gradasi dekoratif.
 *
 * Warna TIDAK disalin ke sini: setiap helper membaca token GlassUi saat
 * runtime, jadi tema gelap (lane 6) otomatis ikut tanpa mengubah file ini.
 * File ini hanya menambah token non-warna (spacing, radius, elevasi,
 * tipografi) dan komponen; GlassUi tetap sumber kebenaran warna.
 */
object PremiumUi {

    // ---------- Token spacing (skala 4dp) ----------
    object Space {
        const val XS = 4
        const val SM = 8
        const val MD = 12
        const val LG = 16
        const val XL = 20
        const val XXL = 24
        const val SECTION = 32

        /** Padding tepi layar. */
        const val SCREEN = 20

        /** Jarak antar-kartu dalam daftar. */
        const val CARD_GAP = 12

        /** Padding dalam kartu. */
        const val CARD_PAD = 16
    }

    // ---------- Token radius ----------
    object Radius {
        /** Kartu utama (layanan, akun, stat). */
        const val CARD = 20

        /** Tile ikon/logo squircle. */
        const val TILE = 14

        /** Tombol utama/sekunder: membulat tegas, bukan pill penuh. */
        const val BUTTON = 16

        /** Kolom input. */
        const val INPUT = 14

        /** Permukaan dialog. */
        const val DIALOG = 24

        /** Chip, tab, badge: pill penuh hanya untuk elemen kecil. */
        const val PILL = 999
    }

    // ---------- Token elevasi (dp) ----------
    object Elevation {
        /** Permukaan datar: cukup border 1dp, tanpa bayangan. */
        const val FLAT = 0f

        /** Kartu: bayangan sangat tipis + border (bukan 2dp seperti v1.2.0). */
        const val CARD = 1f

        /** Elemen melayang di atas konten (search, bar bawah). */
        const val FLOATING = 3f

        const val DIALOG = 8f
    }

    // ---------- Token tipografi (sp) ----------
    object Type {
        const val DISPLAY = 26f   // judul layar (nama aplikasi)
        const val TITLE = 20f     // judul dialog / bagian besar
        const val HEADLINE = 17f  // nama layanan pada kartu
        const val BODY = 15f      // teks utama, label tombol
        const val BODY_SMALL = 14f
        const val LABEL = 13f     // label pendukung, aksi teks
        const val CAPTION = 12f   // metadata (status sesi, hitungan)

        /** Jarak baris teks multi-baris (pesan kosong/dialog). */
        const val LINE_SPACING = 1.35f
    }

    /** Target sentuh minimum Android. */
    const val TOUCH_MIN_DP = 48

    /** Tinggi minimum tombol utama. */
    const val BUTTON_MIN_HEIGHT_DP = 52

    // ---------- Util dasar ----------

    fun dp(context: Context, value: Int): Int = GlassUi.dp(context, value)

    fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density).toInt()

    /** Warna yang sama dengan alpha baru (0–255). */
    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    /** Teks dengan gaya token; warna default dibaca dari GlassUi saat runtime. */
    fun text(
        context: Context,
        value: String,
        sizeSp: Float = Type.BODY,
        bold: Boolean = false,
        color: Int = GlassUi.INK
    ): TextView = TextView(context).apply {
        text = value
        textSize = sizeSp
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, Type.LINE_SPACING)
    }

    /** Paksa ukuran minimum 48dp agar target sentuh memenuhi pedoman. */
    fun ensureTouchTarget(view: View, minDp: Int = TOUCH_MIN_DP): View = view.apply {
        val min = dp(context, minDp)
        if (minimumWidth < min) minimumWidth = min
        if (minimumHeight < min) minimumHeight = min
    }

    // ---------- Permukaan & state sentuh ----------

    /** Latar kartu premium: permukaan GlassUi.CARD + border tipis. */
    fun cardSurface(context: Context, radiusDp: Int = Radius.CARD): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(GlassUi.CARD)
            setStroke(dp(context, 1), GlassUi.BORDER)
        }

    /** Terapkan permukaan kartu + elevasi token ke sebuah view. */
    fun applyCard(view: View, radiusDp: Int = Radius.CARD, elevationDp: Float = Elevation.CARD) {
        view.background = cardSurface(view.context, radiusDp)
        view.elevation = dp(view.context, elevationDp).toFloat()
    }

    private fun roundedMask(context: Context, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(Color.WHITE)
        }

    /**
     * Bungkus latar [base] dengan ripple terpotong mengikuti radius sudut.
     * Inilah state pressed yang hilang di v1.2.0 (semua elemen klik datar).
     */
    fun pressableBackground(
        context: Context,
        base: Drawable?,
        radiusDp: Int,
        rippleColor: Int = withAlpha(GlassUi.ACCENT, 36)
    ): RippleDrawable = RippleDrawable(
        ColorStateList.valueOf(rippleColor),
        base,
        roundedMask(context, radiusDp)
    )

    /**
     * Jadikan view terasa bisa ditekan: ripple + fokus keyboard + target 48dp.
     * [base] adalah latar normalnya (kartu, pill, tombol aksen, dst).
     */
    fun makePressable(
        view: View,
        base: Drawable?,
        radiusDp: Int,
        rippleColor: Int = withAlpha(GlassUi.ACCENT, 36),
        minTouchDp: Int = TOUCH_MIN_DP
    ): View = view.apply {
        background = pressableBackground(context, base, radiusDp, rippleColor)
        isClickable = true
        isFocusable = true
        ensureTouchTarget(this, minTouchDp)
    }

    /**
     * Umpan balik tekan halus untuk kartu besar: skala 0,99 saat disentuh.
     * Hanya transform, tidak mengubah layout. Pasang bersama ripple bila perlu.
     */
    fun attachPressScale(view: View, pressedScale: Float = 0.99f) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(pressedScale).scaleY(pressedScale).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            }
            false // jangan konsumsi: klik & ripple tetap jalan
        }
    }

    /** State nonaktif yang terbaca: redup + tidak bisa ditekan. */
    fun setEnabledState(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        view.isClickable = enabled
        view.alpha = if (enabled) 1f else 0.45f
    }

    // ---------- Tombol ----------

    /**
     * Tombol utama: satu-satunya pemakai indigo penuh di sebuah permukaan.
     * Radius 16 (bukan pill), tinggi >= 52dp, ripple putih lembut.
     */
    fun primaryButton(
        context: Context,
        label: String,
        glyph: String? = null,
        onClick: (() -> Unit)? = null
    ): LinearLayout = buttonRow(context, label, glyph, dark = true, onClick)

    /** Tombol sekunder: permukaan kartu + border, teks tinta. */
    fun secondaryButton(
        context: Context,
        label: String,
        glyph: String? = null,
        onClick: (() -> Unit)? = null
    ): LinearLayout = buttonRow(context, label, glyph, dark = false, onClick)

    private fun buttonRow(
        context: Context,
        label: String,
        glyph: String?,
        dark: Boolean,
        onClick: (() -> Unit)?
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, Radius.BUTTON).toFloat()
            if (dark) {
                setColor(GlassUi.ACCENT)
            } else {
                setColor(GlassUi.CARD)
                setStroke(dp(context, 1), GlassUi.BORDER)
            }
        }
        val fg = if (dark) GlassUi.ACCENT_INK else GlassUi.INK
        makePressable(
            this, base, Radius.BUTTON,
            rippleColor = if (dark) withAlpha(Color.WHITE, 56) else withAlpha(GlassUi.ACCENT, 36)
        )
        minimumHeight = dp(context, BUTTON_MIN_HEIGHT_DP)
        setPadding(dp(context, Space.LG), dp(context, Space.MD),
            dp(context, Space.LG), dp(context, Space.MD))
        if (glyph != null) {
            addView(faIcon(context, glyph, 15f, fg))
        }
        addView(text(context, label, Type.BODY, bold = true, color = fg).apply {
            if (glyph != null) {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(context, Space.SM), 0, 0, 0) }
            }
        })
        if (onClick != null) setOnClickListener { onClick() }
    }

    /** Aksi teks hemat aksen (mis. "Lihat semua" di kepala bagian). */
    fun textButton(
        context: Context,
        label: String,
        color: Int = GlassUi.ACCENT,
        onClick: (() -> Unit)? = null
    ): TextView = text(context, label, Type.LABEL, bold = true, color = color).apply {
        gravity = Gravity.CENTER
        setPadding(dp(context, Space.MD), dp(context, Space.SM),
            dp(context, Space.MD), dp(context, Space.SM))
        makePressable(this, null, Radius.PILL)
        if (onClick != null) setOnClickListener { onClick() }
    }

    /**
     * Tombol ikon saja dengan target sentuh penuh 48dp dan label aksesibilitas
     * wajib — menggantikan pola padding kecil v1.2.0 (bintang ~29dp, + ~36dp).
     */
    fun iconTouchButton(
        context: Context,
        glyph: String,
        contentDescription: String,
        color: Int = GlassUi.INK,
        sizeSp: Float = 17f,
        brandsFont: Boolean = false,
        onClick: (() -> Unit)? = null
    ): FrameLayout = FrameLayout(context).apply {
        this.contentDescription = contentDescription
        makePressable(this, null, Radius.PILL)
        addView(faIcon(context, glyph, sizeSp, color, brandsFont).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        if (onClick != null) setOnClickListener { onClick() }
    }

    // ---------- Kepala bagian, chip, badge, divider ----------

    /**
     * Kepala bagian: judul sentence-case tebal + subjudul opsional + aksi teks
     * opsional di kanan. Ruang di atas lebih lega daripada di bawahnya.
     */
    fun sectionHeader(
        context: Context,
        title: String,
        subtitle: String? = null,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(context, Space.XL), 0, dp(context, Space.MD))
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        col.addView(text(context, title, Type.BODY, bold = true))
        if (subtitle != null) {
            col.addView(text(context, subtitle, Type.CAPTION, color = GlassUi.SUB).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(context, 2), 0, 0) }
            })
        }
        addView(col)
        if (actionLabel != null) addView(textButton(context, actionLabel, onClick = onAction))
    }

    enum class BadgeTone { NEUTRAL, ACCENT, FAVORITE, MUTED }

    /** Badge kecil pill; warna nada diturunkan dari token GlassUi saat runtime. */
    fun badge(context: Context, label: String, tone: BadgeTone = BadgeTone.NEUTRAL): TextView {
        val (bg, fg) = when (tone) {
            BadgeTone.NEUTRAL -> GlassUi.TILE_BG to GlassUi.INK
            BadgeTone.ACCENT -> GlassUi.TILE_BG to GlassUi.ACCENT
            BadgeTone.FAVORITE -> withAlpha(GlassUi.STAR, 38) to GlassUi.INK
            BadgeTone.MUTED -> withAlpha(GlassUi.BORDER, 140) to GlassUi.SUB
        }
        return badge(context, label, bg, fg)
    }

    /** Badge dengan warna eksplisit (untuk nada semantik dari token masa depan). */
    fun badge(context: Context, label: String, backgroundColor: Int, textColor: Int): TextView =
        text(context, label, Type.CAPTION, bold = true, color = textColor).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(context, Space.SM), dp(context, 3),
                dp(context, Space.SM), dp(context, 3))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(context, Radius.PILL).toFloat()
                setColor(backgroundColor)
            }
        }

    /**
     * Chip statistik ringkas: nilai tebal + label redup dalam satu pill.
     * Bila [onClick] diisi, chip menjadi tombol bertarget 48dp.
     */
    fun statChip(
        context: Context,
        value: String,
        label: String,
        glyph: String? = null,
        active: Boolean = false,
        onClick: (() -> Unit)? = null
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, Radius.PILL).toFloat()
            if (active) {
                setColor(GlassUi.ACCENT)
            } else {
                setColor(GlassUi.CARD)
                setStroke(dp(context, 1), GlassUi.BORDER)
            }
        }
        val valueColor = if (active) GlassUi.ACCENT_INK else GlassUi.INK
        val labelColor = if (active) withAlpha(GlassUi.ACCENT_INK, 204) else GlassUi.SUB
        setPadding(dp(context, Space.MD), dp(context, Space.SM),
            dp(context, Space.MD), dp(context, Space.SM))
        if (glyph != null) {
            addView(faIcon(context, glyph, 13f, valueColor))
        }
        addView(text(context, value, Type.LABEL, bold = true, color = valueColor).apply {
            if (glyph != null) {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(context, 6), 0, 0, 0) }
            }
        })
        addView(text(context, label, Type.LABEL, color = labelColor).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(context, Space.XS), 0, 0, 0) }
        })
        if (onClick != null) {
            makePressable(
                this, base, Radius.PILL,
                rippleColor = if (active) withAlpha(Color.WHITE, 56)
                else withAlpha(GlassUi.ACCENT, 36)
            )
            setOnClickListener { onClick() }
        } else {
            background = base
        }
    }

    /**
     * Kartu statistik: ikon tile kecil, nilai, label. Untuk ringkasan jumlah
     * (total akun, sesi tersimpan) — bukan hiasan; pakai seperlunya.
     */
    fun statCard(
        context: Context,
        value: String,
        label: String,
        glyph: String? = null,
        onClick: (() -> Unit)? = null
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(context, Space.CARD_PAD), dp(context, Space.CARD_PAD),
            dp(context, Space.CARD_PAD), dp(context, Space.CARD_PAD))
        if (glyph != null) {
            addView(avatarTile(context, glyph, sizeDp = 40, iconSizeSp = 17f))
        }
        addView(text(context, value, Type.TITLE, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(context, Space.SM), 0, 0) }
        })
        addView(text(context, label, Type.CAPTION, color = GlassUi.SUB))
        if (onClick != null) {
            makePressable(this, cardSurface(context), Radius.CARD)
            elevation = dp(context, Elevation.CARD).toFloat()
            setOnClickListener { onClick() }
        } else {
            applyCard(this)
        }
    }

    /** Garis pemisah 1dp warna border; [insetStartDp] untuk sejajar teks baris. */
    fun divider(context: Context, insetStartDp: Int = 0): View = View(context).apply {
        setBackgroundColor(GlassUi.BORDER)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1)
        ).apply { setMargins(dp(context, insetStartDp), 0, 0, 0) }
    }

    /**
     * Bilah kapasitas tipis (mis. 12/100 akun): rel redup + isian aksen.
     * Warna dibaca saat digambar, jadi ikut tema aktif.
     */
    fun capacityBar(context: Context, fraction: Float): CapacityBarView =
        CapacityBarView(context).apply {
            setFraction(fraction)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 6)
            )
            contentDescription = "Kapasitas ${(fraction.coerceIn(0f, 1f) * 100).toInt()} persen"
        }

    class CapacityBarView(context: Context) : View(context) {
        private var fraction: Float = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()

        fun setFraction(value: Float) {
            fraction = value.coerceIn(0f, 1f)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val radius = height / 2f
            paint.color = GlassUi.TILE_BG
            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawRoundRect(rect, radius, radius, paint)
            if (fraction > 0f) {
                paint.color = GlassUi.ACCENT
                val fillWidth = maxOf(height.toFloat(), width * fraction)
                rect.set(0f, 0f, fillWidth, height.toFloat())
                canvas.drawRoundRect(rect, radius, radius, paint)
            }
        }
    }

    // ---------- Tile ikon ----------

    /** Tile squircle berisi satu glif FA, rata tengah. */
    fun avatarTile(
        context: Context,
        glyph: String,
        sizeDp: Int = TOUCH_MIN_DP,
        iconSizeSp: Float = 21f,
        brandsFont: Boolean = false
    ): FrameLayout = FrameLayout(context).apply {
        background = GlassUi.tile(context, Radius.TILE)
        layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
        addView(faIcon(context, glyph, iconSizeSp, GlassUi.TILE_INK, brandsFont).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
    }

    // ---------- Keadaan kosong / memuat / galat ----------

    /**
     * Keadaan kosong generik yang mengarahkan, bukan sekadar memberi tahu:
     * ikon dalam tile, judul, penjelasan singkat, dan aksi opsional.
     * Pakai juga untuk hasil pencarian kosong (aksi: hapus pencarian).
     */
    fun emptyState(
        context: Context,
        glyph: String,
        title: String,
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(context, Space.XXL), dp(context, Space.SECTION),
            dp(context, Space.XXL), dp(context, Space.SECTION))
        addView(avatarTile(context, glyph, sizeDp = 64, iconSizeSp = 26f))
        addView(text(context, title, Type.HEADLINE, bold = true).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(context, Space.LG), 0, 0) }
        })
        addView(text(context, message, Type.BODY_SMALL, color = GlassUi.SUB).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(context, 6), 0, 0) }
        })
        if (actionLabel != null) {
            addView(primaryButton(context, actionLabel, onClick = onAction).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(context, Space.XL), 0, 0) }
            })
        }
    }

    /** Baris memuat: spinner beraksen indigo + keterangan. */
    fun loadingRow(context: Context, message: String): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(context, Space.LG), dp(context, Space.XXL),
                dp(context, Space.LG), dp(context, Space.XXL))
            addView(ProgressBar(context).apply {
                indeterminateTintList = ColorStateList.valueOf(GlassUi.ACCENT)
                layoutParams = LinearLayout.LayoutParams(dp(context, 22), dp(context, 22))
            })
            addView(text(context, message, Type.BODY_SMALL, color = GlassUi.SUB).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(context, Space.MD), 0, 0, 0) }
            })
        }

    /** Bilah progres horizontal beraksen indigo untuk chrome WebView. */
    fun progressBar(context: Context): ProgressBar =
        ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(GlassUi.ACCENT)
            progressBackgroundTintList = ColorStateList.valueOf(GlassUi.TILE_BG)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 3)
            )
        }

    // ---------- Input & dialog ----------

    /** Latar kolom input; border menebal beraksen saat fokus. */
    fun inputSurface(context: Context, focused: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, Radius.INPUT).toFloat()
            setColor(GlassUi.BG)
            if (focused) setStroke(dp(context, 2), GlassUi.ACCENT)
            else setStroke(dp(context, 1), GlassUi.BORDER)
        }

    /** Gaya kolom input premium + state fokus. Kembalikan EditText yang sama. */
    fun styleInput(input: EditText): EditText = input.apply {
        val ctx = context
        textSize = Type.BODY
        setTextColor(GlassUi.INK)
        setHintTextColor(withAlpha(GlassUi.SUB, 204))
        background = inputSurface(ctx, isFocused)
        minimumHeight = dp(ctx, BUTTON_MIN_HEIGHT_DP)
        setPadding(dp(ctx, Space.LG), dp(ctx, Space.MD),
            dp(ctx, Space.LG), dp(ctx, Space.MD))
        setOnFocusChangeListener { _, hasFocus ->
            background = inputSurface(ctx, hasFocus)
        }
    }

    /**
     * Kolom form berlabel: label selalu terlihat di atas input
     * (placeholder saja hilang begitu pengguna mengetik — anti-pola v1.2.0).
     */
    fun labeledField(
        context: Context,
        label: String,
        input: EditText,
        helperText: String? = null
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(text(context, label, Type.LABEL, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(context, 6)) }
        })
        styleInput(input)
        input.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        addView(input)
        if (helperText != null) {
            addView(text(context, helperText, Type.CAPTION, color = GlassUi.SUB).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(context, 6), 0, 0) }
            })
        }
    }

    /** Wadah isi dialog: padding lega, siap diisi labeledField dsb. */
    fun dialogContainer(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(context, Space.XL), dp(context, Space.SM),
            dp(context, Space.XL), dp(context, Space.SM))
    }

    /** Jarak antar-kolom form di dalam dialog. */
    fun fieldSpacer(context: Context): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(context, Space.LG)
        )
    }

    /**
     * Selaraskan dialog bawaan dengan design system sesudah `show()`:
     * permukaan kartu radius 24 dan tombol beraksen. Tombol positif destruktif
     * memakai tinta penuh (bukan indigo) sampai GlassUi punya token bahaya;
     * jangan samakan warna "Hapus" dengan "Simpan" seperti v1.2.0.
     */
    fun styleDialog(dialog: AlertDialog, destructivePositive: Boolean = false) {
        val context = dialog.context
        dialog.window?.setBackgroundDrawable(cardSurface(context, Radius.DIALOG))
        dialog.window?.setElevation(dp(context, Elevation.DIALOG).toFloat())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
            isAllCaps = false
            textSize = Type.BODY
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (destructivePositive) GlassUi.INK else GlassUi.ACCENT)
            ensureTouchTarget(this)
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply {
            isAllCaps = false
            textSize = Type.BODY
            setTextColor(GlassUi.SUB)
            ensureTouchTarget(this)
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.apply {
            isAllCaps = false
            textSize = Type.BODY
            setTextColor(GlassUi.SUB)
            ensureTouchTarget(this)
        }
    }

    /** Latar jendela transparan agar sudut dialog tidak menyisakan kotak. */
    fun transparentWindowBackground(): Drawable = ColorDrawable(Color.TRANSPARENT)
}
