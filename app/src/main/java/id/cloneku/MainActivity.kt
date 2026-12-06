package id.cloneku

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedReader
import java.io.InputStreamReader

class MainActivity : Activity() {

    private lateinit var store: Store
    private lateinit var listContainer: LinearLayout
    private lateinit var proxyChipLabel: TextView
    private var currentTab: ServiceCategory = ServiceCategory.AI
    private var searchQuery: String = ""
    private val searchHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val searchRunnable = Runnable { renderList() }
    private val expandedServices = mutableSetOf<String>()

    private var pendingImportAccount: Account? = null
    private var pendingImportAll = false
    private var pendingSyncImport = false
    private var pendingExportText: String? = null
    private var pendingExportFileName: String = "cloneku-cookies.json"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        ProxySettings.apply(this)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        refreshProxyChip()
        renderList()
    }

    // ================= UI =================
    private fun buildUi() {
        val root = GlassUi.column(this).apply {
            background = GlassUi.appBackground()
            setPadding(GlassUi.dp(this@MainActivity, 16), GlassUi.dp(this@MainActivity, 20),
                GlassUi.dp(this@MainActivity, 16), GlassUi.dp(this@MainActivity, 16))
        }
        GlassUi.applyBarInsets(root, 16, 20, 16, 16)

        // Header
        val header = GlassUi.row(this).apply {
            layoutParams = GlassUi.matchWrap()
        }
        val logo = faIcon(this, Fa.CLONE, 24f, GlassUi.TILE_INK).apply {
            background = GlassUi.tile(this@MainActivity, 16)
            layoutParams = LinearLayout.LayoutParams(GlassUi.dp(this@MainActivity, 52), GlassUi.dp(this@MainActivity, 52))
        }
        header.addView(logo)
        val titleCol = GlassUi.column(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(GlassUi.dp(this@MainActivity, 12), 0, 0, 0)
        }
        titleCol.addView(GlassUi.text(this, "CloneKu", 26f, bold = true))
        titleCol.addView(GlassUi.text(this, "Semua akun, satu aplikasi", 14f, bold = false, color = GlassUi.SUB))
        header.addView(titleCol)

        val proxyChip = GlassUi.row(this).apply {
            layoutParams = GlassUi.wrapWrap()
            background = GlassUi.pill(this@MainActivity, active = false)
            setPadding(GlassUi.dp(this@MainActivity, 12), GlassUi.dp(this@MainActivity, 7),
                GlassUi.dp(this@MainActivity, 12), GlassUi.dp(this@MainActivity, 7))
            isClickable = true
            setOnClickListener { toggleProxy() }
        }
        proxyChip.addView(faIcon(this, Fa.SHIELD, 13f, GlassUi.INK))
        proxyChipLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(GlassUi.INK)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = GlassUi.wrapWrap().apply {
                setMargins(GlassUi.dp(this@MainActivity, 7), 0, 0, 0)
            }
        }
        proxyChip.addView(proxyChipLabel)
        header.addView(proxyChip)
        root.addView(header)

        // Search + menu
        val searchRow = GlassUi.row(this).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, GlassUi.dp(this@MainActivity, 16), 0, 0)
        }
        val searchBox = GlassUi.row(this).apply {
            elevation = GlassUi.dp(this@MainActivity, 2).toFloat()
            background = GlassUi.card(this@MainActivity, 999)
            setPadding(GlassUi.dp(this@MainActivity, 16), GlassUi.dp(this@MainActivity, 4),
                GlassUi.dp(this@MainActivity, 10), GlassUi.dp(this@MainActivity, 4))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        searchBox.addView(faIcon(this, Fa.SEARCH, 15f, GlassUi.SUB))
        val search = EditText(this).apply {
            hint = "Cari akun..."
            setHintTextColor(GlassUi.SUB)
            setTextColor(GlassUi.INK)
            background = null
            setPadding(GlassUi.dp(this@MainActivity, 10), GlassUi.dp(this@MainActivity, 8),
                GlassUi.dp(this@MainActivity, 6), GlassUi.dp(this@MainActivity, 8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    searchQuery = s?.toString()?.trim()?.lowercase() ?: ""
                    // Debounce 250 ms: daftar tidak dibangun ulang tiap ketikan.
                    searchHandler.removeCallbacks(searchRunnable)
                    searchHandler.postDelayed(searchRunnable, 250)
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        searchBox.addView(search)
        searchRow.addView(searchBox)
        val menuBtn = GlassUi.iconButton(this, Fa.BARS, "Menu", dark = false).apply {
            layoutParams = GlassUi.wrapWrap()
            GlassUi.margins(this, GlassUi.dp(this@MainActivity, 10), 0, 0, 0)
            setOnClickListener { showMainMenu(it) }
        }
        searchRow.addView(menuBtn)
        root.addView(searchRow)

        // Tabs
        val tabs = GlassUi.row(this).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, GlassUi.dp(this@MainActivity, 14), 0, 0)
        }
        listOf(
            Triple(ServiceCategory.AI, "AI", Fa.ROBOT),
            Triple(ServiceCategory.SOCIAL, "Media Sosial", Fa.HASHTAG),
            Triple(ServiceCategory.CUSTOM, "Akun", Fa.USER)
        ).forEach { (cat, label, glyph) ->
            val btn = GlassUi.row(this).apply {
                gravity = Gravity.CENTER
                tag = cat
                isClickable = true
                setPadding(GlassUi.dp(this@MainActivity, 8), GlassUi.dp(this@MainActivity, 10),
                    GlassUi.dp(this@MainActivity, 8), GlassUi.dp(this@MainActivity, 10))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(0, 0, GlassUi.dp(this@MainActivity, 8), 0)
                }
                setOnClickListener {
                    currentTab = cat
                    refreshTabs(tabs)
                    renderList()
                }
            }
            btn.addView(faIcon(this, glyph, 14f, GlassUi.INK))
            btn.addView(TextView(this).apply {
                text = label
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = GlassUi.wrapWrap().apply {
                    setMargins(GlassUi.dp(this@MainActivity, 7), 0, 0, 0)
                }
            })
            tabs.addView(btn)
        }
        root.addView(tabs)
        refreshTabs(tabs)

        // List
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            GlassUi.margins(this, 0, GlassUi.dp(this@MainActivity, 14), 0, 0)
        }
        listContainer = GlassUi.column(this).apply {
            layoutParams = GlassUi.matchWrap()
        }
        scroll.addView(listContainer)
        root.addView(scroll)

        setContentView(root)
        refreshProxyChip()
        renderList()
    }

    private fun refreshTabs(tabs: LinearLayout) {
        for (i in 0 until tabs.childCount) {
            val btn = tabs.getChildAt(i) as LinearLayout
            val active = btn.tag == currentTab
            btn.background = GlassUi.pill(this, active)
            val color = if (active) GlassUi.ACCENT_INK else GlassUi.INK
            (btn.getChildAt(0) as TextView).setTextColor(color)
            (btn.getChildAt(1) as TextView).setTextColor(color)
        }
    }

    private fun refreshProxyChip() {
        if (::proxyChipLabel.isInitialized) proxyChipLabel.text = ProxySettings.statusText(this)
    }

    private fun renderList() {
        if (!::listContainer.isInitialized) return
        listContainer.removeAllViews()
        val services = store.allServices().filter { svc ->
            when (currentTab) {
                ServiceCategory.AI -> svc.category == ServiceCategory.AI
                ServiceCategory.SOCIAL -> svc.category == ServiceCategory.SOCIAL
                ServiceCategory.CUSTOM -> true // tab Akun: semua layanan, fokus daftar akun
            }
        }
        var anyShown = false
        services.forEach { svc ->
            val accounts = store.accountsOf(svc.id).filter { acc ->
                searchQuery.isEmpty() ||
                    acc.displayName(svc.name).lowercase().contains(searchQuery) ||
                    svc.name.lowercase().contains(searchQuery)
            }
            if (searchQuery.isNotEmpty() && accounts.isEmpty() &&
                !svc.name.lowercase().contains(searchQuery)
            ) return@forEach
            anyShown = true
            listContainer.addView(serviceHeader(svc))
            val expanded = expandedServices.contains(svc.id) || searchQuery.isNotEmpty() ||
                currentTab == ServiceCategory.CUSTOM
            if (expanded) {
                accounts.forEach { acc -> listContainer.addView(accountCard(svc, acc)) }
                if (accounts.isEmpty()) {
                    val empty = GlassUi.column(this).apply {
                        layoutParams = GlassUi.matchWrap()
                        gravity = Gravity.CENTER_HORIZONTAL
                        setPadding(0, GlassUi.dp(this@MainActivity, 10), 0, GlassUi.dp(this@MainActivity, 14))
                    }
                    empty.addView(faIcon(this, Fa.CIRCLE_PLUS, 26f, GlassUi.SUB))
                    empty.addView(
                        GlassUi.text(this, "Belum ada akun. Ketuk + untuk menambah.", 13f, false, GlassUi.SUB)
                            .apply { GlassUi.margins(this, 0, GlassUi.dp(this@MainActivity, 8), 0, 0) }
                    )
                    listContainer.addView(empty)
                }
            }
        }
        if (!anyShown) {
            listContainer.addView(
                GlassUi.text(this, "Tidak ada hasil untuk pencarian ini.", 14f, false, GlassUi.SUB)
            )
        }
    }

    private fun serviceHeader(svc: ServiceDef): View {
        val card = GlassUi.row(this).apply {
            layoutParams = GlassUi.matchWrap()
            minimumHeight = GlassUi.dp(this@MainActivity, 72)
            elevation = GlassUi.dp(this@MainActivity, 2).toFloat()
            background = GlassUi.card(this@MainActivity, 20)
            setPadding(GlassUi.dp(this@MainActivity, 14), GlassUi.dp(this@MainActivity, 12),
                GlassUi.dp(this@MainActivity, 14), GlassUi.dp(this@MainActivity, 12))
            GlassUi.margins(this, 0, 0, 0, GlassUi.dp(this@MainActivity, 10))
            setOnClickListener {
                if (expandedServices.contains(svc.id)) expandedServices.remove(svc.id)
                else expandedServices.add(svc.id)
                renderList()
            }
        }
        val (glyph, isBrands) = Fa.serviceIcon(svc.id)
        val initial = faIcon(this, glyph, 21f, GlassUi.TILE_INK, brandsFont = isBrands).apply {
            background = GlassUi.tile(this@MainActivity, 14)
            layoutParams = LinearLayout.LayoutParams(GlassUi.dp(this@MainActivity, 48), GlassUi.dp(this@MainActivity, 48))
        }
        card.addView(initial)
        val col = GlassUi.column(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(GlassUi.dp(this@MainActivity, 12), 0, 0, 0)
        }
        col.addView(GlassUi.text(this, svc.name, 17f, bold = true))
        val count = store.accountsOf(svc.id).size
        col.addView(GlassUi.text(this, "$count/${svc.maxAccounts} akun", 13f, false, GlassUi.SUB))
        card.addView(col)

        val addBtn = GlassUi.iconButton(this, Fa.PLUS, null, dark = true, iconSizeSp = 16f).apply {
            layoutParams = GlassUi.wrapWrap()
            setOnClickListener { addAccount(svc) }
        }
        card.addView(addBtn)
        val chevron = faIcon(
            this,
            if (expandedServices.contains(svc.id)) Fa.CHEVRON_DOWN else Fa.CHEVRON_RIGHT,
            13f, GlassUi.SUB
        ).apply {
            layoutParams = GlassUi.wrapWrap()
            GlassUi.margins(this, GlassUi.dp(this@MainActivity, 8), 0, 0, 0)
        }
        card.addView(chevron)
        return card
    }

    private fun accountCard(svc: ServiceDef, acc: Account): View {
        val card = GlassUi.column(this).apply {
            layoutParams = GlassUi.matchWrap()
            elevation = GlassUi.dp(this@MainActivity, 2).toFloat()
            background = GlassUi.card(this@MainActivity, 20)
            setPadding(GlassUi.dp(this@MainActivity, 16), GlassUi.dp(this@MainActivity, 12),
                GlassUi.dp(this@MainActivity, 16), GlassUi.dp(this@MainActivity, 14))
            GlassUi.margins(this, 0, 0, 0, GlassUi.dp(this@MainActivity, 10))
        }
        val topRow = GlassUi.row(this).apply {
            layoutParams = GlassUi.matchWrap()
        }
        val name = GlassUi.text(this, acc.displayName(svc.name), 16f, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        topRow.addView(name)
        val star = faIcon(
            this, Fa.STAR, 17f,
            if (acc.favorite) GlassUi.STAR else GlassUi.SUB
        ).apply {
            layoutParams = GlassUi.wrapWrap()
            setPadding(GlassUi.dp(this@MainActivity, 6), GlassUi.dp(this@MainActivity, 4),
                GlassUi.dp(this@MainActivity, 6), GlassUi.dp(this@MainActivity, 4))
            setOnClickListener {
                acc.favorite = !acc.favorite
                store.updateAccount(acc)
                renderList()
            }
        }
        topRow.addView(star)
        card.addView(topRow)

        if (store.hasSession(acc)) {
            val statusRow = GlassUi.row(this).apply {
                layoutParams = GlassUi.matchWrap()
                GlassUi.margins(this, 0, GlassUi.dp(this@MainActivity, 5), 0, 0)
            }
            statusRow.addView(faIcon(this, Fa.COOKIE, 12f, GlassUi.SUB))
            statusRow.addView(
                GlassUi.text(this, "Sesi tersimpan", 12f, false, GlassUi.SUB).apply {
                    layoutParams = GlassUi.wrapWrap().apply {
                        setMargins(GlassUi.dp(this@MainActivity, 6), 0, 0, 0)
                    }
                }
            )
            card.addView(statusRow)
        }

        val btnRow = GlassUi.row(this).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, GlassUi.dp(this@MainActivity, 10), 0, 0)
        }
        val openBtn = GlassUi.iconButton(this, Fa.OPEN_EXTERNAL, "BUKA", dark = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { openAccount(svc, acc) }
        }
        btnRow.addView(openBtn)
        val moreBtn = GlassUi.iconButton(this, Fa.ELLIPSIS, null, dark = false, iconSizeSp = 16f).apply {
            layoutParams = GlassUi.wrapWrap()
            GlassUi.margins(this, GlassUi.dp(this@MainActivity, 10), 0, 0, 0)
            setOnClickListener { showAccountMenu(it, svc, acc) }
        }
        btnRow.addView(moreBtn)
        card.addView(btnRow)
        return card
    }

    // ================= Aksi akun =================
    private fun addAccount(svc: ServiceDef) {
        val acc = store.addAccount(svc.id)
        if (acc == null) {
            toast("Batas akun ${svc.name} sudah tercapai (${svc.maxAccounts})")
            return
        }
        expandedServices.add(svc.id)
        renderList()
        toast("Akun ${acc.displayName(svc.name)} ditambahkan")
    }

    private fun openAccount(svc: ServiceDef, acc: Account) {
        val intent = Intent(this, WebViewActivity::class.java).apply {
            putExtra(WebViewActivity.EXTRA_SERVICE_ID, svc.id)
            putExtra(WebViewActivity.EXTRA_ACCOUNT_ID, acc.id)
        }
        startActivity(intent)
    }

    private fun showAccountMenu(anchor: View, svc: ServiceDef, acc: Account) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add("Ganti Nama")
        menu.menu.add(if (acc.favorite) "Hapus dari Favorit" else "Jadikan Favorit")
        menu.menu.add("Export Cookie Akun Ini")
        menu.menu.add("Import Cookie ke Akun Ini")
        menu.menu.add("Hapus Akun")
        menu.setOnMenuItemClickListener { item ->
            when (item.title.toString()) {
                "Ganti Nama" -> renameAccount(svc, acc)
                "Jadikan Favorit", "Hapus dari Favorit" -> {
                    acc.favorite = !acc.favorite
                    store.updateAccount(acc)
                    renderList()
                }
                "Export Cookie Akun Ini" -> exportAccountCookies(svc, acc)
                "Import Cookie ke Akun Ini" -> {
                    pendingImportAccount = acc
                    pendingImportAll = false
                    pendingSyncImport = false
                    pickFile()
                }
                "Hapus Akun" -> confirmDeleteAccount(svc, acc)
            }
            true
        }
        menu.show()
    }

    private fun renameAccount(svc: ServiceDef, acc: Account) {
        val input = EditText(this).apply {
            setText(acc.nameOverride)
            hint = "Kosong = ${acc.number} ${svc.name}"
        }
        AlertDialog.Builder(this)
            .setTitle("Ganti Nama Akun")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                acc.nameOverride = input.text.toString().trim()
                store.updateAccount(acc)
                renderList()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun confirmDeleteAccount(svc: ServiceDef, acc: Account) {
        AlertDialog.Builder(this)
            .setTitle("Hapus Akun?")
            .setMessage(
                "Akun ${acc.displayName(svc.name)} dan cookie tersimpannya akan dihapus permanen dari perangkat ini."
            )
            .setPositiveButton("Hapus") { _, _ ->
                if (SingleSlotCache.accountId == acc.id) SingleSlotCache.clear()
                store.deleteAccount(acc)
                renderList()
                toast("Akun dihapus beserta cookie tersimpannya")
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ================= Menu utama =================
    private fun showMainMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(if (store.proxyEnabled()) "Matikan Proxy" else "Nyalakan Proxy")
        menu.menu.add("Pengaturan Proxy")
        menu.menu.add("Tambah Layanan Kustom")
        menu.menu.add("Export Cookie Semua Akun")
        menu.menu.add("Import Cookie Semua Akun")
        menu.menu.add("Export File Sync")
        menu.menu.add("Import File Sync")
        menu.menu.add("Tentang CloneKu")
        menu.setOnMenuItemClickListener { item ->
            when (item.title.toString()) {
                "Nyalakan Proxy", "Matikan Proxy" -> toggleProxy()
                "Pengaturan Proxy" -> showProxyDialog()
                "Tambah Layanan Kustom" -> addCustomServiceDialog()
                "Export Cookie Semua Akun" -> exportAllCookies()
                "Import Cookie Semua Akun" -> {
                    pendingImportAccount = null
                    pendingImportAll = true
                    pendingSyncImport = false
                    pickFile()
                }
                "Export File Sync" -> {
                    pendingExportText = store.buildSyncJson().toString(2)
                    pendingExportFileName = "cloneku-sync.json"
                    createFile(pendingExportFileName, "application/json")
                }
                "Import File Sync" -> {
                    pendingImportAccount = null
                    pendingImportAll = false
                    pendingSyncImport = true
                    pickFile()
                }
                "Tentang CloneKu" -> showAbout()
            }
            true
        }
        menu.show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("Tentang CloneKu")
            .setMessage(
                "CloneKu 1.2.0\n\n" +
                    "Pengelola multi-akun WebView: Muse AI maks 1.000 akun, " +
                    "Instagram/Facebook/TikTok/YouTube/X/Threads maks 100, plus layanan kustom bebas.\n\n" +
                    "Isolasi akun memakai tukar cookie di satu WebView bersama. " +
                    "Cookie tersimpan hanya di perangkat ini; file export/sync berisi cookie sesi, " +
                    "jangan dibagikan ke orang lain. Password proxy tidak ikut file export/sync.\n\n" +
                    "Ikon: Font Awesome Free 6.5.2 (CC BY 4.0) — fontawesome.com"
            )
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun addCustomServiceDialog() {
        val layout = GlassUi.column(this).apply {
            setPadding(GlassUi.dp(this@MainActivity, 20), GlassUi.dp(this@MainActivity, 12),
                GlassUi.dp(this@MainActivity, 20), 0)
        }
        val nameInput = EditText(this).apply {
            layoutParams = GlassUi.matchWrap()
            hint = "Nama layanan (bebas)"
        }
        val urlInput = EditText(this).apply {
            layoutParams = GlassUi.matchWrap()
            hint = "URL layanan, mis. https://contoh.com"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
        }
        layout.addView(nameInput)
        layout.addView(urlInput)
        AlertDialog.Builder(this)
            .setTitle("Tambah Layanan Kustom")
            .setView(layout)
            .setPositiveButton("Tambah") { _, _ ->
                val name = nameInput.text.toString().trim()
                var url = urlInput.text.toString().trim()
                if (name.isBlank() || url.isBlank()) {
                    toast("Nama dan URL wajib diisi")
                    return@setPositiveButton
                }
                if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
                val svc = store.addCustomService(name, url)
                if (svc == null) toast("URL tidak valid")
                else {
                    currentTab = ServiceCategory.CUSTOM
                    expandedServices.add(svc.id)
                    renderList()
                    toast("Layanan $name ditambahkan")
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ================= Proxy =================
    private fun toggleProxy() {
        if (!store.proxyEnabled() && (store.proxyHost().isBlank() || store.proxyPort() <= 0)) {
            showProxyDialog()
            return
        }
        store.setProxyEnabled(!store.proxyEnabled())
        val ok = ProxySettings.apply(this)
        refreshProxyChip()
        if (!ok) toast("WebView perangkat ini tidak mendukung proxy override")
        else toast(ProxySettings.statusText(this))
    }

    private fun showProxyDialog() {
        val layout = GlassUi.column(this).apply {
            setPadding(GlassUi.dp(this@MainActivity, 20), GlassUi.dp(this@MainActivity, 12),
                GlassUi.dp(this@MainActivity, 20), 0)
        }
        val hostInput = EditText(this).apply {
            layoutParams = GlassUi.matchWrap()
            hint = "Host proxy, mis. proxy.contoh.com"
            setText(store.proxyHost())
        }
        val portInput = EditText(this).apply {
            layoutParams = GlassUi.matchWrap()
            hint = "Port proxy"
            inputType = InputType.TYPE_CLASS_NUMBER
            if (store.proxyPort() > 0) setText(store.proxyPort().toString())
        }
        val userInput = EditText(this).apply {
            layoutParams = GlassUi.matchWrap()
            hint = "Username (boleh kosong)"
            setText(store.proxyUsername())
        }
        val passInput = EditText(this).apply {
            layoutParams = GlassUi.matchWrap()
            hint = "Password (boleh kosong)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(store.proxyPassword())
        }
        val showPass = CheckBox(this).apply {
            text = "Tampilkan password"
            setOnCheckedChangeListener { _, checked ->
                passInput.inputType = if (checked) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                passInput.setSelection(passInput.text.length)
            }
        }
        layout.addView(hostInput)
        layout.addView(portInput)
        layout.addView(userInput)
        layout.addView(passInput)
        layout.addView(showPass)

        AlertDialog.Builder(this)
            .setTitle("Pengaturan Proxy")
            .setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                val host = hostInput.text.toString().trim()
                val port = portInput.text.toString().trim().toIntOrNull() ?: 0
                if (host.isBlank() || port !in 1..65535) {
                    toast("Host dan port proxy (1-65535) wajib valid")
                    return@setPositiveButton
                }
                store.saveProxy(
                    host, port,
                    userInput.text.toString(),
                    passInput.text.toString()
                )
                store.setProxyEnabled(true)
                ProxySettings.apply(this)
                refreshProxyChip()
                toast("Proxy disimpan dan dinyalakan")
            }
            .setNeutralButton("Pakai Default") { _, _ ->
                store.clearProxy()
                store.setProxyEnabled(false)
                ProxySettings.apply(this)
                refreshProxyChip()
                toast("Proxy dikosongkan (default OFF)")
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ================= Export / Import =================
    private fun exportAccountCookies(svc: ServiceDef, acc: Account) {
        val cookies = store.cookiesOf(acc)
        if (cookies.isEmpty()) {
            toast("Belum ada cookie tersimpan untuk akun ini. Buka akunnya dan login dulu.")
            return
        }
        val formats = arrayOf("JSON CloneKu", "EditThisCookie", "Netscape cookies.txt")
        AlertDialog.Builder(this)
            .setTitle("Export Cookie — ${acc.displayName(svc.name)}")
            .setItems(formats) { _, which ->
                pendingExportText = when (which) {
                    0 -> CookieIO.exportCloneKuJson(cookies)
                    1 -> CookieIO.exportEditThisCookie(cookies)
                    else -> CookieIO.exportNetscape(cookies)
                }
                pendingExportFileName = when (which) {
                    0 -> "cloneku-cookie-${svc.id}-${acc.number}.json"
                    1 -> "cloneku-cookie-${svc.id}-${acc.number}-editthiscookie.json"
                    else -> "cloneku-cookie-${svc.id}-${acc.number}.txt"
                }
                createFile(pendingExportFileName, if (which == 2) "text/plain" else "application/json")
            }
            .show()
    }

    private fun exportAllCookies() {
        val all = store.accounts().map { it to store.cookiesOf(it) }
            .filter { it.second.isNotEmpty() }
        if (all.isEmpty()) {
            toast("Belum ada cookie tersimpan di akun mana pun")
            return
        }
        pendingExportText = CookieIO.exportCloneKuJsonAll(all)
        pendingExportFileName = "cloneku-cookie-semua.json"
        createFile(pendingExportFileName, "application/json")
    }

    private fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(intent, REQ_PICK_FILE)
    }

    private fun createFile(fileName: String, mimeType: String) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            type = mimeType
            putExtra(Intent.EXTRA_TITLE, fileName)
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(intent, REQ_CREATE_FILE)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        when (requestCode) {
            REQ_CREATE_FILE -> {
                val text = pendingExportText ?: return
                runCatching {
                    contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                    toast("File tersimpan: $pendingExportFileName")
                }.onFailure { toast("Gagal menyimpan file: ${it.message}") }
                pendingExportText = null
            }
            REQ_PICK_FILE -> {
                val text = runCatching {
                    contentResolver.openInputStream(uri)?.use { input ->
                        BufferedReader(InputStreamReader(input)).readText()
                    } ?: ""
                }.getOrDefault("")
                if (text.isBlank()) {
                    toast("File kosong atau tidak bisa dibaca")
                    return
                }
                when {
                    pendingSyncImport -> importSync(text)
                    pendingImportAll -> importAll(text)
                    pendingImportAccount != null -> importToAccount(pendingImportAccount!!, text)
                }
                pendingImportAccount = null
                pendingImportAll = false
                pendingSyncImport = false
            }
        }
    }

    private fun importToAccount(acc: Account, text: String) {
        val parsed = CookieIO.parseAny(text)
        if (parsed == null || parsed.isEmpty()) {
            toast("Format file cookie tidak dikenali")
            return
        }
        val existing = store.cookiesOf(acc).toMutableMap()
        parsed.forEach { (host, header) ->
            existing[host] = CookieIO.mergeHeaders(existing[host] ?: "", header)
        }
        store.setCookiesOf(acc, existing, merge = true)
        toast("Cookie diimpor ke akun (merge) — ${parsed.size} host")
    }

    private fun importAll(text: String) {
        val parsed = CookieIO.parseCloneKuJsonAll(text)
        if (parsed == null) {
            toast("File bukan export cookie semua akun CloneKu")
            return
        }
        var count = 0
        parsed.forEach { (serviceId, number, cookies) ->
            val acc = store.accounts().firstOrNull { it.serviceId == serviceId && it.number == number }
                ?: store.addAccount(serviceId)?.also {
                    // Samakan nomor bila akun baru dibuat dari impor.
                    if (it.number != number) {
                        val fixed = it.copy(number = number)
                        store.updateAccount(fixed)
                    }
                }
            if (acc != null) {
                val target = store.accounts().firstOrNull {
                    it.serviceId == serviceId && it.number == number
                } ?: acc
                val existing = store.cookiesOf(target).toMutableMap()
                cookies.forEach { (host, header) ->
                    existing[host] = CookieIO.mergeHeaders(existing[host] ?: "", header)
                }
                store.setCookiesOf(target, existing, merge = true)
                count++
            }
        }
        renderList()
        toast("Cookie semua akun diimpor (merge) — $count akun")
    }

    private fun importSync(text: String) {
        val root = runCatching { org.json.JSONObject(text.trim()) }.getOrNull()
        if (root == null || root.optString("app") != "cloneku") {
            toast("File bukan file sync CloneKu")
            return
        }
        val count = store.importSyncJson(root)
        renderList()
        toast("File sync diimpor (merge) — $count akun")
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    companion object {
        private const val REQ_PICK_FILE = 1001
        private const val REQ_CREATE_FILE = 1002
    }
}
