package id.cloneku

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/**
 * Komponen Beranda / tab layanan CloneKu v1.3.0 — Modern Minimal Soft
 * (latar #F3F6FB, kartu putih radius 20, satu aksen indigo #4F46E5).
 *
 * Semua komponen murni tampilan: angka dan status diterima sebagai parameter,
 * aksi keluar lewat callback lambda. Tidak membaca Store, tidak menyimpan state
 * selain referensi view pada [Header] untuk pembaruan chip proxy.
 *
 * Konvensi pemasangan: setiap view yang dikembalikan sudah MATCH_PARENT x
 * WRAP_CONTENT dan tanpa margin luar (kecuali kartu layanan & empty state yang
 * membawa margin bawah 10dp agar siap ditumpuk di daftar), jadi koordinator
 * cukup addView dan mengatur jarak antar-blok sendiri.
 */
object HomeUi {

    /**
     * Teks sekunder ukuran kecil. GlassUi.SUB (#7A8194) di atas latar/kartu
     * hanya ~3,7:1 — di bawah lantai kontras 4,5:1 untuk teks kecil — jadi
     * komponen ini memakai turunan lebih gelap dari rumpun warna yang sama.
     * Token lain tetap persis GlassUi.
     */
    private val MUTED: Int = Color.parseColor("#5F6779")

    /** Angka ringkasan Beranda. Dihitung koordinator, bukan komponen ini. */
    data class Stats(
        val totalAccounts: Int,
        val favoriteAccounts: Int,
        val activeSessions: Int
    )

    /**
     * Pegangan header: [view] untuk dipasang, [setProxy] untuk memperbarui
     * chip proxy tanpa membangun ulang header (mis. dari onResume).
     */
    class Header internal constructor(
        val view: View,
        private val proxyChip: View?,
        private val proxyIcon: TextView?,
        private val proxyLabel: TextView?,
        private val proxyClickable: Boolean
    ) {
        /** Perbarui label + gaya aktif chip. Tanpa chip, panggilan ini no-op. */
        fun setProxy(label: String, active: Boolean) {
            val chip = proxyChip ?: return
            val icon = proxyIcon ?: return
            val text = proxyLabel ?: return
            val ctx = chip.context
            chip.background = ripple(ctx, 999, GlassUi.pill(ctx, active))
            val fg = if (active) GlassUi.ACCENT_INK else GlassUi.INK
            icon.setTextColor(fg)
            text.text = label
            text.setTextColor(fg)
            chip.contentDescription = buildString {
                append(if (active) "Proxy aktif" else "Proxy mati")
                append(", ").append(label)
                if (proxyClickable) append(". Ketuk untuk mengubah")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                chip.stateDescription = if (active) "Aktif" else "Mati"
            }
        }
    }

    /**
     * Header premium: tile logo indigo solid, judul + subjudul, dan chip proxy
     * opsional di baris kedua sejajar kolom judul (di 320dp chip sebaris judul
     * akan mendesak subjudul sampai terpotong). Chip hanya muncul bila
     * [proxyLabel] tidak null; hanya bisa diketuk bila [onProxyClick] diisi.
     */
    fun header(
        context: Context,
        title: String = "CloneKu",
        subtitle: String = "Semua akun, satu aplikasi",
        proxyLabel: String? = null,
        proxyActive: Boolean = false,
        onProxyClick: (() -> Unit)? = null
    ): Header {
        val root = GlassUi.column(context).apply {
            layoutParams = GlassUi.matchWrap()
        }

        val topRow = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
        }
        val logo = faIcon(context, Fa.CLONE, 25f, GlassUi.ACCENT_INK).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassUi.dp(context, 17).toFloat()
                setColor(GlassUi.ACCENT)
            }
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 54), GlassUi.dp(context, 54)
            )
            decorative()
        }
        topRow.addView(logo)

        val titleCol = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
            setPadding(GlassUi.dp(context, 13), 0, 0, 0)
        }
        titleCol.addView(GlassUi.text(context, title, 25f, bold = true).apply {
            letterSpacing = -0.01f
            singleLineEllipsize()
        })
        titleCol.addView(
            GlassUi.text(context, subtitle, 13.5f, bold = false, color = MUTED).apply {
                singleLineEllipsize()
                GlassUi.margins(this, 0, GlassUi.dp(context, 2), 0, 0)
            }
        )
        topRow.addView(titleCol)
        root.addView(topRow)

        var chip: LinearLayout? = null
        var chipIcon: TextView? = null
        var chipText: TextView? = null
        if (proxyLabel != null) {
            val icon = faIcon(context, Fa.SHIELD, 13f, GlassUi.INK).apply { decorative() }
            val label = TextView(context).apply {
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                singleLineEllipsize()
                layoutParams = GlassUi.wrapWrap().apply {
                    setMargins(GlassUi.dp(context, 7), 0, 0, 0)
                }
            }
            chip = GlassUi.row(context).apply {
                layoutParams = GlassUi.wrapWrap().apply {
                    // Sejajar kolom judul: lebar logo 54 + jarak 13.
                    setMargins(
                        GlassUi.dp(context, 67), GlassUi.dp(context, 10), 0, 0
                    )
                }
                minimumHeight = GlassUi.dp(context, 48)
                setPadding(
                    GlassUi.dp(context, 14), GlassUi.dp(context, 8),
                    GlassUi.dp(context, 14), GlassUi.dp(context, 8)
                )
                if (onProxyClick != null) {
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onProxyClick() }
                }
                addView(icon)
                addView(label)
            }
            chipIcon = icon
            chipText = label
            root.addView(chip)
        }

        val header = Header(root, chip, chipIcon, chipText, onProxyClick != null)
        if (proxyLabel != null) header.setProxy(proxyLabel, proxyActive)
        return header
    }

    /**
     * Baris statistik nyata dalam satu kartu: total akun, favorit, sesi aktif.
     * Tiga kolom sama lebar dipisah garis tipis; aman di 320dp karena label
     * pendek dan angka memakai pemisah ribuan Indonesia (1.000).
     */
    fun statsRow(context: Context, stats: Stats): View {
        val card = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            elevation = GlassUi.dp(context, 2).toFloat()
            background = GlassUi.card(context, 20)
            setPadding(
                GlassUi.dp(context, 8), GlassUi.dp(context, 14),
                GlassUi.dp(context, 8), GlassUi.dp(context, 14)
            )
        }
        val cells = listOf(
            Triple(Fa.LAYER_GROUP, stats.totalAccounts, "Total akun"),
            Triple(Fa.STAR, stats.favoriteAccounts, "Favorit"),
            Triple(Fa.USER, stats.activeSessions, "Sesi aktif")
        )
        cells.forEachIndexed { index, (glyph, value, label) ->
            if (index > 0) {
                card.addView(View(context).apply {
                    setBackgroundColor(GlassUi.BORDER)
                    layoutParams = LinearLayout.LayoutParams(
                        GlassUi.dp(context, 1), LinearLayout.LayoutParams.MATCH_PARENT
                    ).apply {
                        setMargins(0, GlassUi.dp(context, 4), 0, GlassUi.dp(context, 4))
                    }
                    decorative()
                })
            }
            val iconColor = if (glyph == Fa.STAR) GlassUi.STAR else GlassUi.ACCENT
            val cell = GlassUi.column(context).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
                contentDescription = "$label: ${formatCount(value)}"
            }
            cell.addView(faIcon(context, glyph, 15f, iconColor).apply { decorative() })
            cell.addView(
                GlassUi.text(context, formatCount(value), 21f, bold = true).apply {
                    gravity = Gravity.CENTER
                    singleLineEllipsize()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        fontFeatureSettings = "tnum"
                    }
                    GlassUi.margins(this, 0, GlassUi.dp(context, 5), 0, 0)
                }
            )
            cell.addView(
                GlassUi.text(context, label, 12f, bold = false, color = MUTED).apply {
                    gravity = Gravity.CENTER
                    singleLineEllipsize()
                    GlassUi.margins(this, 0, GlassUi.dp(context, 2), 0, 0)
                }
            )
            card.addView(cell)
        }
        return card
    }

    /**
     * Kartu layanan premium: tile ikon Font Awesome, nama, badge "Kustom" untuk
     * layanan buatan user, jumlah akun dari batasnya + bar kapasitas tipis,
     * tombol tambah 48dp, dan chevron buka/tutup. Ketuk kartu memanggil
     * [onToggle]; tombol tambah (bila [onAddAccount] diisi) berdiri sendiri dan
     * nonaktif saat kuota penuh. Keadaan terbuka ditandai tile indigo solid,
     * border aksen, dan chevron ke bawah.
     */
    fun serviceCard(
        context: Context,
        service: ServiceDef,
        accountCount: Int,
        expanded: Boolean,
        onToggle: (ServiceDef) -> Unit,
        onAddAccount: ((ServiceDef) -> Unit)? = null
    ): View {
        val count = accountCount.coerceAtLeast(0)
        val max = service.maxAccounts.coerceAtLeast(0)
        val full = max > 0 && count >= max

        val card = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            minimumHeight = GlassUi.dp(context, 76)
            elevation = GlassUi.dp(context, 2).toFloat()
            background = ripple(
                context, 20,
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = GlassUi.dp(context, 20).toFloat()
                    setColor(GlassUi.CARD)
                    setStroke(
                        GlassUi.dp(context, 1),
                        if (expanded) GlassUi.ACCENT else GlassUi.BORDER
                    )
                }
            )
            setPadding(
                GlassUi.dp(context, 14), GlassUi.dp(context, 13),
                GlassUi.dp(context, 10), GlassUi.dp(context, 13)
            )
            GlassUi.margins(this, 0, 0, 0, GlassUi.dp(context, 10))
            isClickable = true
            isFocusable = true
            contentDescription = buildString {
                append(service.name).append(", ")
                append(formatCount(count)).append(" dari ")
                append(formatCount(max)).append(" akun")
                if (service.custom) append(", layanan kustom")
                if (full) append(", kuota penuh")
                append(
                    if (expanded) ". Ketuk untuk menutup daftar akun"
                    else ". Ketuk untuk membuka daftar akun"
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                stateDescription = if (expanded) "Terbuka" else "Tertutup"
            }
            setOnClickListener { onToggle(service) }
        }

        val (glyph, isBrands) = Fa.serviceIcon(service.id)
        val tile = faIcon(
            context, glyph, 21f,
            if (expanded) GlassUi.ACCENT_INK else GlassUi.TILE_INK,
            brandsFont = isBrands
        ).apply {
            background = if (expanded) {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = GlassUi.dp(context, 14).toFloat()
                    setColor(GlassUi.ACCENT)
                }
            } else {
                GlassUi.tile(context, 14)
            }
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 50), GlassUi.dp(context, 50)
            )
            decorative()
        }
        card.addView(tile)

        val col = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
            setPadding(GlassUi.dp(context, 12), 0, GlassUi.dp(context, 4), 0)
        }
        col.addView(GlassUi.text(context, service.name, 17f, bold = true).apply {
            singleLineEllipsize()
        })

        val metaRow = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, GlassUi.dp(context, 3), 0, 0)
        }
        metaRow.addView(
            GlassUi.text(
                context,
                "${formatCount(count)}/${formatCount(max)} akun" +
                    if (full) " · penuh" else "",
                13f, bold = false, color = MUTED
            ).apply { singleLineEllipsize() }
        )
        if (service.custom) {
            metaRow.addView(
                GlassUi.text(context, "Kustom", 11f, bold = true, color = GlassUi.ACCENT)
                    .apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = GlassUi.dp(context, 999).toFloat()
                            setColor(GlassUi.TILE_BG)
                        }
                        setPadding(
                            GlassUi.dp(context, 8), GlassUi.dp(context, 2),
                            GlassUi.dp(context, 8), GlassUi.dp(context, 2)
                        )
                        singleLineEllipsize()
                        GlassUi.margins(this, GlassUi.dp(context, 8), 0, 0, 0)
                    }
            )
        }
        col.addView(metaRow)
        col.addView(capacityBar(context, count, max, full))
        card.addView(col)

        if (onAddAccount != null) {
            val addBtn = GlassUi.iconButton(
                context, Fa.PLUS, null, dark = true, iconSizeSp = 16f
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    GlassUi.dp(context, 48), GlassUi.dp(context, 48)
                )
                setPadding(0, 0, 0, 0)
                background = ripple(context, 999, GlassUi.accentButton(context))
                isEnabled = !full
                alpha = if (full) 0.45f else 1f
                contentDescription = if (full) {
                    "Kuota akun ${service.name} penuh"
                } else {
                    "Tambah akun ${service.name}"
                }
                setOnClickListener { onAddAccount(service) }
            }
            card.addView(addBtn)
        }

        card.addView(
            faIcon(
                context,
                if (expanded) Fa.CHEVRON_DOWN else Fa.CHEVRON_RIGHT,
                13f, MUTED
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    GlassUi.dp(context, 24), GlassUi.dp(context, 48)
                )
                decorative()
            }
        )
        return card
    }

    /** Empty state layanan: belum ada layanan sama sekali di tab ini. */
    fun emptyServices(
        context: Context,
        onAddService: (() -> Unit)? = null
    ): View = emptyState(
        context = context,
        glyph = Fa.LAYER_GROUP,
        title = "Belum ada layanan",
        message = "Tambahkan layanan pertama, lalu buat akun-akunnya di sini.",
        actionLabel = if (onAddService != null) "Tambah layanan" else null,
        onAction = onAddService
    )

    /** Empty state akun: layanan [serviceName] belum punya akun. */
    fun emptyAccounts(
        context: Context,
        serviceName: String,
        onAddAccount: (() -> Unit)? = null
    ): View = emptyState(
        context = context,
        glyph = Fa.CIRCLE_PLUS,
        title = "Belum ada akun",
        message = "Akun pertama untuk $serviceName bisa ditambah sekarang. " +
            "Sesi loginnya tersimpan terpisah dari akun lain.",
        actionLabel = if (onAddAccount != null) "Tambah akun" else null,
        onAction = onAddAccount
    )

    /**
     * Empty state generik berbingkai putus-putus: ikon, judul, penjelasan singkat,
     * dan tombol aksi indigo (hanya bila [actionLabel] dan [onAction] diisi).
     * Bisa dipakai ulang untuk keadaan kosong lain, mis. hasil pencarian.
     */
    fun emptyState(
        context: Context,
        glyph: String,
        title: String,
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        brandsFont: Boolean = false
    ): View {
        val card = GlassUi.column(context).apply {
            layoutParams = GlassUi.matchWrap()
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassUi.dp(context, 20).toFloat()
                setColor(GlassUi.CARD)
                setStroke(
                    GlassUi.dp(context, 1), GlassUi.BORDER,
                    GlassUi.dp(context, 6).toFloat(), GlassUi.dp(context, 4).toFloat()
                )
            }
            setPadding(
                GlassUi.dp(context, 24), GlassUi.dp(context, 26),
                GlassUi.dp(context, 24), GlassUi.dp(context, 26)
            )
            GlassUi.margins(this, 0, 0, 0, GlassUi.dp(context, 10))
        }
        card.addView(
            faIcon(context, glyph, 22f, GlassUi.TILE_INK, brandsFont = brandsFont).apply {
                background = GlassUi.tile(context, 16)
                layoutParams = LinearLayout.LayoutParams(
                    GlassUi.dp(context, 56), GlassUi.dp(context, 56)
                )
                decorative()
            }
        )
        card.addView(GlassUi.text(context, title, 16.5f, bold = true).apply {
            gravity = Gravity.CENTER
            GlassUi.margins(this, 0, GlassUi.dp(context, 14), 0, 0)
        })
        card.addView(
            GlassUi.text(context, message, 13.5f, bold = false, color = MUTED).apply {
                gravity = Gravity.CENTER
                setLineSpacing(0f, 1.25f)
                GlassUi.margins(this, 0, GlassUi.dp(context, 6), 0, 0)
            }
        )
        if (actionLabel != null && onAction != null) {
            card.addView(
                GlassUi.iconButton(
                    context, Fa.PLUS, actionLabel, dark = true,
                    iconSizeSp = 14f, labelSizeSp = 14.5f
                ).apply {
                    layoutParams = GlassUi.wrapWrap()
                    minimumHeight = GlassUi.dp(context, 48)
                    setPadding(
                        GlassUi.dp(context, 20), GlassUi.dp(context, 10),
                        GlassUi.dp(context, 20), GlassUi.dp(context, 10)
                    )
                    background = ripple(context, 999, GlassUi.accentButton(context))
                    contentDescription = actionLabel
                    GlassUi.margins(this, 0, GlassUi.dp(context, 16), 0, 0)
                    setOnClickListener { onAction() }
                }
            )
        }
        return card
    }

    // ================= Pembantu internal =================

    /** Bar kapasitas 4dp: rel TILE_BG, isi indigo (kuning saat kuota penuh). */
    private fun capacityBar(context: Context, count: Int, max: Int, full: Boolean): View {
        val fraction = if (max > 0) (count.toFloat() / max).coerceIn(0f, 1f) else 0f
        val track = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassUi.dp(context, 999).toFloat()
                setColor(GlassUi.TILE_BG)
            }
            GlassUi.margins(this, 0, GlassUi.dp(context, 8), 0, 0)
            decorative()
        }
        if (fraction > 0f) {
            track.addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = GlassUi.dp(context, 999).toFloat()
                    setColor(if (full) GlassUi.STAR else GlassUi.ACCENT)
                }
                layoutParams = LinearLayout.LayoutParams(
                    0, GlassUi.dp(context, 4), fraction
                )
                decorative()
            })
            if (fraction < 1f) {
                track.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, GlassUi.dp(context, 4), 1f - fraction
                    )
                    decorative()
                })
            }
        } else {
            // Rel tetap setinggi 4dp walau belum ada akun.
            track.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, GlassUi.dp(context, 4), 1f
                )
                decorative()
            })
        }
        return track
    }

    /** Ripple indigo lembut terpotong mengikuti radius permukaan di bawahnya. */
    private fun ripple(context: Context, radiusDp: Int, base: Drawable): Drawable {
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = GlassUi.dp(context, radiusDp).toFloat()
            setColor(Color.WHITE)
        }
        val rippleColor = ColorStateList.valueOf(
            Color.argb(38, 0x4F, 0x46, 0xE5)
        )
        return RippleDrawable(rippleColor, base, mask)
    }

    private fun formatCount(value: Int): String =
        String.format(Locale("in", "ID"), "%,d", value.coerceAtLeast(0))

    private fun TextView.singleLineEllipsize() {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    /** Ikon/dekorasi murni: jangan dibacakan pembaca layar terpisah. */
    private fun View.decorative() {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
}
