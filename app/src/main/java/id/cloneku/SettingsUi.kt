package id.cloneku

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/**
 * Layar/dialog pengaturan premium CloneKu + dialog tambah/edit layanan kustom.
 *
 * Komponen murni presentasi: menerima [SettingsUiState] + [SettingsUiCallbacks]
 * sebagai parameter dan TIDAK mengakses Store. Warna selalu dibaca dari
 * [GlassUi] saat view dibangun (runtime), jadi panel mengikuti tema aktif
 * begitu dibangun ulang. Semua target sentuh >= 48dp.
 *
 * Ikon hanya memakai glif yang ada di subset font FA saat ini
 * (fa-solid-900 subset 19 glif) agar tidak muncul kotak tofu.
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
    private var themeOptions: List<Triple<SettingsThemeMode, LinearLayout, TextView>> = emptyList()
    private lateinit var sortValue: TextView
    private lateinit var filterValue: TextView
    private lateinit var proxySubtitle: TextView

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
        content.addView(header())
        content.addView(appearanceSection())
        content.addView(accountsSection())
        content.addView(customServicesSection())
        content.addView(securitySection())
        content.addView(aboutSection())
        content.addView(
            GlassUi.text(
                context,
                "Proxy mati secara default dan tidak ada kredensial tertanam di aplikasi.",
                12f, false, GlassUi.SUB
            ).apply {
                gravity = Gravity.CENTER
                GlassUi.margins(this, dp(8), dp(20), dp(8), 0)
            }
        )
    }

    // ---------- Header ----------

    private fun header(): View {
        val col = GlassUi.column(context).apply { layoutParams = GlassUi.matchWrap() }
        val titleRow = GlassUi.row(context).apply { layoutParams = GlassUi.matchWrap() }
        callbacks.onBack?.let { onBack ->
            val back = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                background = GlassUi.pill(context, active = false)
                isClickable = true
                isFocusable = true
                contentDescription = "Kembali"
                setOnClickListener { onBack() }
                addView(faIcon(context, Fa.CHEVRON_RIGHT, 15f, GlassUi.INK).apply {
                    rotation = 180f
                    layoutParams = FrameLayout.LayoutParams(dp(48), dp(48))
                })
            }
            titleRow.addView(back)
        }
        val titles = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (callbacks.onBack != null) setPadding(dp(12), 0, 0, 0)
        }
        titles.addView(GlassUi.text(context, "Pengaturan", 26f, bold = true))
        titles.addView(
            GlassUi.text(context, "Tema, akun, layanan kustom, proxy, dan data", 13f, false, GlassUi.SUB)
                .apply { GlassUi.margins(this, 0, dp(2), 0, 0) }
        )
        titleRow.addView(titles)
        col.addView(titleRow)
        return col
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
        val segmented = GlassUi.row(context).apply { layoutParams = GlassUi.matchWrap() }
        themeOptions = SettingsThemeMode.values().map { mode ->
            val label = GlassUi.text(context, mode.label, 14f, bold = true)
            val option = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                minimumHeight = dp(48)
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply {
                        if (mode != SettingsThemeMode.LIGHT) setMargins(dp(8), 0, 0, 0)
                    }
                addView(label)
                setOnClickListener {
                    if (state.themeMode != mode) {
                        state = state.copy(themeMode = mode)
                        restyleThemeOptions()
                        callbacks.onThemeModeChange(mode)
                    }
                }
            }
            segmented.addView(option)
            Triple(mode, option, label)
        }
        restyleThemeOptions()
        inner.addView(segmented)
        card.addView(inner)
        return section("Tampilan", card)
    }

    private fun restyleThemeOptions() {
        themeOptions.forEach { (mode, option, label) ->
            val active = mode == state.themeMode
            option.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(if (active) GlassUi.ACCENT else GlassUi.TILE_BG)
                if (!active) setStroke(dp(1), GlassUi.BORDER)
            }
            label.setTextColor(if (active) GlassUi.ACCENT_INK else GlassUi.INK)
            option.isSelected = active
            option.contentDescription = "Tema ${mode.label}" + if (active) ", terpilih" else ""
        }
    }

    // ---------- Akun ----------

    private fun accountsSection(): View {
        val card = sectionCard()
        sortValue = valueText(state.accountSort.label)
        card.addView(
            settingsRow(
                glyph = Fa.BARS,
                title = "Urutan akun",
                subtitle = "Berlaku di semua tab layanan",
                trailing = trailingValue(sortValue),
                onClick = {
                    showChoiceDialog(
                        context, "Urutan akun",
                        SettingsAccountSort.values().toList(), state.accountSort,
                        label = { it.label }, description = { it.description }
                    ) { picked ->
                        state = state.copy(accountSort = picked)
                        sortValue.text = picked.label
                        callbacks.onAccountSortChange(picked)
                    }
                }
            )
        )
        card.addView(divider())
        filterValue = valueText(state.accountFilter.label)
        card.addView(
            settingsRow(
                glyph = Fa.SEARCH,
                title = "Filter akun",
                subtitle = "Sembunyikan akun yang tidak cocok",
                trailing = trailingValue(filterValue),
                onClick = {
                    showChoiceDialog(
                        context, "Filter akun",
                        SettingsAccountFilter.values().toList(), state.accountFilter,
                        label = { it.label }, description = { it.description }
                    ) { picked ->
                        state = state.copy(accountFilter = picked)
                        filterValue.text = picked.label
                        callbacks.onAccountFilterChange(picked)
                    }
                }
            )
        )
        val note = if (state.accountCount > 0) "${state.accountCount} akun" else null
        return section("Akun", card, note)
    }

    // ---------- Layanan kustom ----------

    private fun customServicesSection(): View {
        val card = sectionCard()
        if (state.customServices.isEmpty()) {
            card.addView(
                GlassUi.text(
                    context,
                    "Belum ada layanan kustom. Situs apa pun di luar layanan bawaan " +
                        "bisa ditambah dan punya akun terpisah.",
                    13f, false, GlassUi.SUB
                ).apply {
                    layoutParams = GlassUi.matchWrap()
                    setPadding(dp(16), dp(14), dp(16), dp(4))
                }
            )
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
                glyphAccent = true,
                title = "Tambah layanan kustom",
                subtitle = "Nama bebas + alamat situs (http/https)",
                trailing = chevron(),
                onClick = { callbacks.onAddCustomService() }
            )
        )
        val note = if (state.customServices.isNotEmpty()) {
            "${state.customServices.size} layanan"
        } else null
        return section("Layanan kustom", card, note)
    }

    private fun customServiceRow(service: ServiceDef): View {
        val row = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            minimumHeight = dp(64)
            setPadding(dp(16), dp(10), dp(8), dp(10))
        }
        row.addView(iconTile(Fa.GLOBE))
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

        val edit = GlassUi.text(context, "Edit", 14f, bold = true, color = GlassUi.ACCENT).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            minimumWidth = dp(64)
            background = GlassUi.pill(context, active = false)
            isClickable = true
            isFocusable = true
            contentDescription = "Edit layanan ${service.name}"
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { callbacks.onEditCustomService(service) }
        }
        row.addView(edit)

        val delete = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                .apply { setMargins(dp(4), 0, 0, 0) }
            background = borderlessRipple(context)
            isClickable = true
            isFocusable = true
            contentDescription = "Hapus layanan ${service.name}"
            addView(faIcon(context, Fa.XMARK, 15f, dangerColor()).apply {
                layoutParams = FrameLayout.LayoutParams(dp(48), dp(48))
            })
            setOnClickListener { confirmDeleteCustomService(service) }
        }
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
        ThemeManager.dialog(context)
            .setTitle("Hapus layanan ${service.name}?")
            .setMessage(
                if (count == 0) {
                    "$accountPart, jadi tidak ada sesi yang hilang. " +
                        "Layanan bisa ditambah lagi kapan pun."
                } else {
                    "Layanan ini $accountPart akan dihapus permanen dari perangkat ini. " +
                        "Sesi login akun-akunnya tidak bisa dikembalikan."
                }
            )
            .setPositiveButton("Hapus") { _, _ -> callbacks.onDeleteCustomService(service) }
            .setNegativeButton("Batal", null)
            .create()
            .also { dialog ->
                dialog.show()
                ThemeManager.tintDialog(dialog)
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(dangerColor())
            }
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
            background = borderlessRipple(context)
            isClickable = true
            isFocusable = true
            contentDescription = "Pengaturan proxy"
            setOnClickListener { callbacks.onOpenProxySettings() }
        }
        proxyRow.addView(iconTile(Fa.SHIELD))
        val proxyTexts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, dp(8), 0)
        }
        proxyTexts.addView(GlassUi.text(context, "Proxy", 15f, bold = true))
        proxySubtitle = GlassUi.text(context, proxySubtitleText(), 13f, false, GlassUi.SUB).apply {
            GlassUi.margins(this, 0, dp(1), 0, 0)
        }
        proxyTexts.addView(proxySubtitle)
        proxyRow.addView(proxyTexts)
        val proxySwitch = Switch(context).apply {
            isChecked = state.proxyEnabled
            contentDescription = "Nyalakan atau matikan proxy"
            minimumHeight = dp(48)
            setOnCheckedChangeListener { _, checked ->
                if (checked != state.proxyEnabled) {
                    state = state.copy(proxyEnabled = checked)
                    proxySubtitle.text = proxySubtitleText()
                    callbacks.onToggleProxy(checked)
                }
            }
        }
        proxyRow.addView(proxySwitch)
        card.addView(proxyRow)
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = Fa.SHIELD,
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
                title = "Import file sync",
                subtitle = "Digabung (merge) dari perangkat lain",
                trailing = chevron(),
                onClick = { callbacks.onImportSync() }
            )
        )
        col.addView(section("Keamanan & data", card))
        col.addView(cookieWarning())
        return col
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
                setColor(GlassUi.TILE_BG)
                setStroke(dp(1), GlassUi.BORDER)
            }
            GlassUi.margins(this, 0, dp(12), 0, 0)
        }
        banner.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(4), LinearLayout.LayoutParams.MATCH_PARENT)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(2).toFloat()
                setColor(GlassUi.STAR)
            }
        })
        val texts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val titleRow = GlassUi.row(context)
        titleRow.addView(faIcon(context, Fa.COOKIE, 14f, GlassUi.TILE_INK))
        titleRow.addView(
            GlassUi.text(context, "File export & sync berisi cookie sesi aktif", 14f, bold = true)
                .apply { GlassUi.margins(this, dp(8), 0, 0, 0) }
        )
        texts.addView(titleRow)
        texts.addView(
            GlassUi.text(
                context,
                "Siapa pun yang memegang file itu bisa masuk sebagai akunmu tanpa password. " +
                    "Cookie tersimpan apa adanya (plaintext) di perangkat ini dan ikut ter-export, " +
                    "jadi simpan filenya seperti menyimpan kata sandi dan jangan kirim ke orang lain. " +
                    "Password proxy tidak pernah ikut file export/sync.",
                13f, false, GlassUi.INK
            ).apply {
                setLineSpacing(0f, 1.25f)
                GlassUi.margins(this, 0, dp(6), 0, 0)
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
            minimumHeight = dp(68)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        logoRow.addView(faIcon(context, Fa.CLONE, 22f, GlassUi.TILE_INK).apply {
            background = GlassUi.tile(context, 14)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        })
        val logoTexts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, 0, 0)
        }
        logoTexts.addView(GlassUi.text(context, "CloneKu", 17f, bold = true))
        logoTexts.addView(
            GlassUi.text(
                context,
                "Multi-akun WebView dengan isolasi cookie per akun",
                13f, false, GlassUi.SUB
            ).apply { GlassUi.margins(this, 0, dp(1), 0, 0) }
        )
        logoRow.addView(logoTexts)
        card.addView(logoRow)
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = null,
                title = "Versi",
                subtitle = null,
                trailing = valueText(state.appVersion.ifBlank { "—" }),
                onClick = null
            )
        )
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = null,
                title = "Package",
                subtitle = null,
                trailing = valueText(state.packageName),
                onClick = null
            )
        )
        card.addView(divider())
        card.addView(
            settingsRow(
                glyph = null,
                title = "Ikon",
                subtitle = "Font Awesome Free 6.5.2 (CC BY 4.0)",
                trailing = null,
                onClick = null
            )
        )
        return section("Tentang", card)
    }

    // ---------- Potongan bersama ----------

    private fun section(title: String, card: View, note: String? = null): View {
        val col = GlassUi.column(context).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, dp(24), 0, 0)
        }
        val labelRow = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            setPadding(dp(4), 0, dp(4), dp(8))
        }
        labelRow.addView(
            GlassUi.text(context, title, 13f, bold = true, color = GlassUi.SUB).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        if (note != null) {
            labelRow.addView(GlassUi.text(context, note, 13f, false, GlassUi.SUB))
        }
        col.addView(labelRow)
        col.addView(card)
        return col
    }

    private fun sectionCard(): LinearLayout = GlassUi.column(context).apply {
        layoutParams = GlassUi.matchWrap()
        background = GlassUi.card(context, 20)
        elevation = dp(2).toFloat()
    }

    private fun divider(): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, maxOf(1, dp(1) / 2)
        ).apply { setMargins(dp(16), 0, dp(16), 0) }
        setBackgroundColor(GlassUi.BORDER)
    }

    private fun iconTile(glyph: String, accent: Boolean = false): TextView =
        faIcon(context, glyph, 16f, if (accent) GlassUi.ACCENT_INK else GlassUi.TILE_INK).apply {
            background = if (accent) {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(12).toFloat()
                    setColor(GlassUi.ACCENT)
                }
            } else {
                GlassUi.tile(context, 12)
            }
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        }

    private fun valueText(value: String): TextView =
        GlassUi.text(context, value, 14f, bold = true, color = GlassUi.SUB).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

    private fun chevron(): View = faIcon(context, Fa.CHEVRON_RIGHT, 12f, GlassUi.SUB).apply {
        layoutParams = LinearLayout.LayoutParams(dp(24), dp(48))
    }

    private fun trailingValue(value: TextView): View = GlassUi.row(context).apply {
        addView(value)
        addView(chevron())
    }

    private fun settingsRow(
        glyph: String?,
        title: String,
        subtitle: String?,
        trailing: View?,
        onClick: (() -> Unit)?,
        glyphAccent: Boolean = false
    ): View {
        val row = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            minimumHeight = dp(60)
            setPadding(dp(16), dp(10), dp(12), dp(10))
            if (onClick != null) {
                background = borderlessRipple(context)
                isClickable = true
                isFocusable = true
                contentDescription = title
                setOnClickListener { onClick() }
            }
        }
        if (glyph != null) row.addView(iconTile(glyph, glyphAccent))
        val texts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (glyph != null) setPadding(dp(12), 0, dp(8), 0)
        }
        texts.addView(GlassUi.text(context, title, 15f, bold = true))
        if (subtitle != null) {
            texts.addView(
                GlassUi.text(context, subtitle, 13f, false, GlassUi.SUB)
                    .apply { GlassUi.margins(this, 0, dp(1), 0, 0) }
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
    ): AlertDialog {
        val panel = SettingsPanel(context, state, callbacks)
        val dialog = ThemeManager.dialog(context)
            .setView(panel.view)
            .setPositiveButton("Tutup", null)
            .create()
        dialog.show()
        dialog.window?.setBackgroundDrawable(
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassUi.dp(context, 24).toFloat()
                setColor(GlassUi.BG)
            }
        )
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(GlassUi.TILE_INK)
        return dialog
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
    ): AlertDialog = showCustomServiceDialog(context, service?.name, service?.url, onSave)

    fun showCustomServiceDialog(
        context: Context,
        initialName: String?,
        initialUrl: String?,
        onSave: (name: String, url: String) -> Unit
    ): AlertDialog {
        val isEdit = initialName != null || initialUrl != null
        fun dp(value: Int): Int = GlassUi.dp(context, value)

        val content = GlassUi.column(context).apply {
            setPadding(dp(24), dp(24), dp(24), dp(20))
        }

        // Kepala: tile + judul + subjudul.
        val head = GlassUi.row(context).apply { layoutParams = GlassUi.matchWrap() }
        head.addView(faIcon(context, Fa.GLOBE, 20f, GlassUi.TILE_INK).apply {
            background = GlassUi.tile(context, 14)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        })
        val headTexts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, 0, 0)
        }
        headTexts.addView(
            GlassUi.text(
                context,
                if (isEdit) "Edit layanan kustom" else "Tambah layanan kustom",
                19f, bold = true
            )
        )
        headTexts.addView(
            GlassUi.text(
                context,
                if (isEdit) {
                    "Akun tetap tersimpan. Bila host berubah, mungkin perlu login ulang."
                } else {
                    "Situs apa pun bisa jadi layanan dengan akun terpisah."
                },
                13f, false, GlassUi.SUB
            ).apply {
                setLineSpacing(0f, 1.25f)
                GlassUi.margins(this, 0, dp(2), 0, 0)
            }
        )
        head.addView(headTexts)
        content.addView(head)

        // Kolom nama.
        val nameInput = serviceInput(context, "Mis. Forum Komunitas").apply {
            id = View.generateViewId()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setText(initialName.orEmpty())
            setSelection(text.length)
        }
        val nameError = errorText(context)
        content.addView(fieldLabel(context, "Nama layanan", topDp = 20))
        content.addView(nameInput)
        content.addView(nameError)

        // Kolom URL.
        val urlInput = serviceInput(context, "Mis. contoh.com atau https://app.contoh.com").apply {
            id = View.generateViewId()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_DONE
            setText(initialUrl.orEmpty())
            setSelection(text.length)
        }
        nameInput.nextFocusDownId = urlInput.id
        nameInput.imeOptions = EditorInfo.IME_ACTION_NEXT
        val urlError = errorText(context)
        val httpWarning = GlassUi.text(
            context,
            "Alamat http tidak terenkripsi dan diblokir pengaturan keamanan aplikasi. " +
                "Gunakan https bila situsnya mendukung.",
            13f, false, dangerColor()
        ).apply {
            visibility = View.GONE
            setLineSpacing(0f, 1.25f)
            GlassUi.margins(this, dp(2), dp(6), dp(2), 0)
        }
        content.addView(fieldLabel(context, "Alamat situs (URL)", topDp = 16))
        content.addView(urlInput)
        content.addView(urlError)
        content.addView(httpWarning)
        content.addView(
            GlassUi.text(
                context,
                "Tanpa https:// juga boleh, ditambah otomatis. Hanya http/https yang diterima.",
                13f, false, GlassUi.SUB
            ).apply {
                setLineSpacing(0f, 1.25f)
                GlassUi.margins(this, dp(2), dp(6), dp(2), 0)
            }
        )

        fun refreshHttpWarning() {
            val raw = urlInput.text.toString().trim()
            httpWarning.visibility =
                if (raw.startsWith("http://", ignoreCase = true)) View.VISIBLE else View.GONE
        }
        refreshHttpWarning()
        nameInput.addTextChangedListener(clearErrorOnType(nameError))
        urlInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                urlError.visibility = View.GONE
                refreshHttpWarning()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        val dialog = ThemeManager.dialog(context)
            .setView(ScrollView(context).apply { addView(content) })
            .create()

        fun attemptSave() {
            when (val result = CustomServiceValidator.validate(
                nameInput.text.toString(),
                urlInput.text.toString()
            )) {
                is CustomServiceValidator.Result.Valid -> {
                    onSave(result.name, result.url)
                    dialog.dismiss()
                }
                is CustomServiceValidator.Result.Invalid -> {
                    val (errorView, input) = when (result.field) {
                        CustomServiceValidator.Field.NAME -> nameError to nameInput
                        CustomServiceValidator.Field.URL -> urlError to urlInput
                    }
                    errorView.text = result.message
                    errorView.visibility = View.VISIBLE
                    input.requestFocus()
                    input.setSelection(input.text.length)
                }
            }
        }
        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptSave()
                true
            } else false
        }

        // Tombol aksi.
        val buttons = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, dp(20), 0, 0)
        }
        buttons.addView(GlassUi.glassButton(context, "Batal").apply {
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { dialog.dismiss() }
        })
        buttons.addView(GlassUi.darkButton(context, if (isEdit) "Simpan" else "Tambah").apply {
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(12), 0, 0, 0) }
            setOnClickListener { attemptSave() }
        })
        content.addView(buttons)

        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(24).toFloat()
                    setColor(GlassUi.CARD)
                }
            )
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
        }
        (if (initialName.isNullOrBlank()) nameInput else urlInput).requestFocus()
        return dialog
    }

    private fun fieldLabel(context: Context, text: String, topDp: Int): TextView =
        GlassUi.text(context, text, 13f, bold = true).apply {
            GlassUi.margins(this, dp2(context, 2), dp2(context, topDp), 0, dp2(context, 6))
        }

    private fun serviceInput(context: Context, hintText: String): EditText =
        EditText(context).apply {
            layoutParams = GlassUi.matchWrap()
            hint = hintText
            setHintTextColor(GlassUi.SUB)
            setTextColor(GlassUi.INK)
            textSize = 15f
            isSingleLine = true
            minimumHeight = GlassUi.dp(context, 52)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = GlassUi.dp(context, 14).toFloat()
                setColor(GlassUi.TILE_BG)
                setStroke(GlassUi.dp(context, 1), GlassUi.BORDER)
            }
            setPadding(
                GlassUi.dp(context, 14), GlassUi.dp(context, 12),
                GlassUi.dp(context, 14), GlassUi.dp(context, 12)
            )
        }

    private fun errorText(context: Context): TextView =
        GlassUi.text(context, "", 13f, bold = true, color = dangerColor()).apply {
            visibility = View.GONE
            setLineSpacing(0f, 1.25f)
            GlassUi.margins(
                this, GlassUi.dp(context, 2), GlassUi.dp(context, 6),
                GlassUi.dp(context, 2), 0
            )
        }

    private fun clearErrorOnType(errorView: TextView): TextWatcher = object : TextWatcher {
        override fun afterTextChanged(s: Editable?) {
            errorView.visibility = View.GONE
        }
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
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

/** Dialog pilihan tunggal (sortir/filter) dengan penanda radio. */
private fun <T> showChoiceDialog(
    context: Context,
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    description: (T) -> String,
    onPick: (T) -> Unit
) {
    fun dp(value: Int): Int = GlassUi.dp(context, value)
    val column = GlassUi.column(context).apply {
        setPadding(dp(12), dp(8), dp(12), dp(8))
    }
    lateinit var dialog: AlertDialog
    options.forEach { option ->
        val isSelected = option == selected
        val row = GlassUi.row(context).apply {
            layoutParams = GlassUi.matchWrap()
            minimumHeight = dp(56)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = if (isSelected) {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(14).toFloat()
                    setColor(GlassUi.TILE_BG)
                }
            } else {
                borderlessRipple(context)
            }
            isClickable = true
            isFocusable = true
            contentDescription = label(option) + if (isSelected) ", terpilih" else ""
            setOnClickListener {
                dialog.dismiss()
                if (!isSelected) onPick(option)
            }
        }
        // Penanda radio: cincin + titik tengah bila terpilih.
        val radio = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(2), if (isSelected) GlassUi.ACCENT else GlassUi.SUB)
            }
            if (isSelected) {
                addView(View(context).apply {
                    layoutParams = FrameLayout.LayoutParams(dp(10), dp(10), Gravity.CENTER)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(GlassUi.ACCENT)
                    }
                })
            }
        }
        row.addView(radio)
        val texts = GlassUi.column(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(GlassUi.text(context, label(option), 15f, bold = isSelected))
        texts.addView(
            GlassUi.text(context, description(option), 13f, false, GlassUi.SUB)
                .apply { GlassUi.margins(this, 0, dp(1), 0, 0) }
        )
        row.addView(texts)
        column.addView(row)
    }
    dialog = ThemeManager.dialog(context)
        .setTitle(title)
        .setView(ScrollView(context).apply { addView(column) })
        .setNegativeButton("Batal", null)
        .create()
    dialog.show()
    ThemeManager.tintDialog(dialog)
}
