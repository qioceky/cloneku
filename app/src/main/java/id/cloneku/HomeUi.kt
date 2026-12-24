package id.cloneku

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/**
 * Komponen Beranda / tab layanan CloneKu — Modern Minimal Soft yang
 * diperkaya visualnya: panel header berdekorasi halus, tile layanan
 * berwarna khas tiap layanan, statistik berikon tile, dan empty state
 * berilustrasi. Dekorasi bersama ada di [VisualDecor]; warna token tetap
 * dari [GlassUi] runtime (Terang/Gelap/Sistem).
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
        private val proxyChip: VisualDecor.ChipHandle?,
        private val proxyClickable: Boolean
    ) {
        /** Perbarui label + gaya aktif chip. Tanpa chip, panggilan ini no-op. */
        fun setProxy(label: String, active: Boolean) {
            val chip = proxyChip ?: return
            chip.setState(label, active)
            chip.view.contentDescription = buildString {
                append(if (active) "Proxy aktif" else "Proxy mati")
                append(", ").append(label)
                if (proxyClickable) append(". Ketuk untuk mengubah")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                chip.view.stateDescription = if (active) "Aktif" else "Mati"
            }
        }
    }

    /**
     * Header berkarakter dalam panel lembut: latar dekoratif blob + titik
     * redup di belakang (Canvas murah, tanpa blur), tile logo gradasi
     * indigo, judul + subjudul, dan chip proxy berstatus hidup opsional di
     * baris kedua sejajar kolom judul (di 320dp chip sebaris judul akan
     * mendesak subjudul sampai terpotong). Chip hanya muncul bila
     * [proxyLabel] tidak null; hanya bisa diketuk bila [onProxyClick] diisi.
     * Panel membawa padding dalamnya sendiri; tepi panel sejajar kartu di
     * bawahnya.
     */
    fun header(
        context: Context,
        title: String = "CloneKu",
        subtitle: String = "Semua akun, satu aplikasi",
        proxyLabel: String? = null,
        proxyActive: Boolean = false,
        onProxyClick: (() -> Unit)? = null
    ): Header {
        val radius = GlassUi.dp(context, 24)
        val panel = FrameLayout(context).apply {
            layoutParams = GlassUi.matchWrap()
            background = VisualDecor.gradientDrawable(
                context, GlassUi.CARD,
                VisualDecor.blend(GlassUi.CARD, GlassUi.TILE_BG, 0.55f),
                24, strokeColor = GlassUi.BORDER
            )
            elevation = GlassUi.dp(context, 2).toFloat()
            // Blob dekorasi terpotong mengikuti sudut panel.
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius.toFloat())
                }
            }
            clipToOutline = true
        }
        panel.addView(VisualDecor.decorView(context))

        val content = GlassUi.column(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(
                GlassUi.dp(context, 16), GlassUi.dp(context, 16),
                GlassUi.dp(context, 16), GlassUi.dp(context, 16)
            )
        }

        val topRow = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
        }
        val logo = faIcon(context, Fa.CLONE, 25f, GlassUi.ACCENT_INK).apply {
            background = VisualDecor.gradientDrawable(
                context,
                VisualDecor.blend(GlassUi.ACCENT, Color.WHITE, 0.18f),
                GlassUi.ACCENT,
                17,
                strokeColor = VisualDecor.withAlpha(Color.WHITE, 70)
            )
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
        titleCol.addView(GlassUi.text(context, title, 26f, bold = true).apply {
            letterSpacing = -0.01f
            singleLineEllipsize()
        })
        // Subjudul dengan garis aksen kecil di kirinya.
        val subtitleRow = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, GlassUi.dp(context, 4), 0, 0)
        }
        subtitleRow.addView(View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassUi.dp(context, 999).toFloat()
                setColor(GlassUi.ACCENT)
            }
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 18), GlassUi.dp(context, 3)
            )
            decorative()
        })
        subtitleRow.addView(
            GlassUi.text(
                context, subtitle, 13.5f, bold = false, color = VisualDecor.mutedInk()
            ).apply {
                singleLineEllipsize()
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
                GlassUi.margins(this, GlassUi.dp(context, 8), 0, 0, 0)
            }
        )
        titleCol.addView(subtitleRow)
        topRow.addView(titleCol)
        content.addView(topRow)

        var chip: VisualDecor.ChipHandle? = null
        if (proxyLabel != null) {
            chip = VisualDecor.chip(
                context, Fa.SHIELD, proxyLabel,
                active = proxyActive, onClick = onProxyClick
            )
            chip.view.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                // Sejajar kolom judul: lebar logo 54 + jarak 13.
                setMargins(GlassUi.dp(context, 67), GlassUi.dp(context, 12), 0, 0)
            }
            content.addView(chip.view)
        }

        panel.addView(content)
        val header = Header(panel, chip, onProxyClick != null)
        if (proxyLabel != null) header.setProxy(proxyLabel, proxyActive)
        return header
    }

    /**
     * Kepala bagian berikon untuk memisahkan kelompok di daftar
     * (mis. "Layanan" / "Akun favorit"). Delegasi ke [VisualDecor] agar
     * koordinator cukup mengenal satu API Beranda.
     */
    fun sectionHeader(
        context: Context,
        glyph: String,
        title: String,
        subtitle: String? = null,
        trailingLabel: String? = null
    ): View = VisualDecor.sectionHeader(context, glyph, title, subtitle, trailingLabel)

    /**
     * Baris statistik nyata dalam satu kartu: total akun, favorit, sesi aktif.
     * Tiap kolom berikon dalam tile mini berwarna semantik (indigo/amber/
     * hijau), dipisah garis tipis; aman di 320dp karena label pendek dan
     * angka memakai pemisah ribuan Indonesia (1.000).
     */
    fun statsRow(context: Context, stats: Stats): View {
        val dark = VisualDecor.isDark()
        val card = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            elevation = GlassUi.dp(context, 2).toFloat()
            background = VisualDecor.gradientDrawable(
                context, GlassUi.CARD,
                VisualDecor.blend(GlassUi.CARD, GlassUi.TILE_BG, 0.35f),
                20, strokeColor = GlassUi.BORDER
            )
            setPadding(
                GlassUi.dp(context, 8), GlassUi.dp(context, 14),
                GlassUi.dp(context, 8), GlassUi.dp(context, 14)
            )
        }
        // (glif, nilai, label, latar tile, tinta ikon)
        val cells = listOf(
            StatCell(
                Fa.LAYER_GROUP, stats.totalAccounts, "Total akun",
                GlassUi.TILE_BG, GlassUi.TILE_INK
            ),
            StatCell(
                Fa.STAR, stats.favoriteAccounts, "Favorit",
                Color.parseColor(if (dark) "#3D2E12" else "#FEF3C7"), GlassUi.STAR
            ),
            StatCell(
                Fa.USER, stats.activeSessions, "Sesi aktif",
                Color.parseColor(if (dark) "#173B26" else "#E7F6EC"),
                Color.parseColor(if (dark) "#86EFAC" else "#166534")
            )
        )
        cells.forEachIndexed { index, cellData ->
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
            val cell = GlassUi.column(context).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
                contentDescription = "${cellData.label}: ${formatCount(cellData.value)}"
            }
            cell.addView(
                faIcon(context, cellData.glyph, 15f, cellData.tileInk).apply {
                    background = VisualDecor.gradientDrawable(
                        context, cellData.tileBg,
                        VisualDecor.blend(cellData.tileBg, cellData.tileInk, 0.14f),
                        11,
                        strokeColor = VisualDecor.withAlpha(
                            cellData.tileInk, if (dark) 90 else 48
                        )
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        GlassUi.dp(context, 36), GlassUi.dp(context, 36)
                    )
                    decorative()
                }
            )
            cell.addView(
                GlassUi.text(context, formatCount(cellData.value), 21f, bold = true).apply {
                    gravity = Gravity.CENTER
                    singleLineEllipsize()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        fontFeatureSettings = "tnum"
                    }
                    GlassUi.margins(this, 0, GlassUi.dp(context, 6), 0, 0)
                }
            )
            cell.addView(
                GlassUi.text(
                    context, cellData.label, 12f, bold = false,
                    color = VisualDecor.mutedInk()
                ).apply {
                    gravity = Gravity.CENTER
                    singleLineEllipsize()
                    GlassUi.margins(this, 0, GlassUi.dp(context, 2), 0, 0)
                }
            )
            card.addView(cell)
        }
        return card
    }

    private data class StatCell(
        val glyph: String,
        val value: Int,
        val label: String,
        val tileBg: Int,
        val tileInk: Int
    )

    /**
     * Kartu layanan berkarakter: tile ikon berwarna khas layanan (Muse
     * indigo, Instagram pink, Facebook biru, TikTok gelap-teal, YouTube
     * merah, X hitam, Threads slate, kustom teal), garis aksen tepi warna
     * layanan, nama, badge "Kustom"/"Penuh", jumlah akun + bar kapasitas
     * gradasi warna layanan, tombol tambah 48dp sewarna layanan, dan
     * chevron dalam lingkaran lembut. Ketuk kartu memanggil [onToggle];
     * tombol tambah (bila [onAddAccount] diisi) berdiri sendiri dan
     * nonaktif saat kuota penuh. Keadaan terbuka ditandai tile solid,
     * border warna layanan, dan chevron ke bawah.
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
        val palette = VisualDecor.servicePalette(service.id)

        val card = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            minimumHeight = GlassUi.dp(context, 80)
            elevation = GlassUi.dp(context, 2).toFloat()
            background = VisualDecor.ripple(
                context, 20,
                VisualDecor.gradientDrawable(
                    context, GlassUi.CARD,
                    VisualDecor.blend(GlassUi.CARD, palette.tileBg, 0.38f),
                    20,
                    strokeColor = if (expanded) {
                        VisualDecor.withAlpha(palette.accent, 190)
                    } else {
                        GlassUi.BORDER
                    }
                ),
                rippleColor = VisualDecor.withAlpha(palette.accent, 40)
            )
            setPadding(
                GlassUi.dp(context, 12), GlassUi.dp(context, 13),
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
            VisualDecor.pressScale(this, 0.99f)
        }

        // Garis aksen tepi warna layanan.
        card.addView(View(context).apply {
            background = VisualDecor.gradientDrawable(
                context, palette.accent, palette.solid, 999
            )
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 4), GlassUi.dp(context, 52)
            ).apply { setMargins(0, 0, GlassUi.dp(context, 10), 0) }
            decorative()
        })

        card.addView(
            VisualDecor.serviceTile(
                context, service,
                sizeDp = 50, radiusDp = 15, glyphSizeSp = 21f,
                expanded = expanded
            )
        )

        val col = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
            setPadding(GlassUi.dp(context, 12), 0, GlassUi.dp(context, 6), 0)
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
                "${formatCount(count)}/${formatCount(max)} akun",
                13f, bold = false, color = VisualDecor.mutedInk()
            ).apply {
                singleLineEllipsize()
                // Berbobot: teks meta yang menyusut di 320dp, badge tetap utuh.
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            }
        )
        if (service.custom) {
            metaRow.addView(metaBadge(context, "Kustom", palette))
        }
        if (full) {
            metaRow.addView(
                metaBadge(
                    context, "Penuh",
                    VisualDecor.ServicePalette(
                        tileBg = Color.parseColor(
                            if (VisualDecor.isDark()) "#3D2E12" else "#FEF3C7"
                        ),
                        tileInk = GlassUi.STAR,
                        solid = GlassUi.STAR,
                        accent = GlassUi.STAR
                    )
                )
            )
        }
        col.addView(metaRow)
        col.addView(
            VisualDecor.capacityBar(
                context,
                fraction = if (max > 0) count.toFloat() / max else 0f,
                palette = palette,
                full = full
            ).apply {
                GlassUi.margins(this, 0, GlassUi.dp(context, 8), 0, 0)
            }
        )
        card.addView(col)

        if (onAddAccount != null) {
            val addBtn = GlassUi.iconButton(
                context, Fa.PLUS, null, dark = true, iconSizeSp = 16f
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    GlassUi.dp(context, 48), GlassUi.dp(context, 48)
                )
                setPadding(0, 0, 0, 0)
                background = VisualDecor.ripple(
                    context, 999,
                    VisualDecor.gradientDrawable(
                        context, palette.solidLight, palette.solid, 999
                    ),
                    rippleColor = Color.argb(64, 255, 255, 255)
                )
                isEnabled = !full
                alpha = if (full) 0.45f else 1f
                contentDescription = if (full) {
                    "Kuota akun ${service.name} penuh"
                } else {
                    "Tambah akun ${service.name}"
                }
                setOnClickListener { onAddAccount(service) }
                VisualDecor.pressScale(this, 0.94f)
            }
            card.addView(addBtn)
        }

        card.addView(
            faIcon(
                context,
                if (expanded) Fa.CHEVRON_DOWN else Fa.CHEVRON_RIGHT,
                12f,
                if (expanded) palette.tileInk else VisualDecor.mutedInk()
            ).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(
                        if (expanded) palette.tileBg
                        else VisualDecor.withAlpha(GlassUi.BORDER, 110)
                    )
                }
                layoutParams = LinearLayout.LayoutParams(
                    GlassUi.dp(context, 28), GlassUi.dp(context, 28)
                ).apply { setMargins(GlassUi.dp(context, 6), 0, 0, 0) }
                decorative()
            }
        )
        return card
    }

    /** Badge meta kecil pill (Kustom/Penuh) sewarna palet yang diberikan. */
    private fun metaBadge(
        context: Context,
        label: String,
        palette: VisualDecor.ServicePalette
    ): TextView = GlassUi.text(context, label, 11f, bold = true, color = palette.tileInk)
        .apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassUi.dp(context, 999).toFloat()
                setColor(palette.tileBg)
                setStroke(
                    GlassUi.dp(context, 1),
                    VisualDecor.withAlpha(palette.accent, 80)
                )
            }
            setPadding(
                GlassUi.dp(context, 8), GlassUi.dp(context, 2),
                GlassUi.dp(context, 8), GlassUi.dp(context, 2)
            )
            singleLineEllipsize()
            GlassUi.margins(this, GlassUi.dp(context, 8), 0, 0, 0)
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

    /**
     * Empty state akun: layanan [serviceName] belum punya akun. Isi
     * [serviceId] agar ilustrasinya sewarna layanan itu (opsional).
     */
    fun emptyAccounts(
        context: Context,
        serviceName: String,
        serviceId: String? = null,
        onAddAccount: (() -> Unit)? = null
    ): View = emptyState(
        context = context,
        glyph = Fa.CIRCLE_PLUS,
        title = "Belum ada akun",
        message = "Akun pertama untuk $serviceName bisa ditambah sekarang. " +
            "Sesi loginnya tersimpan terpisah dari akun lain.",
        actionLabel = if (onAddAccount != null) "Tambah akun" else null,
        onAction = onAddAccount,
        serviceId = serviceId
    )

    /**
     * Empty state generik: ilustrasi ikon besar dalam tile bercincin lembut,
     * judul, penjelasan singkat, dan tombol aksi gradasi aksen (hanya bila
     * [actionLabel] dan [onAction] diisi), di atas panel gradasi halus
     * berbingkai putus-putus. Isi [serviceId] untuk ilustrasi sewarna
     * layanan. Bisa dipakai ulang untuk keadaan kosong lain, mis. hasil
     * pencarian.
     */
    fun emptyState(
        context: Context,
        glyph: String,
        title: String,
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        brandsFont: Boolean = false,
        serviceId: String? = null
    ): View {
        val palette = serviceId?.let { VisualDecor.servicePalette(it) }
        val card = GlassUi.column(context).apply {
            layoutParams = GlassUi.matchWrap()
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    GlassUi.CARD,
                    VisualDecor.blend(
                        GlassUi.CARD,
                        palette?.tileBg ?: GlassUi.TILE_BG,
                        0.55f
                    )
                )
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassUi.dp(context, 20).toFloat()
                setStroke(
                    GlassUi.dp(context, 1),
                    palette?.let { VisualDecor.withAlpha(it.accent, 110) }
                        ?: GlassUi.BORDER,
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
            VisualDecor.emptyArt(context, glyph, brandsFont, serviceId)
        )
        card.addView(GlassUi.text(context, title, 16.5f, bold = true).apply {
            gravity = Gravity.CENTER
            GlassUi.margins(this, 0, GlassUi.dp(context, 14), 0, 0)
        })
        card.addView(
            GlassUi.text(
                context, message, 13.5f, bold = false,
                color = VisualDecor.mutedInk()
            ).apply {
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
                    background = VisualDecor.ripple(
                        context, 999,
                        VisualDecor.gradientDrawable(
                            context,
                            VisualDecor.blend(GlassUi.ACCENT, Color.WHITE, 0.14f),
                            GlassUi.ACCENT,
                            999
                        ),
                        rippleColor = Color.argb(64, 255, 255, 255)
                    )
                    contentDescription = actionLabel
                    GlassUi.margins(this, 0, GlassUi.dp(context, 16), 0, 0)
                    setOnClickListener { onAction() }
                    VisualDecor.pressScale(this, 0.97f)
                }
            )
        }
        return card
    }

    // ================= Pembantu internal =================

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
