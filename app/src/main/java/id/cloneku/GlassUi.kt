package id.cloneku

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Pembantu gaya Modern Minimal Soft (mockup C, dipilih user 2026-12-06):
 * latar biru-abu pucat, kartu putih sudut 20 + border tipis, satu aksen indigo.
 * Menggantikan gaya Liquid Glass v1.0.0–v1.1.0.
 *
 * Sejak v1.3.0 token di bawah adalah `var` runtime: [ThemeManager.apply]
 * mengisinya dengan palet Terang/Gelap SEBELUM UI dibangun, dan semua helper
 * di sini (serta pembaca token di Activity) membaca nilai runtime itu.
 * Nilai awal = palet terang, jadi tampilan tidak berubah bila apply belum
 * sempat dipanggil. Hanya diakses dari main thread.
 */
object GlassUi {

    var BG: Int = Color.parseColor("#F3F6FB")
        private set
    var CARD: Int = Color.WHITE
        private set
    var BORDER: Int = Color.parseColor("#E2E8F0")
        private set
    var INK: Int = Color.parseColor("#1F2430")
        private set
    var SUB: Int = Color.parseColor("#667085")
        private set
    var ACCENT: Int = Color.parseColor("#4F46E5")
        private set
    var ACCENT_INK: Int = Color.WHITE
        private set
    var TILE_BG: Int = Color.parseColor("#EEF2FF")
        private set
    var TILE_INK: Int = Color.parseColor("#4F46E5")
        private set
    var STAR: Int = Color.parseColor("#D97706")
        private set

    /**
     * Isi semua token dengan palet gelap/terang. Hanya dipanggil
     * [ThemeManager.apply]; jangan panggil langsung dari UI.
     *
     * Palet gelap premium: latar biru-abu sangat gelap (bukan hitam pekat),
     * kartu satu tingkat lebih terang + border halus sebagai pemisah utama
     * (bayangan elevation nyaris tak terlihat di latar gelap), indigo
     * diterangkan (#5A54E8) agar tombol aksen tetap hidup, dan TILE_INK
     * dipisah jadi indigo pucat (#A5B4FC) karena aksen jenuh tidak terbaca
     * sebagai teks/ikon kecil di atas tile gelap. Semua teks >= 4.5:1.
     * Palet terang = Modern Minimal Soft lama, hanya SUB digelapkan
     * (#7A8194 -> #667085, 3.89 -> 4.97:1 di kartu) dan STAR digelapkan
     * (#F59E0B -> #D97706, 2.15 -> 3.19:1) agar lolos kontras.
     */
    internal fun applyPalette(dark: Boolean) {
        if (dark) {
            BG = Color.parseColor("#12151D")
            CARD = Color.parseColor("#1D2230")
            BORDER = Color.parseColor("#2C3347")
            INK = Color.parseColor("#EDF0F7")
            SUB = Color.parseColor("#A3ABC0")
            ACCENT = Color.parseColor("#5A54E8")
            ACCENT_INK = Color.WHITE
            TILE_BG = Color.parseColor("#262B4A")
            TILE_INK = Color.parseColor("#A5B4FC")
            STAR = Color.parseColor("#FBBF24")
        } else {
            BG = Color.parseColor("#F3F6FB")
            CARD = Color.WHITE
            BORDER = Color.parseColor("#E2E8F0")
            INK = Color.parseColor("#1F2430")
            SUB = Color.parseColor("#667085")
            ACCENT = Color.parseColor("#4F46E5")
            ACCENT_INK = Color.WHITE
            TILE_BG = Color.parseColor("#EEF2FF")
            TILE_INK = Color.parseColor("#4F46E5")
            STAR = Color.parseColor("#D97706")
        }
    }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun appBackground(): Drawable = ColorDrawable(BG)

    fun card(context: Context, radiusDp: Int = 20): Drawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(CARD)
            setStroke(dp(context, 1), BORDER)
        }

    /** Tile squircle untuk ikon layanan/logo (radius sedang, bukan pill penuh). */
    fun tile(context: Context, radiusDp: Int = 14): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(TILE_BG)
            setStroke(dp(context, 1), BORDER)
        }

    fun accentButton(context: Context): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 999).toFloat()
            setColor(ACCENT)
        }

    fun pill(context: Context, active: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 999).toFloat()
            if (active) {
                setColor(ACCENT)
            } else {
                setColor(CARD)
                setStroke(dp(context, 1), BORDER)
            }
        }

    fun text(context: Context, value: String, sizeSp: Float, bold: Boolean, color: Int = INK): TextView =
        TextView(context).apply {
            text = value
            textSize = sizeSp
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    fun darkButton(context: Context, label: String): Button = Button(context).apply {
        text = label
        setTextColor(ACCENT_INK)
        background = accentButton(context)
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8))
    }

    fun glassButton(context: Context, label: String): Button = Button(context).apply {
        text = label
        setTextColor(INK)
        background = pill(context, active = false)
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
    }

    /**
     * Tombol baris ikon + label (label boleh null untuk ikon saja).
     * dark=true: aksen indigo; dark=false: putih berborder.
     */
    fun iconButton(
        context: Context,
        glyph: String,
        label: String?,
        dark: Boolean,
        iconSizeSp: Float = 15f,
        labelSizeSp: Float = 15f,
        brandsFont: Boolean = false
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        background = if (dark) accentButton(context) else pill(context, active = false)
        setPadding(dp(context, 14), dp(context, 9), dp(context, 14), dp(context, 9))
        isClickable = true
        isFocusable = true
        val fg = if (dark) ACCENT_INK else INK
        addView(faIcon(context, glyph, iconSizeSp, fg, brandsFont))
        if (label != null) {
            addView(TextView(context).apply {
                text = label
                textSize = labelSizeSp
                setTextColor(fg)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(context, 8), 0, 0, 0) }
            })
        }
    }

    fun row(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun column(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
    }

    fun margins(view: View, left: Int, top: Int, right: Int, bottom: Int) {
        // Default WRAP_CONTENT: view tanpa LayoutParams tidak boleh menelan
        // sisa lebar baris (bug v1.0.0: chevron & tombol Menu MATCH_PARENT
        // mendesak kolom teks berbobot sampai lebar 0).
        val lp = (view.layoutParams as? LinearLayout.LayoutParams)
            ?: LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        lp.setMargins(left, top, right, bottom)
        view.layoutParams = lp
    }

    fun matchWrap(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    fun wrapWrap(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    /** Padding aman dari status bar & navigation bar (edge-to-edge targetSdk 35). */
    fun applyBarInsets(view: View, baseLeftDp: Int, baseTopDp: Int, baseRightDp: Int, baseBottomDp: Int) {
        val ctx = view.context
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(
                dp(ctx, baseLeftDp) + bars.left,
                dp(ctx, baseTopDp) + bars.top,
                dp(ctx, baseRightDp) + bars.right,
                dp(ctx, baseBottomDp) + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }
}
