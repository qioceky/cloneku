package id.cloneku

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.graphics.ColorUtils

/**
 * Layar/dialog pengaturan premium CloneKu + dialog tambah/edit layanan kustom.
 *
 * Komponen murni presentasi: menerima [SettingsUiState] + [SettingsUiCallbacks]
 * sebagai parameter dan TIDAK mengakses Store. Warna selalu dibaca dari
 * [GlassUi] saat view dibangun (runtime), jadi panel mengikuti tema aktif
 * begitu dibangun ulang. Semua target sentuh >= 48dp.
 *
 * Ikon hanya memakai glif yang ada di subset font FA saat ini
 * (fa-solid-900 subset 19 glif) agar tidak muncul kotak tofu; ikon
 * matahari/bulan/sistem digambar sendiri lewat ChromeStrokeIcon.
 *
 * Bahasa visual v1.4.0: header hero gradien merek berisi ringkasan nyata
 * (jumlah akun/layanan kustom/status proxy), kepala grup berikon, dan
 * tile baris berwarna nada konteks (tampilan indigo, akun teal, layanan
 * kustom violet hemat, keamanan amber/merah lembut, data biru, tentang
 * abu) dari ChromeUi.Tone. Alur simpan/batal/validasi tidak berubah.
 */

// ---------- Pilihan pengaturan ----------

enum class SettingsThemeMode(val label: String) {
    LIGHT("Terang"),
    DARK("Gelap"),
    SYSTEM("Sistem")
}

/**
 * Opsi sortir — sengaja sejajar 1:1 dengan SortMode di AccountPrefs
 * (NAME↔NAMA, FAVORITES_FIRST↔FAVORIT_DULU, LAST_OPENED↔TERAKHIR_DIBUKA,
 * ACTIVE_SESSION_FIRST↔SESI_AKTIF_DULU) agar pemetaan integrasi trivial.
 */
enum class SettingsAccountSort(val label: String, val description: String) {
    NAME("Nama", "Abjad A–Z sesuai nama tampil akun"),
    FAVORITES_FIRST("Favorit dulu", "Akun berbintang di atas, lalu nama"),
    LAST_OPENED("Terakhir dibuka", "Yang baru dipakai di atas"),
    ACTIVE_SESSION_FIRST("Sesi aktif dulu", "Akun yang sudah login di atas")
}

/** Sejajar 1:1 dengan SessionFilter di AccountPrefs (ALL↔SEMUA, dst). */
enum class SettingsAccountFilter(val label: String, val description: String) {
    ALL("Semua", "Tampilkan seluruh akun"),
    WITH_SESSION("Sesi aktif", "Hanya akun yang sudah login"),
    WITHOUT_SESSION("Belum masuk", "Hanya akun yang belum login"),
    FAVORITES("Favorit", "Hanya akun berbintang")
}

/**
 * @param proxySummary ringkasan proxy untuk ditampilkan, mis.
 *   "proxy.contoh.com:8080". Host:port saja — jangan pernah isi
 *   username/password di sini.
 * @param customServiceAccountCounts jumlah akun per id layanan kustom,
 *   untuk teks konfirmasi hapus. Boleh kosong.
 */
data class SettingsUiState(
    val themeMode: SettingsThemeMode = SettingsThemeMode.SYSTEM,
    val accountSort: SettingsAccountSort = SettingsAccountSort.NAME,
    val accountFilter: SettingsAccountFilter = SettingsAccountFilter.ALL,
    val accountCount: Int = 0,
    val customServices: List<ServiceDef> = emptyList(),
    val customServiceAccountCounts: Map<String, Int> = emptyMap(),
    val proxyEnabled: Boolean = false,
    val proxySummary: String = "",
    val appVersion: String = "",
    val packageName: String = "id.cloneku"
)

data class SettingsUiCallbacks(
    val onThemeModeChange: (SettingsThemeMode) -> Unit = {},
    val onAccountSortChange: (SettingsAccountSort) -> Unit = {},
    val onAccountFilterChange: (SettingsAccountFilter) -> Unit = {},
    val onAddCustomService: () -> Unit = {},
    val onEditCustomService: (ServiceDef) -> Unit = {},
    /** Dipanggil sesudah pengguna mengonfirmasi dialog hapus bawaan panel. */
    val onDeleteCustomService: (ServiceDef) -> Unit = {},
    /**
     * Pengguna menggeser switch proxy ke keadaan [Boolean] yang diminta.
     * Bila permintaan tidak bisa dipenuhi (mis. host/port belum diisi),
     * pemanggil wajib memanggil [SettingsPanel.refresh] dengan state asli
     * agar switch kembali ke posisi yang benar.
     */
    val onToggleProxy: (Boolean) -> Unit = {},
    val onOpenProxySettings: () -> Unit = {},
    val onExportAllCookies: () -> Unit = {},
    val onImportAllCookies: () -> Unit = {},
    val onExportSync: () -> Unit = {},
    val onImportSync: () -> Unit = {},
    /** Non-null = tampilkan tombol kembali di header (mode layar penuh). */
    val onBack: (() -> Unit)? = null
)

/**
 * Panel pengaturan. Simpan instance-nya bila perlu [refresh] sesudah state
 * berubah dari luar (mis. proxy selesai diatur, layanan kustom berubah).
 */
class SettingsPanel(
    private val context: Context,
    initialState: SettingsUiState,
    private val callbacks: SettingsUiCallbacks
) {
    private var state: SettingsUiState = initialState
    private val content: LinearLayout = GlassUi.column(context)

    val view: ScrollView = ScrollView(context).apply {
        background = GlassUi.appBackground()
        isFillViewport = true
        addView(content.apply {
            layoutParams = GlassUi.matchWrap()
            setPadding(dp(16), dp(20), dp(16), dp(28))
        })
    }

    // Referensi untuk update di tempat tanpa membangun ulang panel.
    private var themeOptions: List<ThemeOption> = emptyList()
    private lateinit var sortChip: ChromeStatusChip
    private lateinit var filterChip: ChromeStatusChip
    private lateinit var proxySubtitle: TextView
    private var firstBuild = true

    private class ThemeOption(
        val mode: SettingsThemeMode,
        val option: LinearLayout,
        val label: TextView,
        val icon: ChromeStrokeIcon
    )

    init {
        rebuild()
    }

    /** Bangun ulang isi panel dari state baru, posisi scroll dipertahankan. */
    fun refresh(newState: SettingsUiState) {
        state = newState
        val scrollY = view.scrollY
        rebuild()
        view.post { view.scrollTo(0, scrollY) }
    }

    private fun dp(value: Int): Int = GlassUi.dp(context, value)

    private fun rebuild() {
        content.removeAllViews()
        val sections = listOf(
            header(),
            appearanceSection(),
            accountsSection(),
            customServicesSection(),
            securitySection(),
            aboutSection(),
            footerNote()
        )
        sections.forEach { content.addView(it) }
        // Masuk halus sekali saja; refresh() berikutnya tidak menganimasi
        // ulang agar perubahan state terasa seketika. Reduced-motion: diam.
        if (firstBuild && !ChromeUi.reducedMotion(context)) {
            sections.forEachIndexed { index, section ->
                section.alpha = 0f
                section.translationY = dp(10).toFloat()
                section.animate().alpha(1f).translationY(0f)
                    .setStartDelay(index * 45L)
                    .setDuration(240)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
        }
        firstBuild = false
    }

    private fun footerNote(): View {
        val row = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            gravity = Gravity.CENTER
            GlassUi.margins(this, dp(8), dp(24), dp(8), 0)
        }
        row.addView(
            faIcon(
                context, Fa.SHIELD, 12f,
                ChromeUi.toneInk(ChromeUi.Tone.AMBER)
            ).apply {
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        )
        row.addView(
            GlassUi.text(
                context,
                "Proxy mati secara default dan tidak ada kredensial tertanam di aplikasi.",
                12f, false, GlassUi.SUB
            ).apply {
                gravity = Gravity.CENTER
                GlassUi.margins(this, dp(6), 0, 0, 0)
            }
        )
        return row
    }

    // ---------- Header ----------

    /**
     * Header hero: gradien merek indigo -> violet (hemat, satu-satunya
     * permukaan gradien besar di layar ini), lingkaran dekoratif tembus
     * pandang, dan chip ringkasan dari state nyata — bukan hiasan kosong.
     */
    private fun header(): View {
        val hero = FrameLayout(context).apply {
            layoutParams = GlassUi.matchWrap()
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (ChromeUi.isDark()) {
                    intArrayOf(Color.parseColor("#3730A3"), Color.parseColor("#581C87"))
                } else {
                    intArrayOf(Color.parseColor("#4F46E5"), Color.parseColor("#6D28D9"))
                }
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
            }
            elevation = dp(3).toFloat()
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(24).toFloat())
                }
            }
        }
        // Lingkaran dekoratif; terpotong mengikuti sudut hero.
        hero.addView(View(context).apply {
            layoutParams = FrameLayout.LayoutParams(dp(150), dp(150), Gravity.TOP or Gravity.END)
                .apply { setMargins(0, -dp(62), -dp(48), 0) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(30, 255, 255, 255))
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        hero.addView(View(context).apply {
            layoutParams = FrameLayout.LayoutParams(dp(92), dp(92), Gravity.BOTTOM or Gravity.START)
                .apply { setMargins(-dp(34), 0, 0, -dp(44)) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(20, 255, 255, 255))
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })

        val inner = GlassUi.column(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(dp(20), dp(20), dp(20), dp(18))
        }

        val titleRow = GlassUi.row(context).apply { layoutParams = GlassUi.matchWrap() }
        callbacks.onBack?.let { onBack ->
            val back = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                    .apply { setMargins(0, 0, dp(12), 0) }
                background = ChromeUi.boundedRipple(
                    context,
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.argb(46, 255, 255, 255))
                    },
                    999,
                    rippleColor = Color.argb(70, 255, 255, 255)
                )
                isClickable = true
                isFocusable = true
                contentDescription = "Kembali"
                setOnClickListener { onBack() }
                addView(faIcon(context, Fa.CHEVRON_RIGHT, 15f, Color.WHITE).apply {
                    rotation = 180f
                    layoutParams = FrameLayout.LayoutParams(dp(48), dp(48))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
            }
            ChromeUi.pressScale(back)
            titleRow.addView(back)
        }
        if (callbacks.onBack == null) {
            titleRow.addView(FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(14).toFloat()
                    setColor(Color.argb(46, 255, 255, 255))
                    setStroke(dp(1), Color.argb(70, 255, 255, 255))
                }
                addView(faIcon(context, Fa.CLONE, 21f, Color.WHITE).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
            })
        }
        val titles = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, 0, 0)
        }
        titles.addView(
            GlassUi.text(context, "Pengaturan", 24f, bold = true, color = Color.WHITE).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        titles.addView(
            GlassUi.text(
                context,
                "Tema, akun, layanan kustom, proxy, dan data",
                13f, false, Color.argb(224, 255, 255, 255)
            ).apply {
                setLineSpacing(0f, 1.25f)
                GlassUi.margins(this, 0, dp(2), 0, 0)
            }
        )
        titleRow.addView(titles)
        inner.addView(titleRow)

        // Chip ringkasan: tiga kolom sama lebar agar muat di 320dp.
        val chips = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, dp(16), 0, 0)
        }
        chips.addView(heroChip(Fa.USER, "${state.accountCount} akun", first = true))
        chips.addView(heroChip(Fa.GLOBE, "${state.customServices.size} kustom"))
        val narrow = context.resources.configuration.screenWidthDp in 1 until 340
        chips.addView(
            heroChip(
                Fa.SHIELD,
                when {
                    narrow && state.proxyEnabled -> "Aktif"
                    narrow -> "Mati"
                    state.proxyEnabled -> "Proxy aktif"
                    else -> "Proxy mati"
                }
            ).apply {
                contentDescription =
                    if (state.proxyEnabled) "Proxy aktif" else "Proxy mati"
            }
        )
        inner.addView(chips)
        hero.addView(inner)
        return hero
    }

    private fun heroChip(glyph: String, label: String, first: Boolean = false): View =
        GlassUi.row(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { if (!first) setMargins(dp(8), 0, 0, 0) }
            gravity = Gravity.CENTER
            minimumHeight = dp(32)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(Color.argb(40, 255, 255, 255))
                setStroke(dp(1), Color.argb(56, 255, 255, 255))
            }
            addView(faIcon(context, glyph, 11f, Color.WHITE).apply {
                layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            addView(
                GlassUi.text(context, label, 12f, bold = true, color = Color.WHITE).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    GlassUi.margins(this, dp(5), 0, 0, 0)
                }
            )
        }

    // ---------- Tampilan ----------

    private fun appearanceSection(): View {
        val card = sectionCard()
        val inner = GlassUi.column(context).apply {
            layoutParams = GlassUi.matchWrap()
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }
        inner.addView(GlassUi.text(context, "Tema aplikasi", 15f, bold = true))
        inner.addView(
            GlassUi.text(
                context,
                "Sistem mengikuti tema terang/gelap perangkat.",
                13f, false, GlassUi.SUB
            ).apply { GlassUi.margins(this, 0, dp(2), 0, dp(12)) }
        )
        // Segmented control: rel tint indigo, pilihan aktif pill aksen.
        val segmented = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(ChromeUi.toneBg(ChromeUi.Tone.INDIGO))
            }
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        themeOptions = SettingsThemeMode.values().map { mode ->
            val iconKind = when (mode) {
                SettingsThemeMode.LIGHT -> ChromeStrokeIcon.Kind.SUN
                SettingsThemeMode.DARK -> ChromeStrokeIcon.Kind.MOON
                SettingsThemeMode.SYSTEM -> ChromeStrokeIcon.Kind.PHONE
            }
            val icon = ChromeStrokeIcon(context, iconKind, GlassUi.INK, 17)
            val label = GlassUi.text(context, mode.label, 14f, bold = true)
            val option = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                minimumHeight = dp(48)
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(icon.apply {
                    layoutParams = LinearLayout.LayoutParams(dp(17), dp(17))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
                addView(label.apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    GlassUi.margins(this, dp(6), 0, 0, 0)
                })
                setOnClickListener {
                    if (state.themeMode != mode) {
                        state = state.copy(themeMode = mode)
                        restyleThemeOptions()
                        callbacks.onThemeModeChange(mode)
                    }
                }
            }
            segmented.addView(option)
            ThemeOption(mode, option, label, icon)
        }
        restyleThemeOptions()
        inner.addView(segmented)
        card.addView(inner)
        return section("Tampilan", Fa.LAYER_GROUP, ChromeUi.Tone.INDIGO, card)
    }

    private fun restyleThemeOptions() {
        themeOptions.forEach { themeOption ->
            val active = themeOption.mode == state.themeMode
            themeOption.option.background = if (active) {
                ChromeUi.boundedRipple(
                    context,
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(999).toFloat()
                        setColor(GlassUi.ACCENT)
                    },
                    999,
                    rippleColor = Color.argb(64, 255, 255, 255)
                )
            } else {
                ChromeUi.boundedRipple(context, null, 999)
            }
            val fg = if (active) GlassUi.ACCENT_INK else GlassUi.INK
            themeOption.label.setTextColor(fg)
            themeOption.icon.setColor(fg)
            themeOption.option.isSelected = active
            themeOption.option.contentDescription =
                "Tema ${themeOption.mode.label}" + if (active) ", terpilih" else ""
        }
    }

    // ---------- Akun ----------

    private fun accountsSection(): View {
        val card = sectionCard()
        sortChip = ChromeStatusChip(
            context, state.accountSort.label, ChromeUi.Tone.TEAL, dot = false
        )
        card.addView(
            settingsRow(
                glyph = Fa.BARS,
                tone = ChromeUi.Tone.TEAL,
                title = "Urutan akun",
                subtitle = "Berlaku di semua tab layanan",
                trailing = trailingChip(sortChip),
                onClick = {
                    showChoiceDialog(
                        context, "Urutan akun",
                        SettingsAccountSort.values().toList(), state.accountSort,
                        label = { it.label }, description = { it.description }
                    ) { picked ->
                        state = state.copy(accountSort = picked)
                        sortChip.setLabel(picked.label)
                        callbacks.onAccountSortChange(picked)
                    }
                }
            )
        )
        card.addView(divider())
        filterChip = ChromeStatusChip(
            context, state.accountFilter.label, ChromeUi.Tone.TEAL, dot = false
        )
        card.addView(
            settingsRow(
                glyph = Fa.SEARCH,
                tone = ChromeUi.Tone.TEAL,
                title = "Filter akun",
                subtitle = "Sembunyikan akun yang tidak cocok",
                trailing = trailingChip(filterChip),
                onClick = {
                    showChoiceDialog(
                        context, "Filter akun",
                        SettingsAccountFilter.values().toList(), state.accountFilter,
                        label = { it.label }, description = { it.description }
                    ) { picked ->
                        state = state.copy(accountFilter = picked)
                        filterChip.setLabel(picked.label)
                        callbacks.onAccountFilterChange(picked)
                    }
                }
            )
        )
        val note = if (state.accountCount > 0) "${state.accountCount} akun" else null
        return section("Akun", Fa.USER, ChromeUi.Tone.TEAL, card, note)
    }

    // ---------- Layanan kustom ----------

    private fun customServicesSection(): View {
        val card = sectionCard()
        if (state.customServices.isEmpty()) {
            val empty = GlassUi.row(context).apply {
                layoutParams = GlassUi.matchWrap()
                setPadding(dp(16), dp(14), dp(16), dp(6))
            }
            empty.addView(
                ChromeUi.toneTile(
                    context, Fa.GLOBE, ChromeUi.Tone.VIOLET, sizeDp = 44, iconSp = 18f
                )
            )
            val emptyTexts = GlassUi.column(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(dp(12), 0, 0, 0)
            }
            emptyTexts.addView(
                GlassUi.text(context, "Belum ada layanan kustom", 15f, bold = true)
            )
            emptyTexts.addView(
                GlassUi.text(
                    context,
                    "Situs apa pun di luar layanan bawaan bisa ditambah " +
                        "dan punya akun terpisah.",
                    13f, false, GlassUi.SUB
                ).apply {
                    setLineSpacing(0f, 1.3f)
                    GlassUi.margins(this, 0, dp(2), 0, 0)
                }
            )
            empty.addView(emptyTexts)
            card.addView(empty)
        } else {
            state.customServices.forEachIndexed { index, service ->
                if (index > 0) card.addView(divider())
                card.addView(customServiceRow(service))
            }
            card.addView(divider())
        }
        card.addView(
            settingsRow(
                glyph = Fa.CIRCLE_PLUS,
                tone = ChromeUi.Tone.VIOLET,
                glyphFilled = true,
                title = "Tambah layanan kustom",
                subtitle = "Nama bebas + alamat situs (http/https)",
                trailing = chevron(),
                onClick = { callbacks.onAddCustomService() }
            )
        )
        val note = if (state.customServices.isNotEmpty()) {
            "${state.customServices.size} layanan"
        } else null
        return section("Layanan kustom", Fa.GLOBE, ChromeUi.Tone.VIOLET, card, note)
    }

    private fun customServiceRow(service: ServiceDef): View {
        val row = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            minimumHeight = dp(64)
            setPadding(dp(16), dp(10), dp(8), dp(10))
        }
        row.addView(ChromeUi.toneTile(context, Fa.GLOBE, ChromeUi.Tone.VIOLET))
        val texts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, dp(8), 0)
        }
        texts.addView(
            GlassUi.text(context, service.name, 15f, bold = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        texts.addView(
            GlassUi.text(context, service.url, 13f, false, GlassUi.SUB).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                GlassUi.margins(this, 0, dp(1), 0, 0)
            }
        )
        row.addView(texts)

        val edit = GlassUi.text(
            context, "Edit", 14f, bold = true,
            color = ChromeUi.toneInk(ChromeUi.Tone.VIOLET)
        ).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            minimumWidth = dp(64)
            background = ChromeUi.boundedRipple(
                context,
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(999).toFloat()
                    setColor(ChromeUi.toneBg(ChromeUi.Tone.VIOLET))
                },
                999
            )
            isClickable = true
            isFocusable = true
            contentDescription = "Edit layanan ${service.name}"
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { callbacks.onEditCustomService(service) }
        }
        ChromeUi.pressScale(edit)
        row.addView(edit)

        val delete = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                .apply { setMargins(dp(4), 0, 0, 0) }
            background = ChromeUi.boundedRipple(
                context,
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ChromeUi.toneBg(ChromeUi.Tone.RED))
                },
                999
            )
            isClickable = true
            isFocusable = true
            contentDescription = "Hapus layanan ${service.name}"
            addView(faIcon(context, Fa.XMARK, 14f, ChromeUi.toneInk(ChromeUi.Tone.RED)).apply {
                layoutParams = FrameLayout.LayoutParams(dp(48), dp(48))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            setOnClickListener { confirmDeleteCustomService(service) }
        }
        ChromeUi.pressScale(delete)
        row.addView(delete)
        return row
    }

    private fun confirmDeleteCustomService(service: ServiceDef) {
        val count = state.customServiceAccountCounts[service.id]
        val accountPart = when {
            count == null -> "beserta akun dan cookie tersimpannya"
            count == 0 -> "Layanan ini belum punya akun"
            else -> "beserta $count akun dan cookie tersimpannya"
        }
        PremiumDialog.danger(
            context,
            title = "Hapus layanan ${service.name}?",
            message = if (count == 0) {
                "$accountPart, jadi tidak ada sesi yang hilang. " +
                    "Layanan bisa ditambah lagi kapan pun."
            } else {
                "Layanan ini $accountPart akan dihapus permanen dari perangkat ini. " +
                    "Sesi login akun-akunnya tidak bisa dikembalikan."
            },
            primaryLabel = "Hapus",
            onPrimary = { callbacks.onDeleteCustomService(service) }
        )
    }

    // ---------- Keamanan & data ----------

    private fun securitySection(): View {
        val col = GlassUi.column(context).apply { layoutParams = GlassUi.matchWrap() }
        val card = sectionCard()

        // Proxy: switch + ketuk baris untuk mengatur host/port.
        val proxyRow = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            minimumHeight = dp(64)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = ChromeUi.boundedRipple(context, null, 20)
            isClickable = true
            isFocusable = true
            contentDescription = "Pengaturan proxy"
            setOnClickListener { callbacks.onOpenProxySettings() }
        }
        proxyRow.addView(ChromeUi.toneTile(context, Fa.SHIELD, ChromeUi.Tone.AMBER))
        val proxyTexts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, dp(8), 0)
        }
        proxyTexts.addView(GlassUi.text(context, "Proxy", 15f, bold = true))
        proxySubtitle = GlassUi.text(context, proxySubtitleText(), 13f, false, GlassUi.SUB).apply {
            GlassUi.margins(this, 0, dp(1), 0, 0)
        }
        restyleProxySubtitle()
        proxyTexts.addView(proxySubtitle)
        proxyRow.addView(proxyTexts)
        val proxySwitch = Switch(context).apply {
            isChecked = state.proxyEnabled
            contentDescription = "Nyalakan atau matikan proxy"
            minimumHeight = dp(48)
            minimumWidth = dp(52)
            showText = false
            // Switch premium: trek aksen saat aktif, abu netral saat mati.
            thumbTintList = ColorStateList(
                arrayOf(
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf()
                ),
                intArrayOf(Color.WHITE, Color.WHITE)
            )
            trackTintList = ColorStateList(
                arrayOf(
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf()
                ),
                intArrayOf(
                    GlassUi.ACCENT,
                    ColorUtils.setAlphaComponent(GlassUi.SUB, 120)
                )
            )
            setOnCheckedChangeListener { _, checked ->
                if (checked != state.proxyEnabled) {
                    state = state.copy(proxyEnabled = checked)
                    proxySubtitle.text = proxySubtitleText()
                    restyleProxySubtitle()
                    callbacks.onToggleProxy(checked)
                }
            }
        }
        proxyRow.addView(proxySwitch)
        card.addView(proxyRow)
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = Fa.HASHTAG,
                tone = ChromeUi.Tone.AMBER,
                title = "Atur host & port proxy",
                subtitle = "Proxy milikmu sendiri, tanpa kredensial tertanam",
                trailing = chevron(),
                onClick = { callbacks.onOpenProxySettings() }
            )
        )
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = Fa.COOKIE,
                tone = ChromeUi.Tone.RED,
                title = "Export cookie semua akun",
                subtitle = "Satu file JSON berisi sesi semua akun",
                trailing = chevron(),
                onClick = { callbacks.onExportAllCookies() }
            )
        )
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = Fa.COOKIE,
                tone = ChromeUi.Tone.RED,
                title = "Import cookie semua akun",
                subtitle = "Digabung (merge) ke akun yang cocok",
                trailing = chevron(),
                onClick = { callbacks.onImportAllCookies() }
            )
        )
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = Fa.CLONE,
                tone = ChromeUi.Tone.BLUE,
                title = "Export file sync",
                subtitle = "Akun, layanan kustom, dan cookie dalam satu file",
                trailing = chevron(),
                onClick = { callbacks.onExportSync() }
            )
        )
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = Fa.CLONE,
                tone = ChromeUi.Tone.BLUE,
                title = "Import file sync",
                subtitle = "Digabung (merge) dari perangkat lain",
                trailing = chevron(),
                onClick = { callbacks.onImportSync() }
            )
        )
        col.addView(section("Keamanan & data", Fa.SHIELD, ChromeUi.Tone.AMBER, card))
        col.addView(cookieWarning())
        return col
    }

    /** Subjudul proxy hijau tegas saat aktif, abu saat mati (default). */
    private fun restyleProxySubtitle() {
        if (state.proxyEnabled) {
            proxySubtitle.setTextColor(ChromeUi.toneInk(ChromeUi.Tone.GREEN))
            proxySubtitle.setTypeface(proxySubtitle.typeface, Typeface.BOLD)
        } else {
            proxySubtitle.setTextColor(GlassUi.SUB)
            proxySubtitle.setTypeface(proxySubtitle.typeface, Typeface.NORMAL)
        }
    }

    private fun proxySubtitleText(): String = when {
        state.proxyEnabled && state.proxySummary.isNotBlank() ->
            "Aktif · ${state.proxySummary}"
        state.proxyEnabled -> "Aktif"
        state.proxySummary.isNotBlank() -> "Mati (default) · ${state.proxySummary}"
        else -> "Mati (default) · koneksi langsung"
    }

    /**
     * Peringatan cookie: tegas soal risikonya, tetap rapi. Cookie memang
     * tersimpan plaintext dan ikut export/sync; password proxy tidak ikut.
     */
    private fun cookieWarning(): View {
        val banner = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(ChromeUi.toneBg(ChromeUi.Tone.RED))
                setStroke(dp(1), ColorUtils.setAlphaComponent(ChromeUi.toneSolid(ChromeUi.Tone.RED), 110))
            }
            GlassUi.margins(this, 0, dp(12), 0, 0)
        }
        banner.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(4), LinearLayout.LayoutParams.MATCH_PARENT)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(2).toFloat()
                setColor(ChromeUi.toneSolid(ChromeUi.Tone.RED))
            }
        })
        val texts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val titleRow = GlassUi.row(context)
        titleRow.addView(
            ChromeUi.toneTile(
                context, Fa.COOKIE, ChromeUi.Tone.RED,
                sizeDp = 30, iconSp = 14f, filled = true
            ).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(10).toFloat()
                    setColor(ChromeUi.toneSolid(ChromeUi.Tone.RED))
                }
            }
        )
        titleRow.addView(
            GlassUi.text(
                context,
                "File export & sync berisi cookie sesi aktif",
                14.5f, bold = true
            ).apply {
                setLineSpacing(0f, 1.25f)
                GlassUi.margins(this, dp(10), 0, 0, 0)
            }
        )
        texts.addView(titleRow)
        // Teks peringatan dipertahankan persis; frasa kunci ditebalkan agar
        // risiko plaintext tidak tenggelam oleh dekorasi.
        val body = "Siapa pun yang memegang file itu bisa masuk sebagai akunmu tanpa password. " +
            "Cookie tersimpan apa adanya (plaintext) di perangkat ini dan ikut ter-export, " +
            "jadi simpan filenya seperti menyimpan kata sandi dan jangan kirim ke orang lain. " +
            "Password proxy tidak pernah ikut file export/sync."
        val spanned = SpannableString(body)
        listOf(
            "bisa masuk sebagai akunmu tanpa password",
            "plaintext",
            "seperti menyimpan kata sandi"
        ).forEach { phrase ->
            val start = body.indexOf(phrase)
            if (start >= 0) {
                spanned.setSpan(
                    StyleSpan(Typeface.BOLD),
                    start, start + phrase.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        texts.addView(
            GlassUi.text(context, "", 13f, false, GlassUi.INK).apply {
                text = spanned
                setLineSpacing(0f, 1.35f)
                GlassUi.margins(this, 0, dp(8), 0, 0)
            }
        )
        banner.addView(texts)
        return banner
    }

    // ---------- Tentang ----------

    private fun aboutSection(): View {
        val card = sectionCard()
        val logoRow = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            minimumHeight = dp(72)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        logoRow.addView(FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(50), dp(50))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (ChromeUi.isDark()) {
                    intArrayOf(Color.parseColor("#4338CA"), Color.parseColor("#5B21B6"))
                } else {
                    intArrayOf(Color.parseColor("#4F46E5"), Color.parseColor("#6D28D9"))
                }
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(15).toFloat()
            }
            addView(faIcon(context, Fa.CLONE, 23f, Color.WHITE).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
        })
        val logoTexts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, 0, 0)
        }
        val nameRow = GlassUi.row(context)
        nameRow.addView(GlassUi.text(context, "CloneKu", 17f, bold = true))
        if (state.appVersion.isNotBlank()) {
            nameRow.addView(
                ChromeStatusChip(
                    context, "v${state.appVersion}", ChromeUi.Tone.INDIGO, dot = false
                ).view.apply { GlassUi.margins(this, dp(8), 0, 0, 0) }
            )
        }
        logoTexts.addView(nameRow)
        logoTexts.addView(
            GlassUi.text(
                context,
                "Multi-akun WebView dengan isolasi cookie per akun",
                13f, false, GlassUi.SUB
            ).apply {
                setLineSpacing(0f, 1.3f)
                GlassUi.margins(this, 0, dp(2), 0, 0)
            }
        )
        logoRow.addView(logoTexts)
        card.addView(logoRow)
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = Fa.HASHTAG,
                tone = ChromeUi.Tone.GRAY,
                title = "Versi",
                subtitle = null,
                trailing = valueChip(state.appVersion.ifBlank { "—" }),
                onClick = null
            )
        )
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = Fa.LAYER_GROUP,
                tone = ChromeUi.Tone.GRAY,
                title = "Package",
                subtitle = null,
                trailing = valueChip(state.packageName),
                onClick = null
            )
        )
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = Fa.STAR,
                tone = ChromeUi.Tone.GRAY,
                title = "Ikon",
                subtitle = "Font Awesome Free 6.5.2 (CC BY 4.0)",
                trailing = null,
                onClick = null
            )
        )
        return section("Tentang", Fa.ELLIPSIS, ChromeUi.Tone.GRAY, card)
    }

    // ---------- Potongan bersama ----------

    private fun section(
        title: String,
        glyph: String,
        tone: ChromeUi.Tone,
        card: View,
        note: String? = null
    ): View {
        val col = GlassUi.column(context).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, dp(26), 0, 0)
        }
        col.addView(ChromeUi.sectionHeader(context, glyph, tone, title, note))
        col.addView(card)
        return col
    }

    private fun sectionCard(): LinearLayout = GlassUi.column(context).apply {
        layoutParams = GlassUi.matchWrap()
        background = GlassUi.card(context, 20)
        elevation = dp(2).toFloat()
    }

    private fun divider(): View = ChromeUi.divider(context, insetStartDp = 68)

    private fun chevron(): View = faIcon(context, Fa.CHEVRON_RIGHT, 12f, GlassUi.SUB).apply {
        layoutParams = LinearLayout.LayoutParams(dp(24), dp(48))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun trailingChip(chip: ChromeStatusChip): View = GlassUi.row(context).apply {
        addView(chip.view)
        addView(chevron())
    }

    private fun valueChip(value: String): View =
        ChromeStatusChip(context, value, ChromeUi.Tone.GRAY, dot = false).view

    private fun settingsRow(
        glyph: String?,
        title: String,
        subtitle: String?,
        trailing: View?,
        onClick: (() -> Unit)?,
        tone: ChromeUi.Tone = ChromeUi.Tone.INDIGO,
        glyphFilled: Boolean = false
    ): View {
        val row = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            minimumHeight = dp(60)
            setPadding(dp(16), dp(10), dp(12), dp(10))
            if (onClick != null) {
                background = ChromeUi.boundedRipple(context, null, 20)
                isClickable = true
                isFocusable = true
                contentDescription = title
                setOnClickListener { onClick() }
            }
        }
        if (glyph != null) {
            row.addView(ChromeUi.toneTile(context, glyph, tone, filled = glyphFilled))
        }
        val texts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (glyph != null) setPadding(dp(12), 0, dp(8), 0)
        }
        texts.addView(GlassUi.text(context, title, 15f, bold = true))
        if (subtitle != null) {
            texts.addView(
                GlassUi.text(context, subtitle, 13f, false, GlassUi.SUB)
                    .apply {
                        setLineSpacing(0f, 1.3f)
                        GlassUi.margins(this, 0, dp(1), 0, 0)
                    }
            )
        }
        row.addView(texts)
        if (trailing != null) row.addView(trailing)
        return row
    }
}

object SettingsUi {

    /** Layar penuh: pasang [SettingsPanel.view] sebagai konten / di container. */
    fun buildPanel(
        context: Context,
        state: SettingsUiState,
        callbacks: SettingsUiCallbacks
    ): SettingsPanel = SettingsPanel(context, state, callbacks)

    /** Dialog pengaturan; panel di dalamnya tidak bisa di-refresh dari luar. */
    fun showDialog(
        context: Context,
        state: SettingsUiState,
        callbacks: SettingsUiCallbacks
    ): Dialog {
        val panel = SettingsPanel(context, state, callbacks)
        return PremiumDialog.content(
            context,
            content = panel.view,
            scrollable = false,
            contentPaddingDp = 0,
            surfaceColor = GlassUi.BG,
            wide = true,
            heightFraction = 0.92f,
            primaryLabel = "Tutup"
        )
    }

    /**
     * Dialog tambah/edit layanan kustom. [service] null = tambah,
     * non-null = edit dengan prefill nama + URL layanan itu.
     * [onSave] menerima nama + URL yang sudah divalidasi dan
     * dinormalisasi [CustomServiceValidator] (https ditambah bila perlu).
     */
    fun showCustomServiceDialog(
        context: Context,
        service: ServiceDef?,
        onSave: (name: String, url: String) -> Unit
    ): Dialog = showCustomServiceDialog(context, service?.name, service?.url, onSave)

    fun showCustomServiceDialog(
        context: Context,
        initialName: String?,
        initialUrl: String?,
        onSave: (name: String, url: String) -> Unit
    ): Dialog {
        val isEdit = initialName != null || initialUrl != null
        val httpWarning = GlassUi.text(
            context,
            "Alamat http tidak terenkripsi dan diblokir pengaturan keamanan aplikasi. " +
                "Gunakan https bila situsnya mendukung.",
            13f, false, dangerColor()
        ).apply {
            visibility = View.GONE
            setLineSpacing(0f, 1.25f)
            GlassUi.margins(this, GlassUi.dp(context, 2), GlassUi.dp(context, 10),
                GlassUi.dp(context, 2), 0)
        }
        fun refreshHttpWarning(url: String) {
            httpWarning.visibility =
                if (url.trim().startsWith("http://", ignoreCase = true)) View.VISIBLE
                else View.GONE
        }
        refreshHttpWarning(initialUrl.orEmpty())
        return PremiumDialog.input(
            context,
            title = if (isEdit) "Edit layanan kustom" else "Tambah layanan kustom",
            description = if (isEdit) {
                "Akun tetap tersimpan. Bila host berubah, mungkin perlu login ulang."
            } else {
                "Situs apa pun bisa jadi layanan dengan akun terpisah."
            },
            glyph = Fa.GLOBE,
            fields = listOf(
                PremiumDialog.Field(
                    label = "Nama layanan",
                    hint = "Mis. Forum Komunitas",
                    initial = initialName.orEmpty(),
                    inputType = InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_FLAG_CAP_WORDS
                ),
                PremiumDialog.Field(
                    label = "Alamat situs (URL)",
                    hint = "Mis. contoh.com atau https://app.contoh.com",
                    initial = initialUrl.orEmpty(),
                    inputType = InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_VARIATION_URI,
                    helperText = "Tanpa https:// juga boleh, ditambah otomatis. " +
                        "Hanya http/https yang diterima."
                )
            ),
            extraContent = httpWarning,
            primaryLabel = if (isEdit) "Simpan" else "Tambah",
            onValuesChanged = { values -> refreshHttpWarning(values[1]) },
            validate = { values ->
                when (val result = CustomServiceValidator.validate(values[0], values[1])) {
                    is CustomServiceValidator.Result.Valid -> emptyMap()
                    is CustomServiceValidator.Result.Invalid -> mapOf(
                        (if (result.field == CustomServiceValidator.Field.NAME) 0 else 1)
                            to result.message
                    )
                }
            },
            onSubmit = { values ->
                when (val result = CustomServiceValidator.validate(values[0], values[1])) {
                    is CustomServiceValidator.Result.Valid -> {
                        onSave(result.name, result.url)
                        true
                    }
                    is CustomServiceValidator.Result.Invalid -> false
                }
            }
        )
    }

}

// ---------- Pembantu berkas ----------

private fun dp2(context: Context, value: Int): Int = GlassUi.dp(context, value)

/** Warna bahaya yang tetap terbaca di kartu terang maupun gelap. */
private fun dangerColor(): Int =
    if (isDarkColor(GlassUi.CARD)) Color.parseColor("#FCA5A5")
    else Color.parseColor("#B91C1C")

private fun isDarkColor(color: Int): Boolean {
    val luminance = (0.299 * Color.red(color) +
        0.587 * Color.green(color) +
        0.114 * Color.blue(color)) / 255.0
    return luminance < 0.5
}

private fun borderlessRipple(context: Context): Drawable? {
    val attrs = context.obtainStyledAttributes(
        intArrayOf(android.R.attr.selectableItemBackgroundBorderless)
    )
    val drawable = attrs.getDrawable(0)
    attrs.recycle()
    return drawable
}

/** Dialog pilihan tunggal premium (sortir/filter). */
private fun <T> showChoiceDialog(
    context: Context,
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    description: (T) -> String,
    onPick: (T) -> Unit
) {
    PremiumDialog.choice(
        context,
        title = title,
        options = options.map { option ->
            PremiumDialog.Option(option, label(option), description(option))
        },
        selected = selected,
        notifyOnlyWhenChanged = true,
        onPick = onPick
    )
}
