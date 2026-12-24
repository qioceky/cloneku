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
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Kartu akun CloneKu yang diperkaya visualnya: avatar gradasi halus
 * sewarna layanan, badge sesi berhalo, bintang favorit berlingkaran
 * amber, dan tombol utama sewarna layanan.
 *
 * Gaya mengikuti Modern Minimal Soft: permukaan, border, teks, dan aksen
 * diambil dari [GlassUi] saat runtime; warna khas layanan dari
 * [VisualDecor.servicePalette] (ikut tema Terang/Gelap/Sistem); ikon dari
 * [Fa]. Tint semantik badge sesi punya varian terang/gelap.
 *
 * Komponen ini murni tampilan: tidak membaca Store dan tidak mengubah
 * [Account]. Pemanggil memasok status sesi (mis. `store.hasSession(acc)`),
 * waktu terakhir dibuka bila sudah dicatat, dan semua callback aksi.
 * Sesudah aksi yang mengubah data (favorit/ganti nama/hapus), pemanggil
 * me-render ulang daftar seperti pola MainActivity sekarang, sehingga
 * bintang, nama, dan contentDescription ikut segar.
 */
object AccountUi {

    /** True bila token runtime GlassUi sedang palet gelap. */
    private fun isDarkTheme(): Boolean = VisualDecor.isDark()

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
     * Susunan: avatar gradasi sewarna layanan + nama + layanan (bertitik
     * warna layanan) + bintang favorit, lalu badge status sesi berhalo +
     * label terakhir dibuka, lalu tombol utama "Buka" sewarna layanan dan
     * menu overflow (Ganti Nama, Favorit, Export Cookie Akun Ini, Import
     * Cookie ke Akun Ini, Hapus Akun — label sama seperti menu lama).
     * Kartu favorit berborder amber lembut agar terbaca sekilas.
     *
     * Di lebar 320dp (kartu ±288dp sesudah padding halaman 16dp) kolom nama
     * tetap ±148dp: nama/layanan/meta dipotong ellipsis satu baris, semua
     * target sentuh (bintang, Buka, overflow) minimal 48dp.
     *
     * @param hasSession true bila cookie sesi tersimpan (badge "Aktif"),
     *   false bila belum pernah masuk (badge "Belum masuk").
     * @param lastOpenedAt epoch millis terakhir dibuka; null/<=0 menyembunyikan
     *   labelnya.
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
        val palette = VisualDecor.servicePalette(service.id)

        val root = GlassUi.column(context).apply {
            layoutParams = GlassUi.matchWrap()
            elevation = GlassUi.dp(context, 2).toFloat()
            background = VisualDecor.gradientDrawable(
                context, GlassUi.CARD,
                VisualDecor.blend(GlassUi.CARD, palette.tileBg, 0.34f),
                20,
                strokeColor = if (account.favorite) {
                    VisualDecor.withAlpha(GlassUi.STAR, 150)
                } else {
                    GlassUi.BORDER
                }
            )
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
        nameColumn.addView(serviceLine(context, service, palette).apply {
            GlassUi.margins(this, 0, GlassUi.dp(context, 4), 0, 0)
        })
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
                singleLineText(context, label, 12f, bold = false, color = VisualDecor.mutedInk()).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    GlassUi.margins(this, GlassUi.dp(context, 10), 0, 0, 0)
                }
            )
        }
        root.addView(metaRow)

        // Baris aksi: Buka (utama sewarna layanan, melebar) + overflow 48dp.
        val actionRow = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, GlassUi.dp(context, 12), 0, 0)
        }
        actionRow.addView(
            openButton(context, displayName, palette, withIcon = true).apply {
                layoutParams = LinearLayout.LayoutParams(0, GlassUi.dp(context, 48), 1f)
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

    /** Baris nama layanan bertitik warna khas layanan di kirinya. */
    private fun serviceLine(
        context: Context,
        service: ServiceDef,
        palette: VisualDecor.ServicePalette
    ): LinearLayout = GlassUi.row(context).apply {
        layoutParams = GlassUi.matchWrap()
        addView(View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette.accent)
            }
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 7), GlassUi.dp(context, 7)
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        addView(
            singleLineText(context, service.name, 13f, bold = false, color = VisualDecor.mutedInk())
                .apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                    )
                    GlassUi.margins(this, GlassUi.dp(context, 7), 0, 0, 0)
                }
        )
    }

    /**
     * Tombol utama "Buka" gradasi warna solid layanan, teks putih,
     * target 48dp, umpan balik tekan hemat.
     */
    private fun openButton(
        context: Context,
        displayName: String,
        palette: VisualDecor.ServicePalette,
        withIcon: Boolean
    ): LinearLayout = GlassUi.iconButton(
        context,
        Fa.OPEN_EXTERNAL,
        "Buka",
        dark = true,
        iconSizeSp = 14f,
        labelSizeSp = 15f
    ).apply {
        minimumHeight = GlassUi.dp(context, 48)
        background = VisualDecor.ripple(
            context, 999,
            VisualDecor.gradientDrawable(
                context, palette.solidLight, palette.solid, 999
            ),
            rippleColor = Color.argb(64, 255, 255, 255)
        )
        if (!withIcon) {
            // Sel grid sempit: label saja agar tidak sesak.
            (getChildAt(0) as? View)?.visibility = View.GONE
            (getChildAt(1) as? TextView)?.let { label ->
                (label.layoutParams as? LinearLayout.LayoutParams)?.setMargins(0, 0, 0, 0)
            }
        }
        contentDescription = "Buka akun $displayName"
        VisualDecor.pressScale(this, 0.98f)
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
        val palette = VisualDecor.servicePalette(service.id)

        val root = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            elevation = GlassUi.dp(context, 2).toFloat()
            background = VisualDecor.gradientDrawable(
                context, GlassUi.CARD,
                VisualDecor.blend(GlassUi.CARD, palette.tileBg, 0.34f),
                20,
                strokeColor = if (account.favorite) {
                    VisualDecor.withAlpha(GlassUi.STAR, 150)
                } else {
                    GlassUi.BORDER
                }
            )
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
        root.addView(serviceLine(context, service, palette).apply {
            GlassUi.margins(this, 0, GlassUi.dp(context, 4), 0, 0)
        })
        root.addView(
            sessionBadge(context, hasSession).apply {
                GlassUi.margins(this, 0, GlassUi.dp(context, 10), 0, 0)
            }
        )
        root.addView(
            singleLineText(
                context,
                openedMetaLabel(lastOpenedAt, now) ?: "Belum pernah dibuka",
                12f, bold = false, color = VisualDecor.mutedInk()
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
            openButton(context, displayName, palette, withIcon = false).apply {
                layoutParams = LinearLayout.LayoutParams(0, GlassUi.dp(context, 48), 1f)
                setPadding(GlassUi.dp(context, 10), 0, GlassUi.dp(context, 10), 0)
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
     * Pasangan warna avatar (latar, tinta) sewarna layanan: semua akun
     * satu layanan berbagi keluarga warna yang sama (nomor/inisial yang
     * membedakan), dan tint-nya menyesuaikan tema terang/gelap. Parameter
     * [account] dipertahankan agar signature lama tidak berubah.
     */
    fun avatarColors(service: ServiceDef, account: Account): Pair<Int, Int> {
        val palette = VisualDecor.servicePalette(service.id)
        return palette.tileBg to palette.tileInk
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
            // Gradasi halus sewarna layanan + cincin aksen tipis.
            val palette = VisualDecor.servicePalette(service.id)
            background = VisualDecor.gradientDrawable(
                context, bg, palette.tileBgDeep, radiusDp,
                strokeColor = VisualDecor.withAlpha(
                    palette.accent, if (isDarkTheme()) 110 else 72
                )
            )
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
            // Favorit: bintang amber dalam lingkaran lembut; bukan favorit:
            // polos dengan ripple tanpa batas.
            background = if (favorite) {
                VisualDecor.ripple(
                    context, 999,
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(
                            Color.parseColor(
                                if (isDarkTheme()) "#3D2E12" else "#FEF3C7"
                            )
                        )
                        setStroke(
                            GlassUi.dp(context, 1),
                            VisualDecor.withAlpha(GlassUi.STAR, 110)
                        )
                    },
                    rippleColor = VisualDecor.withAlpha(GlassUi.STAR, 56)
                )
            } else {
                borderlessRipple(context)
            }
            VisualDecor.pressScale(this, 0.92f)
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
            background = VisualDecor.ripple(
                context, 16,
                VisualDecor.gradientDrawable(
                    context, GlassUi.CARD, GlassUi.TILE_BG, 16,
                    strokeColor = GlassUi.BORDER
                )
            )
            contentDescription = "Menu akun $displayName"
            VisualDecor.pressScale(this, 0.94f)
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
                setStroke(
                    GlassUi.dp(context, 1),
                    VisualDecor.withAlpha(dotColor, if (hasSession) 110 else 70)
                )
            }
            setPadding(
                GlassUi.dp(context, 9), GlassUi.dp(context, 4),
                GlassUi.dp(context, 9), GlassUi.dp(context, 4)
            )
            // Satu simpul aksesibilitas: "Status sesi: Aktif/Belum masuk".
            contentDescription = "Status sesi: $label"
            // Titik status berhalo: cincin lembut + inti jenuh (statis,
            // tanpa animasi berdenyut yang boros baterai).
            addView(android.widget.FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    GlassUi.dp(context, 13), GlassUi.dp(context, 13)
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                addView(View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(VisualDecor.withAlpha(dotColor, 64))
                    }
                    layoutParams = android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                    )
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
                addView(View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(dotColor)
                    }
                    layoutParams = android.widget.FrameLayout.LayoutParams(
                        GlassUi.dp(context, 7), GlassUi.dp(context, 7),
                        Gravity.CENTER
                    )
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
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

    /** Menu overflow akun sebagai lembar bawah premium. */
    private fun showAccountMenu(anchor: View, favorite: Boolean, actions: Actions) {
        PremiumDialog.bottomSheet(
            anchor.context,
            title = "Akun",
            subtitle = "Kelola akun ini",
            actions = listOf(
                PremiumDialog.SheetAction(
                    label = "Ganti Nama",
                    description = "Ubah nama tampil akun",
                    glyph = Fa.USER,
                    onClick = { actions.onRename() }
                ),
                PremiumDialog.SheetAction(
                    label = if (favorite) "Hapus dari Favorit" else "Jadikan Favorit",
                    description = if (favorite) "Tidak lagi ditandai bintang"
                    else "Ditandai bintang di daftar akun",
                    glyph = Fa.STAR,
                    onClick = { actions.onToggleFavorite() }
                ),
                PremiumDialog.SheetAction(
                    label = "Export Cookie Akun Ini",
                    description = "Simpan cookie sesi ke file",
                    glyph = Fa.COOKIE,
                    onClick = { actions.onExport() }
                ),
                PremiumDialog.SheetAction(
                    label = "Import Cookie ke Akun Ini",
                    description = "Gabung cookie dari file",
                    glyph = Fa.CIRCLE_PLUS,
                    onClick = { actions.onImport() }
                ),
                PremiumDialog.SheetAction(
                    label = "Hapus Akun",
                    description = "Akun dan cookie tersimpan dihapus",
                    glyph = Fa.XMARK,
                    destructive = true,
                    dividerBefore = true,
                    onClick = { actions.onDelete() }
                )
            )
        )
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
