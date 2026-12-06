package id.cloneku

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Pembantu gaya Liquid Glass: gradasi mesh, kartu kaca frosted, tombol kaca gelap. */
object GlassUi {

    val INK: Int = Color.WHITE
    val SUB: Int = Color.parseColor("#DCE6F5")
    val DARK_GLASS: Int = Color.parseColor("#141828")

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun gradientBackground(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(
            Color.parseColor("#2F6FED"),
            Color.parseColor("#7C4DFF"),
            Color.parseColor("#00BFA5")
        )
    )

    fun glassCard(context: Context, radiusDp: Int = 24): Drawable {
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(Color.argb(64, 255, 255, 255))
            setStroke(dp(context, 1), Color.argb(120, 255, 255, 255))
        }
        // Highlight tepi atas: gradasi putih memudar ke bawah di bagian atas kartu.
        val highlight = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(70, 255, 255, 255), Color.argb(0, 255, 255, 255))
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
        }
        return LayerDrawable(arrayOf(base, highlight)).apply {
            setLayerInset(1, dp(context, 1), dp(context, 1), dp(context, 1), dp(context, 40))
        }
    }

    /** Tile squircle kaca untuk ikon layanan/logo (radius sedang, bukan pill penuh). */
    fun glassTile(context: Context, radiusDp: Int = 16, active: Boolean = true): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            if (active) setColor(Color.argb(215, 255, 255, 255))
            else setColor(Color.argb(56, 255, 255, 255))
            setStroke(dp(context, 1), Color.argb(120, 255, 255, 255))
        }

    fun darkGlassButton(context: Context): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 999).toFloat()
            setColor(DARK_GLASS)
            setStroke(dp(context, 1), Color.argb(90, 255, 255, 255))
        }

    fun glassPill(context: Context, active: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 999).toFloat()
            if (active) {
                setColor(Color.argb(210, 255, 255, 255))
            } else {
                setColor(Color.argb(48, 255, 255, 255))
            }
            setStroke(dp(context, 1), Color.argb(110, 255, 255, 255))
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
        setTextColor(Color.WHITE)
        background = darkGlassButton(context)
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8))
    }

    fun glassButton(context: Context, label: String): Button = Button(context).apply {
        text = label
        setTextColor(Color.WHITE)
        background = glassPill(context, active = false)
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
    }

    /**
     * Tombol baris ikon + label (label boleh null untuk ikon saja).
     * dark=true: kaca gelap; dark=false: pill kaca terang.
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
        background = if (dark) darkGlassButton(context) else glassPill(context, active = false)
        setPadding(dp(context, 14), dp(context, 9), dp(context, 14), dp(context, 9))
        isClickable = true
        isFocusable = true
        addView(faIcon(context, glyph, iconSizeSp, Color.WHITE, brandsFont))
        if (label != null) {
            addView(TextView(context).apply {
                text = label
                textSize = labelSizeSp
                setTextColor(Color.WHITE)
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
