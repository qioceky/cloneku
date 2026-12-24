package id.cloneku

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Kartu akun premium CloneKu v1.3.0 (lane 4 swarm).
 *
 * Gaya mengikuti Modern Minimal Soft yang sudah ada: permukaan, border, teks,
 * aksen, dan bintang diambil dari [GlassUi] saat runtime; ikon dari [Fa].
 * Warna lokal di file ini hanya dua hal yang memang tidak ada tokennya di
 * GlassUi: palet soft avatar (flat, terbatas, tanpa gradasi) dan tint
 * semantik badge sesi. Keduanya punya varian terang/gelap yang dipilih dari
 * luminansi token runtime GlassUi.BG saat kartu dibangun, jadi kartu ikut
 * tema Terang/Gelap v1.3.0 tanpa perlu tahu ThemeManager.
 *
 * Komponen ini murni tampilan: tidak membaca Store dan tidak mengubah
 * [Account]. Pemanggil memasok status sesi (mis. `store.hasSession(acc)`),
 * waktu terakhir dibuka bila sudah dicatat, dan semua callback aksi.
 * Sesudah aksi yang mengubah data (favorit/ganti nama/hapus), pemanggil
 * me-render ulang daftar seperti pola MainActivity sekarang, sehingga
 * bintang, nama, dan contentDescription ikut segar.
 */
object AccountUi {

    // Palet avatar: pasangan (latar soft, tinta gelap sekeluarga).
    // Flat dan terbatas (8) supaya daftar panjang tetap tenang; bukan
    // gradasi generik dan tidak memakai warna brand layanan.
    private val AVATAR_PALETTE: List<Pair<Int, Int>> = listOf(
        Color.parseColor("#EEF2FF") to Color.parseColor("#4338CA"), // indigo
        Color.parseColor("#E6F4F1") to Color.parseColor("#0F766E"), // teal
        Color.parseColor("#FEF3C7") to Color.parseColor("#92400E"), // amber
        Color.parseColor("#FDECEF") to Color.parseColor("#9F1239"), // rose
        Color.parseColor("#E0F2FE") to Color.parseColor("#075985"), // sky
        Color.parseColor("#E7F6EC") to Color.parseColor("#166534"), // hijau
        Color.parseColor("#FFF1E6") to Color.parseColor("#9A3412"), // peach
        Color.parseColor("#EEF1F6") to Color.parseColor("#475569")  // slate
    )

    // Varian gelap palet avatar: latar tint dalam, tinta pastel sekeluarga.
    private val AVATAR_PALETTE_DARK: List<Pair<Int, Int>> = listOf(
        Color.parseColor("#262B4A") to Color.parseColor("#A5B4FC"), // indigo
        Color.parseColor("#123B38") to Color.parseColor("#99F6E4"), // teal
        Color.parseColor("#3D2E12") to Color.parseColor("#FCD34D"), // amber
        Color.parseColor("#3F1D2B") to Color.parseColor("#FDA4AF"), // rose
        Color.parseColor("#14304A") to Color.parseColor("#7DD3FC"), // sky
        Color.parseColor("#173B26") to Color.parseColor("#86EFAC"), // hijau
        Color.parseColor("#3D2718") to Color.parseColor("#FDBA74"), // peach
        Color.parseColor("#2A3142") to Color.parseColor("#CBD5E1")  // slate
    )

    /** True bila token runtime GlassUi sedang palet gelap. */
    private fun isDarkTheme(): Boolean {
        val bg = GlassUi.BG
        val luminance = 0.299 * Color.red(bg) + 0.587 * Color.green(bg) + 0.114 * Color.blue(bg)
        return luminance < 128.0
    }

    /** Kumpulan callback aksi akun; semua aksi ini nyata ada di MainActivity. */
    private class Actions(
        val onOpen: () -> Unit,
        val onToggleFavorite: () -> Unit,
        val onRename: () -> Unit,
        val onDelete: () -> Unit,
        val onExport: () -> Unit,
        val onImport: () -> Unit
    )

    /**
     * Kartu akun varian daftar (lebar penuh).
     *
     * Susunan: avatar inisial/nomor + nama + nama layanan + bintang favorit,
     * lalu badge status sesi + label terakhir dibuka, lalu tombol utama
     * "Buka" dan menu overflow (Ganti Nama, Favorit, Export Cookie Akun Ini,
     * Import Cookie ke Akun Ini, Hapus Akun — label sama seperti menu lama).
     *
     * Di lebar 320dp (kartu ±288dp sesudah padding halaman 16dp) kolom nama
     * tetap ±148dp: nama/layanan/meta dipotong ellipsis satu baris, semua
     * target sentuh (bintang, Buka, overflow) minimal 48dp.
     *
     * @param hasSession true bila cookie sesi tersimpan (badge "Aktif"),
     *   false bila belum pernah masuk (badge "Belum masuk").
     * @param lastOpenedAt epoch millis terakhir dibuka; null/<=0 menyembunyikan
     *   labelnya. Belum ada field-nya di [Account], jadi opsional.
     * @param now epoch millis "sekarang" untuk label relatif; bisa diisi
     *   pemanggil agar satu render daftar memakai acuan waktu yang sama.
     */
    fun card(
        context: Context,
        service: ServiceDef,
        account: Account,
        hasSession: Boolean,
        lastOpenedAt: Long? = null,
        now: Long = System.currentTimeMillis(),
        onOpen: () -> Unit,
        onToggleFavorite: () -> Unit,
        onRename: () -> Unit,
        onDelete: () -> Unit,
        onExport: () -> Unit,
        onImport: () -> Unit
    ): View {
        val actions = Actions(onOpen, onToggleFavorite, onRename, onDelete, onExport, onImport)
        val displayName = account.displayName(service.name)

        val root = GlassUi.column(context).apply {
            layoutParams = GlassUi.matchWrap()
            elevation = GlassUi.dp(context, 2).toFloat()
            background = GlassUi.card(context, 20)
            setPadding(
                GlassUi.dp(context, 16), GlassUi.dp(context, 14),
                GlassUi.dp(context, 16), GlassUi.dp(context, 14)
            )
            GlassUi.margins(this, 0, 0, 0, GlassUi.dp(context, 10))
        }

        // Baris identitas: avatar | nama + layanan | bintang.
        val identityRow = GlassUi.row(context).apply { layoutParams = GlassUi.matchWrap() }
        identityRow.addView(avatarView(context, service, account, sizeDp = 48, radiusDp = 16))
        val nameColumn = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(GlassUi.dp(context, 12), 0, GlassUi.dp(context, 4), 0)
        }
        nameColumn.addView(singleLineText(context, displayName, 16f, bold = true, color = GlassUi.INK))
        nameColumn.addView(
            singleLineText(context, service.name, 13f, bold = false, color = GlassUi.SUB).apply {
                GlassUi.margins(this, 0, GlassUi.dp(context, 3), 0, 0)
            }
        )
        identityRow.addView(nameColumn)
        identityRow.addView(starButton(context, displayName, account.favorite, actions.onToggleFavorite))
        root.addView(identityRow)

        // Baris meta: badge sesi + terakhir dibuka (bila ada).
        val metaRow = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, GlassUi.dp(context, 12), 0, 0)
        }
        metaRow.addView(sessionBadge(context, hasSession))
        openedMetaLabel(lastOpenedAt, now)?.let { label ->
            metaRow.addView(
                singleLineText(context, label, 12f, bold = false, color = GlassUi.SUB).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    GlassUi.margins(this, GlassUi.dp(context, 10), 0, 0, 0)
                }
            )
        }
        root.addView(metaRow)

        // Baris aksi: Buka (utama, melebar) + overflow 48dp.
        val actionRow = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, GlassUi.dp(context, 12), 0, 0)
        }
        actionRow.addView(
            GlassUi.iconButton(
                context, Fa.OPEN_EXTERNAL, "Buka", dark = true,
                iconSizeSp = 14f, labelSizeSp = 15f
            ).apply {
                layoutParams = LinearLayout.LayoutParams(0, GlassUi.dp(context, 48), 1f)
                minimumHeight = GlassUi.dp(context, 48)
                contentDescription = "Buka akun $displayName"
                setOnClickListener { actions.onOpen() }
            }
        )
        actionRow.addView(
            overflowButton(context, displayName).apply {
                GlassUi.margins(this, GlassUi.dp(context, 10), 0, 0, 0)
                setOnClickListener { anchor ->
                    showAccountMenu(anchor, account.favorite, actions)
                }
            }
        )
        root.addView(actionRow)
        return root
    }

    /**
     * Kartu akun varian grid ringkas (untuk 2 kolom).
     *
     * Isi sama dengan [card] tetapi ditumpuk vertikal: avatar + bintang,
     * nama (maks 2 baris), layanan, badge sesi, label terakhir dibuka
     * (selalu tampil; "Belum pernah dibuka" bila [lastOpenedAt] kosong,
     * supaya tinggi sel seragam), lalu Buka + overflow.
     *
     * Pemanggil mengatur lebar sel (mis. LayoutParams(0, MATCH_PARENT, 1f)
     * di dalam baris) dan jarak antar sel; kartu ini tidak memasang margin.
     * Bila tinggi sel direntangkan pemanggil, spacer fleksibel di dalam
     * kartu mendorong baris aksi ke bawah sehingga tombol antar sel sejajar.
     * Di sel ±139dp (layar 320dp, 2 kolom) tombol Buka memakai label saja
     * tanpa ikon agar tidak sesak; overflow tetap 48dp.
     */
    fun gridCard(
        context: Context,
        service: ServiceDef,
        account: Account,
        hasSession: Boolean,
        lastOpenedAt: Long? = null,
        now: Long = System.currentTimeMillis(),
        onOpen: () -> Unit,
        onToggleFavorite: () -> Unit,
        onRename: () -> Unit,
        onDelete: () -> Unit,
        onExport: () -> Unit,
        onImport: () -> Unit
    ): View {
        val actions = Actions(onOpen, onToggleFavorite, onRename, onDelete, onExport, onImport)
        val displayName = account.displayName(service.name)

        val root = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            elevation = GlassUi.dp(context, 2).toFloat()
            background = GlassUi.card(context, 20)
            setPadding(
                GlassUi.dp(context, 12), GlassUi.dp(context, 12),
                GlassUi.dp(context, 12), GlassUi.dp(context, 12)
            )
        }

        val topRow = GlassUi.row(context).apply { layoutParams = GlassUi.matchWrap() }
        topRow.addView(avatarView(context, service, account, sizeDp = 44, radiusDp = 15))
        topRow.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        topRow.addView(starButton(context, displayName, account.favorite, actions.onToggleFavorite))
        root.addView(topRow)

        root.addView(
            GlassUi.text(context, displayName, 15f, bold = true, color = GlassUi.INK).apply {
                layoutParams = GlassUi.matchWrap()
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                GlassUi.margins(this, 0, GlassUi.dp(context, 10), 0, 0)
            }
        )
        root.addView(
            singleLineText(context, service.name, 13f, bold = false, color = GlassUi.SUB).apply {
                GlassUi.margins(this, 0, GlassUi.dp(context, 3), 0, 0)
            }
        )
        root.addView(
            sessionBadge(context, hasSession).apply {
                GlassUi.margins(this, 0, GlassUi.dp(context, 10), 0, 0)
            }
        )
        root.addView(
            singleLineText(
                context,
                openedMetaLabel(lastOpenedAt, now) ?: "Belum pernah dibuka",
                12f, bold = false, color = GlassUi.SUB
            ).apply {
                GlassUi.margins(this, 0, GlassUi.dp(context, 6), 0, 0)
            }
        )

        // Spacer: menyerap sisa tinggi sel grid agar aksi sejajar di bawah.
        root.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })

        val actionRow = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, GlassUi.dp(context, 12), 0, 0)
        }
        actionRow.addView(
            GlassUi.darkButton(context, "Buka").apply {
                layoutParams = LinearLayout.LayoutParams(0, GlassUi.dp(context, 48), 1f)
                minimumHeight = GlassUi.dp(context, 48)
                minimumWidth = 0
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
                setPadding(GlassUi.dp(context, 10), 0, GlassUi.dp(context, 10), 0)
                contentDescription = "Buka akun $displayName"
                setOnClickListener { actions.onOpen() }
            }
        )
        actionRow.addView(
            overflowButton(context, displayName).apply {
                GlassUi.margins(this, GlassUi.dp(context, 8), 0, 0, 0)
                setOnClickListener { anchor ->
                    showAccountMenu(anchor, account.favorite, actions)
                }
            }
        )
        root.addView(actionRow)
        return root
    }

    /**
     * Teks avatar: nomor akun bila nama masih bawaan ("1", "2", … — identitas
     * paling membedakan antar akun sejenis), atau inisial maks 2 huruf dari
     * nama kustom. Nama kustom tanpa huruf/angka memakai karakter pertamanya.
     */
    fun avatarText(service: ServiceDef, account: Account): String {
        if (account.nameOverride.isBlank()) return account.number.toString()
        val initials = account.nameOverride.trim()
            .split(Regex("\\s+"))
            .mapNotNull { word -> word.firstOrNull { it.isLetterOrDigit() } }
            .take(2)
            .joinToString("") { it.uppercaseChar().toString() }
        return initials.ifEmpty {
            account.nameOverride.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        }
    }

    /**
     * Pasangan warna avatar (latar, tinta), deterministik dari id layanan +
     * nama tampil: akun yang sama selalu berwarna sama di semua render dan
     * keluarga warnanya sama di tema terang/gelap (hanya tint-nya menyesuaikan),
     * akun senama di layanan berbeda cenderung berbeda. Hash FNV-1a dipakai
     * eksplisit agar tidak bergantung pada implementasi hashCode runtime.
     */
    fun avatarColors(service: ServiceDef, account: Account): Pair<Int, Int> {
        val seed = service.id + "|" + account.displayName(service.name).lowercase(Locale.US)
        var hash = -2128831035 // offset basis FNV-1a 32-bit (0x811C9DC5)
        for (ch in seed) {
            hash = hash xor ch.code
            hash *= 16777619 // prima FNV 32-bit; overflow Int memang disengaja
        }
        val palette = if (isDarkTheme()) AVATAR_PALETTE_DARK else AVATAR_PALETTE
        return palette[(hash and Int.MAX_VALUE) % palette.size]
    }

    /**
     * Label relatif Indonesia untuk waktu terakhir dibuka, tanpa awalan:
     * "baru saja", "5 mnt lalu", "3 jam lalu", "kemarin", "3 hari lalu",
     * "2 minggu lalu", atau tanggal "12 Des 2026" untuk yang lebih lama.
     * "kemarin"/hari dihitung per hari kalender, bukan kelipatan 24 jam.
     * Mengembalikan null bila [lastOpenedAt] null/<=0 (belum pernah dibuka).
     */
    fun relativeOpenedLabel(
        lastOpenedAt: Long?,
        now: Long = System.currentTimeMillis()
    ): String? {
        if (lastOpenedAt == null || lastOpenedAt <= 0L) return null
        val diffMs = now - lastOpenedAt
        if (diffMs < 60_000L) return "baru saja" // termasuk jam perangkat mundur
        val minutes = diffMs / 60_000L
        if (minutes < 60L) return "$minutes mnt lalu"
        val calendarDays = (startOfDay(now) - startOfDay(lastOpenedAt)) / 86_400_000L
        if (calendarDays == 1L) return "kemarin"
        val hours = diffMs / 3_600_000L
        if (hours < 24L) return "$hours jam lalu"
        if (calendarDays in 2L..6L) return "$calendarDays hari lalu"
        if (calendarDays in 7L..29L) return "${calendarDays / 7L} minggu lalu"
        return SimpleDateFormat("d MMM yyyy", Locale("in", "ID")).format(Date(lastOpenedAt))
    }

    /** Label meta siap tampil: "Baru saja dibuka" / "Dibuka 5 mnt lalu" / dst. */
    private fun openedMetaLabel(lastOpenedAt: Long?, now: Long): String? =
        relativeOpenedLabel(lastOpenedAt, now)?.let { relative ->
            if (relative == "baru saja") "Baru saja dibuka" else "Dibuka $relative"
        }

    private fun startOfDay(epochMs: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = epochMs
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun avatarView(
        context: Context,
        service: ServiceDef,
        account: Account,
        sizeDp: Int,
        radiusDp: Int
    ): TextView {
        val (bg, ink) = avatarColors(service, account)
        val label = avatarText(service, account)
        return TextView(context).apply {
            text = label
            // Nomor akun bisa 3–4 digit (Muse maks 1.000): kecilkan agar muat.
            textSize = when {
                label.length <= 2 -> 17f
                label.length == 3 -> 14f
                else -> 12f
            }
            setTextColor(ink)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassUi.dp(context, radiusDp).toFloat()
                setColor(bg)
                setStroke(GlassUi.dp(context, 1), GlassUi.BORDER)
            }
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, sizeDp), GlassUi.dp(context, sizeDp)
            )
            // Dekoratif: nama akun di sebelahnya sudah dibacakan TalkBack.
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    private fun starButton(
        context: Context,
        displayName: String,
        favorite: Boolean,
        onToggleFavorite: () -> Unit
    ): TextView {
        // Font FA yang dibundel hanya solid: favorit = amber penuh,
        // bukan favorit = abu pudar, agar keadaan terbaca sekilas.
        val color = if (favorite) {
            GlassUi.STAR
        } else {
            Color.argb(115, Color.red(GlassUi.SUB), Color.green(GlassUi.SUB), Color.blue(GlassUi.SUB))
        }
        return faIcon(context, Fa.STAR, 18f, color).apply {
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 48), GlassUi.dp(context, 48)
            )
            setPadding(0, 0, 0, 0)
            background = borderlessRipple(context)
            isClickable = true
            isFocusable = true
            contentDescription = if (favorite) {
                "Hapus dari favorit: $displayName"
            } else {
                "Jadikan favorit: $displayName"
            }
            setOnClickListener { onToggleFavorite() }
        }
    }

    private fun overflowButton(context: Context, displayName: String): LinearLayout =
        GlassUi.iconButton(context, Fa.ELLIPSIS, null, dark = false, iconSizeSp = 16f).apply {
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 48), GlassUi.dp(context, 48)
            )
            minimumWidth = GlassUi.dp(context, 48)
            minimumHeight = GlassUi.dp(context, 48)
            setPadding(0, 0, 0, 0)
            contentDescription = "Menu akun $displayName"
        }

    private fun sessionBadge(context: Context, hasSession: Boolean): LinearLayout {
        // Hijau soft = sesi tersimpan/aktif, abu soft = belum masuk;
        // tint mengikuti tema runtime GlassUi (terang/gelap).
        val dark = isDarkTheme()
        val bg = Color.parseColor(
            when {
                hasSession && dark -> "#173B26"
                hasSession -> "#E7F6EC"
                dark -> "#2A3142"
                else -> "#EEF1F6"
            }
        )
        val ink = Color.parseColor(
            when {
                hasSession && dark -> "#86EFAC"
                hasSession -> "#166534"
                dark -> "#A3ABC0"
                else -> "#5B6478"
            }
        )
        val dotColor = Color.parseColor(
            when {
                hasSession && dark -> "#4ADE80"
                hasSession -> "#16A34A"
                dark -> "#7C869C"
                else -> "#9AA3B5"
            }
        )
        val label = if (hasSession) "Aktif" else "Belum masuk"
        return GlassUi.row(context).apply {
            layoutParams = GlassUi.wrapWrap()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassUi.dp(context, 999).toFloat()
                setColor(bg)
            }
            setPadding(
                GlassUi.dp(context, 9), GlassUi.dp(context, 4),
                GlassUi.dp(context, 9), GlassUi.dp(context, 4)
            )
            // Satu simpul aksesibilitas: "Status sesi: Aktif/Belum masuk".
            contentDescription = "Status sesi: $label"
            addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    GlassUi.dp(context, 7), GlassUi.dp(context, 7)
                )
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(dotColor)
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            addView(
                GlassUi.text(context, label, 12f, bold = true, color = ink).apply {
                    layoutParams = GlassUi.wrapWrap()
                    includeFontPadding = false
                    GlassUi.margins(this, GlassUi.dp(context, 6), 0, 0, 0)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            )
        }
    }

    private fun singleLineText(
        context: Context,
        value: String,
        sizeSp: Float,
        bold: Boolean,
        color: Int
    ): TextView = GlassUi.text(context, value, sizeSp, bold, color).apply {
        layoutParams = GlassUi.matchWrap()
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
    }

    /** Menu overflow; label persis menu akun lama di MainActivity. */
    private fun showAccountMenu(anchor: View, favorite: Boolean, actions: Actions) {
        val menu = PopupMenu(anchor.context, anchor)
        menu.menu.add("Ganti Nama")
        menu.menu.add(if (favorite) "Hapus dari Favorit" else "Jadikan Favorit")
        menu.menu.add("Export Cookie Akun Ini")
        menu.menu.add("Import Cookie ke Akun Ini")
        menu.menu.add("Hapus Akun")
        menu.setOnMenuItemClickListener { item ->
            when (item.title.toString()) {
                "Ganti Nama" -> actions.onRename()
                "Jadikan Favorit", "Hapus dari Favorit" -> actions.onToggleFavorite()
                "Export Cookie Akun Ini" -> actions.onExport()
                "Import Cookie ke Akun Ini" -> actions.onImport()
                "Hapus Akun" -> actions.onDelete()
            }
            true
        }
        menu.show()
    }

    /** Ripple tanpa batas untuk target ikon polos (bintang). */
    private fun borderlessRipple(context: Context): Drawable? {
        val attrs = context.obtainStyledAttributes(
            intArrayOf(android.R.attr.selectableItemBackgroundBorderless)
        )
        return try {
            attrs.getDrawable(0)
        } finally {
            attrs.recycle()
        }
    }
}
