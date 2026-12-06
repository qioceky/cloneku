package id.cloneku

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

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

    fun glassCard(context: Context, radiusDp: Int = 24): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(Color.argb(64, 255, 255, 255))
            setStroke(dp(context, 1), Color.argb(110, 255, 255, 255))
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
        setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8))
    }

    fun glassButton(context: Context, label: String): Button = Button(context).apply {
        text = label
        setTextColor(Color.WHITE)
        background = glassPill(context, active = false)
        isAllCaps = false
        setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
    }

    fun row(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun column(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
    }

    fun margins(view: View, left: Int, top: Int, right: Int, bottom: Int) {
        val lp = (view.layoutParams as? LinearLayout.LayoutParams)
            ?: LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        lp.setMargins(left, top, right, bottom)
        view.layoutParams = lp
    }
}
