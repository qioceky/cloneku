package id.cloneku

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat

/**
 * Navigasi bawah floating pill + search bar CloneKu, diperkaya visualnya:
 * permukaan gradasi halus, indikator tab aktif gradasi aksen, badge solid,
 * dan ikon pencarian dalam tile yang menyala saat fokus.
 *
 * Gaya mengikuti Modern Minimal Soft yang sudah ada ([GlassUi]): kartu putih,
 * border tipis, satu aksen indigo [GlassUi.ACCENT] (#4F46E5). File ini hanya
 * komponen tampilan — state tab, pencarian, dan debounce tetap milik pemanggil
 * (MainActivity). Tidak ada library tambahan.
 *
 * Pemetaan tab (sama persis dengan MainActivity v1.2.0):
 *  - [ServiceCategory.AI]     -> "AI"           (layanan kategori AI)
 *  - [ServiceCategory.SOCIAL] -> "Media Sosial" (layanan kategori SOCIAL)
 *  - [ServiceCategory.CUSTOM] -> "Akun"         (SEMUA layanan, fokus daftar
 *    akun — bukan hanya layanan custom; lihat filter renderList()).
 */
object NavUi {

    /**
     * Warna teks/ikon tab non-aktif & hint, dibaca runtime agar ikut tema
     * Terang/Gelap (konstanta terang lama jeblok kontrasnya di tema gelap)
     * dan tetap >= 4.5:1 untuk label kecil.
     */
    private fun inactiveInk(): Int = VisualDecor.mutedInk()

    /** Tinggi visual navbar (padding 6 + tab 56 + padding 6), belum margin/inset. */
    const val NAV_HEIGHT_DP: Int = 68

    /** Ruang kosong bawah yang perlu disisakan konten bila navbar melayang
     *  (overlay) di atasnya: tinggi navbar + margin bawah 12 + napas 12.
     *  Inset navigation bar sistem ditambahkan pemanggil bila root belum
     *  mengurusnya (lihat [applyFloatingInsets]). */
    const val NAV_CONTENT_CLEARANCE_DP: Int = NAV_HEIGHT_DP + 24

    // Kurva ease-out kuat (masuk cepat, mendarat lembut), durasi UI < 300 ms.
    private val EASE_OUT = PathInterpolator(0.23f, 1f, 0.32f, 1f)
    private const val PRESS_MS = 140L
    private const val TAB_MS = 180L

    data class TabSpec(
        val category: ServiceCategory,
        val label: String,
        val glyph: String
    )

    /** Urutan & label tab tetap; label selalu tampil (bukan ikon saja). */
    val TABS: List<TabSpec> = listOf(
        TabSpec(ServiceCategory.AI, "AI", Fa.ROBOT),
        TabSpec(ServiceCategory.SOCIAL, "Media Sosial", Fa.HASHTAG),
        TabSpec(ServiceCategory.CUSTOM, "Akun", Fa.USER)
    )

    // ---------------------------------------------------------------- navbar

    /**
     * Pegangan navbar yang sudah dibangun. Pemanggil menyimpan ini untuk
     * memperbarui pilihan/badge tanpa membangun ulang view (mis. sesudah
     * tambah/hapus akun, atau pindah tab programatik).
     */
    class NavBarHandle internal constructor(
        val view: LinearLayout,
        initial: ServiceCategory,
        private val tabViews: Map<ServiceCategory, LinearLayout>,
        private val iconViews: Map<ServiceCategory, TextView>,
        private val labelViews: Map<ServiceCategory, TextView>,
        private val badgeViews: Map<ServiceCategory, TextView>
    ) {
        var selected: ServiceCategory = initial
            private set

        private var badges: Map<ServiceCategory, Int> = emptyMap()

        /**
         * Pindah indikator aktif tanpa memicu callback onSelected.
         * [animate] hanya memutar skala ikon tab baru (0.92 -> 1.0);
         * otomatis dilewati bila animasi sistem dimatikan pengguna.
         */
        fun setSelected(category: ServiceCategory, animate: Boolean = true) {
            val changed = category != selected
            selected = category
            refresh()
            if (changed && animate && !isReducedMotion(view.context)) {
                iconViews[category]?.let { icon ->
                    icon.animate().cancel()
                    icon.scaleX = 0.92f
                    icon.scaleY = 0.92f
                    icon.animate().scaleX(1f).scaleY(1f)
                        .setDuration(TAB_MS).setInterpolator(EASE_OUT).start()
                }
            }
        }

        /**
         * Perbarui badge jumlah akun per tab. Nilai null/absen/<=0 menyembunyikan
         * badge tab itu. Panggil dengan peta kosong untuk mematikan semua badge.
         */
        fun setBadges(counts: Map<ServiceCategory, Int>) {
            badges = counts
            refresh()
        }

        internal fun refresh() {
            val ctx = view.context
            for (spec in TABS) {
                val cat = spec.category
                val active = cat == selected
                val tab = tabViews.getValue(cat)
                tab.background = if (active) {
                    VisualDecor.gradientDrawable(
                        ctx,
                        VisualDecor.blend(GlassUi.ACCENT, Color.WHITE, 0.16f),
                        GlassUi.ACCENT,
                        999
                    )
                } else {
                    null
                }
                tab.foreground = ripple(
                    ctx,
                    if (active) Color.argb(64, 255, 255, 255)
                    else Color.argb(36, 79, 70, 229)
                )
                tab.isSelected = active
                val fg = if (active) GlassUi.ACCENT_INK else inactiveInk()
                iconViews.getValue(cat).setTextColor(fg)
                labelViews.getValue(cat).apply {
                    setTextColor(fg)
                    setTypeface(
                        typeface,
                        if (active) android.graphics.Typeface.BOLD
                        else android.graphics.Typeface.NORMAL
                    )
                }
                val count = badges[cat] ?: 0
                badgeViews.getValue(cat).apply {
                    if (count > 0) {
                        text = if (count > 999) "999+" else count.toString()
                        visibility = View.VISIBLE
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = GlassUi.dp(ctx, 999).toFloat()
                            if (active) {
                                setColor(Color.WHITE)
                            } else {
                                // Solid aksen: hitungan terbaca sekilas
                                // walau tab tidak aktif.
                                setColor(GlassUi.ACCENT)
                                setStroke(GlassUi.dp(ctx, 1), GlassUi.CARD)
                            }
                        }
                        setTextColor(if (active) GlassUi.ACCENT else GlassUi.ACCENT_INK)
                    } else {
                        visibility = View.GONE
                    }
                }
                tab.contentDescription = buildString {
                    append("Tab ").append(spec.label)
                    if (count > 0) append(", ").append(count).append(" akun")
                    append(if (active) ", terpilih" else ", tidak terpilih")
                }
            }
        }
    }

    /**
     * Bangun navbar floating pill: kartu putih pill penuh, elevasi halus,
     * tiga tab sama lebar (ikon FA di atas label kecil yang selalu terbaca).
     * Setiap tab setinggi 56dp (>= target sentuh 48dp) dan aman di lebar
     * 320dp: label satu baris, "Media Sosial" muat tanpa terpotong.
     *
     * View ini belum punya LayoutParams dan belum mengurus inset — pemanggil
     * yang menempatkannya (overlay FrameLayout di bawah, atau anak terakhir
     * kolom root), lalu boleh memanggil [applyFloatingInsets].
     *
     * [onSelected] hanya dipanggil saat tab BERBEDA diketuk; mengetuk tab
     * yang sudah aktif tidak memicu apa pun selain umpan balik tekan.
     */
    fun floatingNavBar(
        context: Context,
        selected: ServiceCategory = ServiceCategory.AI,
        badges: Map<ServiceCategory, Int> = emptyMap(),
        onSelected: (ServiceCategory) -> Unit
    ): NavBarHandle {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = VisualDecor.gradientDrawable(
                context, GlassUi.CARD,
                VisualDecor.blend(GlassUi.CARD, GlassUi.TILE_BG, 0.45f),
                999, strokeColor = GlassUi.BORDER
            )
            elevation = GlassUi.dp(context, 6).toFloat()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                outlineAmbientShadowColor = Color.argb(38, 79, 70, 229)
                outlineSpotShadowColor = Color.argb(38, 79, 70, 229)
            }
            // Bayangan mengikuti bentuk pill, bukan kotak pembungkusnya.
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(
                        0, 0, view.width, view.height,
                        GlassUi.dp(context, 999).toFloat()
                    )
                }
            }
            clipToOutline = true
            setPadding(
                GlassUi.dp(context, 6), GlassUi.dp(context, 6),
                GlassUi.dp(context, 6), GlassUi.dp(context, 6)
            )
            contentDescription = "Navigasi utama"
        }

        val tabViews = mutableMapOf<ServiceCategory, LinearLayout>()
        val iconViews = mutableMapOf<ServiceCategory, TextView>()
        val labelViews = mutableMapOf<ServiceCategory, TextView>()
        val badgeViews = mutableMapOf<ServiceCategory, TextView>()

        // Handle dirujuk dari klik tab; diisi sesudah semua tab terbangun.
        lateinit var handle: NavBarHandle

        for ((index, spec) in TABS.withIndex()) {
            val icon = faIcon(context, spec.glyph, 18f, inactiveInk()).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val badge = TextView(context).apply {
                textSize = 10f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                includeFontPadding = false
                minWidth = GlassUi.dp(context, 18)
                setPadding(
                    GlassUi.dp(context, 5), GlassUi.dp(context, 2),
                    GlassUi.dp(context, 5), GlassUi.dp(context, 2)
                )
                visibility = View.GONE
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            // Badge menempel di sudut kanan-atas ikon; ruangnya dipesan lewat
            // padding bingkai supaya tidak terpotong clip navbar di 320dp.
            val iconFrame = FrameLayout(context).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                setPadding(
                    GlassUi.dp(context, 10), GlassUi.dp(context, 5),
                    GlassUi.dp(context, 10), 0
                )
                addView(
                    icon,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                )
                addView(
                    badge,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP or Gravity.END
                    )
                )
            }
            val label = TextView(context).apply {
                text = spec.label
                textSize = 11f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                includeFontPadding = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val tab = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                minimumHeight = GlassUi.dp(context, 56)
                setPadding(
                    GlassUi.dp(context, 4), GlassUi.dp(context, 5),
                    GlassUi.dp(context, 4), GlassUi.dp(context, 5)
                )
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                ).apply {
                    if (index > 0) setMargins(GlassUi.dp(context, 4), 0, 0, 0)
                }
                addView(iconFrame)
                addView(label)
                setOnClickListener {
                    if (spec.category != handle.selected) {
                        handle.setSelected(spec.category)
                        onSelected(spec.category)
                    }
                }
                pressFeedback(this)
                ViewCompat.setAccessibilityDelegate(
                    this,
                    object : AccessibilityDelegateCompat() {
                        override fun onInitializeAccessibilityNodeInfo(
                            host: View,
                            info: AccessibilityNodeInfoCompat
                        ) {
                            super.onInitializeAccessibilityNodeInfo(host, info)
                            info.className = "android.widget.Button"
                            info.isSelected = host.isSelected
                        }
                    }
                )
            }
            tabViews[spec.category] = tab
            iconViews[spec.category] = icon
            labelViews[spec.category] = label
            badgeViews[spec.category] = badge
            bar.addView(tab)
        }

        handle = NavBarHandle(bar, selected, tabViews, iconViews, labelViews, badgeViews)
        handle.setBadges(badges)
        return handle
    }

    /**
     * Beri margin aman ke navbar melayang: [sideDp] kiri/kanan dan [bottomDp]
     * bawah, ditambah inset system bars (navigation bar gestur/tombol), jadi
     * pill tidak menempel atau tertutup bar sistem. Panggil SEKALI sesudah
     * LayoutParams navbar terpasang; bila belum ada, dibuatkan
     * FrameLayout.LayoutParams (penempatan overlay bawah).
     *
     * Jangan pakai bersamaan dengan padding bawah root yang sudah mengurus
     * inset yang sama untuk navbar ini — pilih salah satu agar tidak dobel.
     */
    fun applyFloatingInsets(view: View, sideDp: Int = 16, bottomDp: Int = 12) {
        val ctx = view.context
        val lp = view.layoutParams as? android.view.ViewGroup.MarginLayoutParams
            ?: FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).also { view.layoutParams = it }
        val topMargin = lp.topMargin
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            lp.setMargins(
                GlassUi.dp(ctx, sideDp) + bars.left,
                topMargin,
                GlassUi.dp(ctx, sideDp) + bars.right,
                GlassUi.dp(ctx, bottomDp) + bars.bottom
            )
            view.layoutParams = lp
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }

    /**
     * Hitung badge jumlah akun per tab dari data Store. Tab Akun
     * ([ServiceCategory.CUSTOM]) menghitung SEMUA akun — sesuai pemetaan
     * renderList() — jadi angkanya memang total, bukan sisa kategori custom.
     * Akun yang layanannya tidak dikenal hanya masuk hitungan Akun.
     */
    fun accountCounts(
        services: List<ServiceDef>,
        accounts: List<Account>
    ): Map<ServiceCategory, Int> {
        val categoryOf = services.associate { it.id to it.category }
        var ai = 0
        var social = 0
        for (acc in accounts) {
            when (categoryOf[acc.serviceId]) {
                ServiceCategory.AI -> ai++
                ServiceCategory.SOCIAL -> social++
                else -> Unit
            }
        }
        return mapOf(
            ServiceCategory.AI to ai,
            ServiceCategory.SOCIAL to social,
            ServiceCategory.CUSTOM to accounts.size
        )
    }

    // ------------------------------------------------------------- search bar

    /**
     * Pegangan search bar. [query] adalah teks mentah apa adanya (belum
     * di-trim/lowercase) — normalisasi + debounce urusan pemanggil.
     */
    class SearchBarHandle internal constructor(
        val view: LinearLayout,
        val editText: EditText,
        private val clearButton: View,
        private val onQueryChanged: (String) -> Unit
    ) {
        internal var suppressCallback = false

        val query: String get() = editText.text?.toString() ?: ""

        /** Isi teks dari program. [notify]=false tidak memicu callback. */
        fun setQuery(text: String, notify: Boolean = false) {
            if (query == text) return
            suppressCallback = !notify
            editText.setText(text)
            editText.setSelection(editText.text?.length ?: 0)
            suppressCallback = false
            refreshClear()
        }

        /** Kosongkan teks (memicu callback "" bila sebelumnya ada teks). */
        fun clear(notify: Boolean = true) = setQuery("", notify)

        internal fun refreshClear() {
            clearButton.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    /**
     * Search bar pill: ikon FA dalam tile lingkaran lembut yang menyala
     * aksen saat fokus, hint Indonesia, cincin fokus border aksen 2dp +
     * elevasi naik, tombol X (target sentuh 48dp) yang hanya muncul saat
     * ada teks. Tinggi minimum 52dp; aman berdampingan tombol Menu di
     * lebar 320dp (hint satu baris, terpotong elipsis bila perlu).
     *
     * [onQueryChanged] dipanggil pada SETIAP perubahan teks dengan teks
     * mentah — pemanggil wajib mempertahankan debounce-nya sendiri
     * (MainActivity: trim + lowercase, lalu renderList sesudah 250 ms).
     */
    fun searchBar(
        context: Context,
        hint: String = "Cari akun atau layanan…",
        initialQuery: String = "",
        onQueryChanged: (String) -> Unit
    ): SearchBarHandle {
        val icon = faIcon(context, Fa.SEARCH, 15f, GlassUi.TILE_INK).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        // Tile lingkaran di belakang ikon pencarian; menyala saat fokus.
        val iconTile = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 36), GlassUi.dp(context, 36)
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(
                icon,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
        }
        val edit = EditText(context).apply {
            this.hint = hint
            setHintTextColor(inactiveInk())
            setTextColor(GlassUi.INK)
            textSize = 15f
            background = null
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            contentDescription = "Kolom pencarian akun"
            setPadding(
                GlassUi.dp(context, 10), GlassUi.dp(context, 8),
                GlassUi.dp(context, 4), GlassUi.dp(context, 8)
            )
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        val clearIcon = faIcon(context, Fa.XMARK, 12f, inactiveInk()).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(GlassUi.TILE_BG)
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        // Target sentuh 48dp penuh; lingkaran visualnya hanya 28dp di tengah.
        val clearButton = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            contentDescription = "Bersihkan pencarian"
            foreground = ripple(context, Color.argb(36, 79, 70, 229))
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(context, 48), GlassUi.dp(context, 48)
            )
            addView(
                clearIcon,
                FrameLayout.LayoutParams(
                    GlassUi.dp(context, 28), GlassUi.dp(context, 28),
                    Gravity.CENTER
                )
            )
            visibility = View.GONE
        }

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = GlassUi.dp(context, 52)
            elevation = GlassUi.dp(context, 2).toFloat()
            setPadding(
                GlassUi.dp(context, 8), GlassUi.dp(context, 2),
                GlassUi.dp(context, 4), GlassUi.dp(context, 2)
            )
            addView(iconTile)
            addView(edit)
            addView(clearButton)
        }

        fun paint(focused: Boolean) {
            bar.background = VisualDecor.gradientDrawable(
                context, GlassUi.CARD,
                VisualDecor.blend(GlassUi.CARD, GlassUi.TILE_BG, 0.35f),
                999,
                strokeColor = if (focused) GlassUi.ACCENT else GlassUi.BORDER
            ).apply {
                // Cincin fokus lebih tebal dari border biasa.
                if (focused) setStroke(GlassUi.dp(context, 2), GlassUi.ACCENT)
            }
            bar.elevation = GlassUi.dp(context, if (focused) 4 else 2).toFloat()
            iconTile.background = if (focused) {
                VisualDecor.gradientDrawable(
                    context,
                    VisualDecor.blend(GlassUi.ACCENT, Color.WHITE, 0.16f),
                    GlassUi.ACCENT,
                    999
                )
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(GlassUi.TILE_BG)
                }
            }
            icon.setTextColor(if (focused) GlassUi.ACCENT_INK else GlassUi.TILE_INK)
        }
        paint(focused = false)
        edit.setOnFocusChangeListener { _, hasFocus -> paint(hasFocus) }

        lateinit var handle: SearchBarHandle
        edit.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                handle.refreshClear()
                if (!handle.suppressCallback) onQueryChanged(s?.toString() ?: "")
            }

            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        clearButton.setOnClickListener {
            handle.clear()
            edit.requestFocus()
        }
        pressFeedback(clearButton)
        edit.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE)
                    as? InputMethodManager
                imm?.hideSoftInputFromWindow(v.windowToken, 0)
                v.clearFocus()
                true
            } else {
                false
            }
        }

        handle = SearchBarHandle(bar, edit, clearButton, onQueryChanged)
        if (initialQuery.isNotEmpty()) handle.setQuery(initialQuery, notify = false)
        handle.refreshClear()
        return handle
    }

    // --------------------------------------------------------------- transisi

    /**
     * True bila pengguna mematikan animasi di pengaturan sistem
     * (skala durasi animator = 0). Semua helper di file ini menghormatinya.
     */
    fun isReducedMotion(context: Context): Boolean =
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)

    /** Arah geser antar tab: +1 ke kanan, -1 ke kiri, 0 tab sama. */
    fun tabDirection(from: ServiceCategory, to: ServiceCategory): Int =
        to.ordinal.compareTo(from.ordinal)

    /**
     * Transisi ringan konten sesudah ganti tab: fade + geser horizontal
     * 12dp searah perpindahan, 180 ms ease-out, hanya alpha/translation
     * (tanpa library, tanpa layout ulang). Panggil SETELAH renderList()
     * mengisi konten baru, dan hanya untuk ganti tab — jangan untuk hasil
     * pencarian/debounce agar ketikan tidak terasa beranimasi.
     *
     * Bila animasi hemat aktif ([reducedMotion] true, atau null = ikuti
     * pengaturan sistem), konten langsung tampil tanpa gerakan.
     */
    fun animateTabContent(
        view: View,
        direction: Int = 0,
        reducedMotion: Boolean? = null
    ) {
        view.animate().cancel()
        if (reducedMotion ?: isReducedMotion(view.context)) {
            view.alpha = 1f
            view.translationX = 0f
            return
        }
        view.alpha = 0f
        view.translationX =
            (direction.coerceIn(-1, 1) * GlassUi.dp(view.context, 12)).toFloat()
        view.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(TAB_MS)
            .setInterpolator(EASE_OUT)
            .withEndAction {
                view.alpha = 1f
                view.translationX = 0f
            }
            .start()
    }

    /** Bentuk praktis [animateTabContent] dari tab asal ke tab tujuan. */
    fun animateTabChange(
        view: View,
        from: ServiceCategory,
        to: ServiceCategory,
        reducedMotion: Boolean? = null
    ) = animateTabContent(view, tabDirection(from, to), reducedMotion)

    // ----------------------------------------------------------------- privat

    private fun ripple(context: Context, color: Int): RippleDrawable {
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = GlassUi.dp(context, 999).toFloat()
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(color), null, mask)
    }

    /**
     * Umpan balik tekan halus: skala 0.97 saat disentuh, kembali saat lepas.
     * Delegasi ke [VisualDecor.pressScale] (menghormati animasi sistem mati).
     */
    private fun pressFeedback(view: View) {
        VisualDecor.pressScale(view, 0.97f)
    }
}
