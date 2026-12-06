package id.cloneku

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.widget.TextView

/**
 * Ikon Font Awesome Free 6.5.2 — font dibundel lokal di assets/fonts/
 * (fa-solid-900.ttf + fa-brands-400.ttf, offline tanpa CDN).
 * Lisensi Font Awesome Free: ikon CC BY 4.0 — atribusi di dialog Tentang.
 * Semua kode glif diverifikasi dari cmap font itu sendiri.
 */
object Fa {
    // Solid
    const val CLONE = "\uF24D"
    const val SEARCH = "\uF002"
    const val BARS = "\uF0C9"
    const val PLUS = "\uF067"
    const val CHEVRON_DOWN = "\uF078"
    const val CHEVRON_RIGHT = "\uF054"
    const val STAR = "\uF005"
    const val ELLIPSIS = "\uF141"
    const val OPEN_EXTERNAL = "\uF08E"
    const val COMPRESS = "\uF066"
    const val XMARK = "\uF00D"
    const val ROBOT = "\uF544"
    const val HASHTAG = "\uF292"
    const val USER = "\uF007"
    const val SHIELD = "\uF3ED"
    const val GLOBE = "\uF0AC"
    const val COOKIE = "\uF564"
    const val CIRCLE_PLUS = "\uF055"
    const val LAYER_GROUP = "\uF5FD"

    // Brands
    const val INSTAGRAM = "\uF16D"
    const val FACEBOOK = "\uF39E"
    const val TIKTOK = "\uE07B"
    const val YOUTUBE = "\uF167"
    const val X_TWITTER = "\uE61B"
    const val THREADS = "\uE618"

    /** Glif + penanda font brands untuk tile layanan. */
    fun serviceIcon(serviceId: String): Pair<String, Boolean> = when (serviceId) {
        "muse" -> ROBOT to false
        "instagram" -> INSTAGRAM to true
        "facebook" -> FACEBOOK to true
        "tiktok" -> TIKTOK to true
        "youtube" -> YOUTUBE to true
        "x" -> X_TWITTER to true
        "threads" -> THREADS to true
        else -> GLOBE to false
    }
}

object FaTypeface {
    @Volatile
    private var solid: Typeface? = null

    @Volatile
    private var brands: Typeface? = null

    fun get(context: Context, brandsFont: Boolean): Typeface =
        if (brandsFont) {
            brands ?: synchronized(this) {
                brands ?: Typeface.createFromAsset(
                    context.applicationContext.assets, "fonts/fa-brands-400.ttf"
                ).also { brands = it }
            }
        } else {
            solid ?: synchronized(this) {
                solid ?: Typeface.createFromAsset(
                    context.applicationContext.assets, "fonts/fa-solid-900.ttf"
                ).also { solid = it }
            }
        }
}

/** Satu glif Font Awesome sebagai TextView ber-font FA, rata tengah. */
fun faIcon(
    context: Context,
    glyph: String,
    sizeSp: Float = 16f,
    color: Int = android.graphics.Color.WHITE,
    brandsFont: Boolean = false
): TextView = TextView(context).apply {
    text = glyph
    textSize = sizeSp
    setTextColor(color)
    typeface = FaTypeface.get(context, brandsFont)
    gravity = Gravity.CENTER
    includeFontPadding = false
}
