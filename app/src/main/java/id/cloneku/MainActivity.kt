package id.cloneku

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.io.BufferedReader
import java.io.InputStreamReader

class MainActivity : Activity() {

    private lateinit var store: Store
    private lateinit var accountPrefs: AccountPrefsStore
    private lateinit var listContainer: LinearLayout
    private lateinit var statsContainer: LinearLayout
    private lateinit var homeHeader: HomeUi.Header
    private lateinit var navBar: NavUi.NavBarHandle
    private var currentTab: ServiceCategory = ServiceCategory.AI
    private var searchQuery: String = ""
    private val searchHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val searchRunnable = Runnable { renderList() }
    private val expandedServices = mutableSetOf<String>()

    private var settingsPanel: SettingsPanel? = null
    private var settingsDialog: AlertDialog? = null

    private var pendingImportAccount: Account? = null
    private var pendingImportAll = false
    private var pendingSyncImport = false
    private var pendingExportText: String? = null
    private var pendingExportFileName: String = "cloneku-cookies.json"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.apply(this)
        store = Store(this)
        accountPrefs = AccountPrefsStore(this)
        ProxySettings.apply(this)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        // Cookie bisa baru dipanen WebViewActivity: status sesi jangan basi.
        if (::store.isInitialized) store.invalidateSessionCache()
        refreshProxyChip()
        renderList()
    }

    // ================= UI =================
    private fun buildUi() {
        val root = GlassUi.column(this).apply {
            background = GlassUi.appBackground()
            setPadding(
                GlassUi.dp(this@MainActivity, 16), GlassUi.dp(this@MainActivity, 20),
                GlassUi.dp(this@MainActivity, 16), GlassUi.dp(this@MainActivity, 12)
            )
        }
        GlassUi.applyBarInsets(root, 16, 20, 16, 12)

        homeHeader = HomeUi.header(
            this,
            proxyLabel = ProxySettings.statusText(this),
            proxyActive = store.proxyEnabled(),
            onProxyClick = { toggleProxy() }
        )
        root.addView(homeHeader.view)

        statsContainer = GlassUi.column(this).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, GlassUi.dp(this@MainActivity, 16), 0, 0)
        }
        root.addView(statsContainer)

        // Pencarian + tombol pengaturan
        val searchRow = GlassUi.row(this).apply {
            layoutParams = GlassUi.matchWrap()
            GlassUi.margins(this, 0, GlassUi.dp(this@MainActivity, 14), 0, 0)
        }
        val search = NavUi.searchBar(this) { raw ->
            searchQuery = raw.trim().lowercase()
            // Debounce 250 ms: daftar tidak dibangun ulang tiap ketikan.
            searchHandler.removeCallbacks(searchRunnable)
            searchHandler.postDelayed(searchRunnable, 250)
        }
        search.view.layoutParams =
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        searchRow.addView(search.view)
        val settingsBtn = GlassUi.iconButton(this, Fa.BARS, null, dark = false).apply {
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(this@MainActivity, 52), GlassUi.dp(this@MainActivity, 52)
            )
            GlassUi.margins(this, GlassUi.dp(this@MainActivity, 10), 0, 0, 0)
            contentDescription = "Pengaturan"
            setOnClickListener { showSettings() }
        }
        searchRow.addView(settingsBtn)
        root.addView(searchRow)

        // Daftar layanan + akun
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            GlassUi.margins(this, 0, GlassUi.dp(this@MainActivity, 14), 0, 0)
            isVerticalScrollBarEnabled = false
        }
        listContainer = GlassUi.column(this).apply {
            layoutParams = GlassUi.matchWrap()
            setPadding(0, 0, 0, GlassUi.dp(this@MainActivity, 8))
        }
        scroll.addView(listContainer)
        root.addView(scroll)

        // Navbar floating pill di bawah
        navBar = NavUi.floatingNavBar(
            this,
            selected = currentTab,
            badges = NavUi.accountCounts(store.allServices(), store.accounts())
        ) { cat ->
            val from = currentTab
            currentTab = cat
            renderList()
            NavUi.animateTabChange(listContainer, from, cat)
        }
        navBar.view.layoutParams = GlassUi.matchWrap().apply {
            setMargins(0, GlassUi.dp(this@MainActivity, 10), 0, 0)
        }
        root.addView(navBar.view)

        setContentView(root)
        refreshProxyChip()
        renderList()
    }

    private fun refreshProxyChip() {
        if (::homeHeader.isInitialized) {
            homeHeader.setProxy(ProxySettings.statusText(this), store.proxyEnabled())
        }
    }

    private fun refreshStatsAndBadges() {
        val accounts = store.accounts()
        if (::statsContainer.isInitialized) {
            statsContainer.removeAllViews()
            statsContainer.addView(
                HomeUi.statsRow(
                    this,
                    HomeUi.Stats(
                        totalAccounts = accounts.size,
                        favoriteAccounts = accounts.count { it.favorite },
                        activeSessions = accounts.count { store.hasSession(it) }
                    )
                )
            )
        }
        if (::navBar.isInitialized) {
            navBar.setBadges(NavUi.accountCounts(store.allServices(), accounts))
        }
    }

    private fun renderList() {
        if (!::listContainer.isInitialized) return
        refreshStatsAndBadges()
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
            val searched = store.accountsOf(svc.id).filter { acc ->
                searchQuery.isEmpty() ||
                    acc.displayName(svc.name).lowercase().contains(searchQuery) ||
                    svc.name.lowercase().contains(searchQuery)
            }
            if (searchQuery.isNotEmpty() && searched.isEmpty() &&
                !svc.name.lowercase().contains(searchQuery)
            ) return@forEach
            val accounts = AccountPrefs.apply(
                searched,
                accountPrefs.sortMode,
                accountPrefs.sessionFilter,
                hasSession = { store.hasSession(it) },
                nameOf = { it.displayName(svc.name) }
            )
            // Filter sesi/favorit aktif: layanan tanpa akun lolos filter disembunyikan,
            // kecuali saat mencari nama layanan itu sendiri.
            if (accounts.isEmpty() && searched.isNotEmpty()) return@forEach
            anyShown = true
            val expanded = expandedServices.contains(svc.id) || searchQuery.isNotEmpty() ||
                currentTab == ServiceCategory.CUSTOM
            listContainer.addView(
                HomeUi.serviceCard(
                    this, svc,
                    accountCount = store.accountsOf(svc.id).size,
                    expanded = expanded,
                    onToggle = {
                        if (expandedServices.contains(svc.id)) expandedServices.remove(svc.id)
                        else expandedServices.add(svc.id)
                        renderList()
                    },
                    onAddAccount = { addAccount(svc) }
                )
            )
            if (expanded) {
                accounts.forEach { acc ->
                    listContainer.addView(
                        AccountUi.card(
                            this, svc, acc,
                            hasSession = store.hasSession(acc),
                            lastOpenedAt = acc.lastOpenedAt.takeIf { it > 0L },
                            onOpen = { openAccount(svc, acc) },
                            onToggleFavorite = {
                                acc.favorite = !acc.favorite
                                store.updateAccount(acc)
                                renderList()
                            },
                            onRename = { renameAccount(svc, acc) },
                            onDelete = { confirmDeleteAccount(svc, acc) },
                            onExport = { exportAccountCookies(svc, acc) },
                            onImport = {
                                pendingImportAccount = acc
                                pendingImportAll = false
                                pendingSyncImport = false
                                pickFile()
                            }
                        )
                    )
                }
                if (accounts.isEmpty()) {
                    listContainer.addView(
                        HomeUi.emptyAccounts(this, svc.name) { addAccount(svc) }
                    )
                }
            }
        }
        if (!anyShown) {
            listContainer.addView(
                when {
                    searchQuery.isNotEmpty() -> HomeUi.emptyState(
                        this, Fa.SEARCH,
                        "Tidak ada hasil",
                        "Tidak ada akun atau layanan yang cocok dengan pencarian ini."
                    )
                    currentTab == ServiceCategory.CUSTOM && store.customServices().isEmpty() &&
                        store.accounts().isEmpty() -> HomeUi.emptyServices(this) {
                        addCustomServiceDialog()
                    }
                    else -> HomeUi.emptyState(
                        this, Fa.USER,
                        "Belum ada akun di sini",
                        "Ketuk tombol tambah pada layanan untuk membuat akun pertama."
                    )
                }
            )
        }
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
        store.touchAccount(acc)
        val intent = Intent(this, WebViewActivity::class.java).apply {
            putExtra(WebViewActivity.EXTRA_SERVICE_ID, svc.id)
            putExtra(WebViewActivity.EXTRA_ACCOUNT_ID, acc.id)
        }
        startActivity(intent)
    }

    private fun renameAccount(svc: ServiceDef, acc: Account) {
        val input = EditText(this).apply {
            setText(acc.nameOverride)
            hint = "Kosong = ${acc.number} ${svc.name}"
            setTextColor(GlassUi.INK)
            setHintTextColor(GlassUi.SUB)
        }
        val dialog = ThemeManager.dialog(this)
            .setTitle("Ganti nama akun")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                acc.nameOverride = input.text.toString().trim()
                store.updateAccount(acc)
                renderList()
            }
            .setNegativeButton("Batal", null)
            .show()
        ThemeManager.tintDialog(dialog)
    }

    private fun confirmDeleteAccount(svc: ServiceDef, acc: Account) {
        val dialog = ThemeManager.dialog(this)
            .setTitle("Hapus akun?")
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
        ThemeManager.tintDialog(dialog)
    }

    // ================= Pengaturan =================
    private fun settingsState(): SettingsUiState = SettingsUiState(
        themeMode = when (ThemeManager.mode(this)) {
            ThemeMode.TERANG -> SettingsThemeMode.LIGHT
            ThemeMode.GELAP -> SettingsThemeMode.DARK
            ThemeMode.SISTEM -> SettingsThemeMode.SYSTEM
        },
        accountSort = when (accountPrefs.sortMode) {
            SortMode.NAMA -> SettingsAccountSort.NAME
            SortMode.FAVORIT_DULU -> SettingsAccountSort.FAVORITES_FIRST
            SortMode.TERAKHIR_DIBUKA -> SettingsAccountSort.LAST_OPENED
            SortMode.SESI_AKTIF_DULU -> SettingsAccountSort.ACTIVE_SESSION_FIRST
        },
        accountFilter = when (accountPrefs.sessionFilter) {
            SessionFilter.SEMUA -> SettingsAccountFilter.ALL
            SessionFilter.AKTIF -> SettingsAccountFilter.WITH_SESSION
            SessionFilter.BELUM_MASUK -> SettingsAccountFilter.WITHOUT_SESSION
            SessionFilter.FAVORIT -> SettingsAccountFilter.FAVORITES
        },
        accountCount = store.accounts().size,
        customServices = store.customServices(),
        customServiceAccountCounts = store.customServices()
            .associate { it.id to store.accountsOf(it.id).size },
        proxyEnabled = store.proxyEnabled(),
        proxySummary = if (store.proxyHost().isNotBlank() && store.proxyPort() > 0) {
            "${store.proxyHost()}:${store.proxyPort()}"
        } else "",
        appVersion = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        }.getOrDefault(""),
        packageName = packageName
    )

    private fun refreshSettings() {
        settingsPanel?.refresh(settingsState())
    }

    private fun showSettings() {
        val panel = SettingsUi.buildPanel(
            this,
            settingsState(),
            SettingsUiCallbacks(
                onThemeModeChange = { mode ->
                    ThemeManager.setMode(
                        this,
                        when (mode) {
                            SettingsThemeMode.LIGHT -> ThemeMode.TERANG
                            SettingsThemeMode.DARK -> ThemeMode.GELAP
                            SettingsThemeMode.SYSTEM -> ThemeMode.SISTEM
                        }
                    )
                    settingsDialog?.dismiss()
                    recreate()
                },
                onAccountSortChange = { sort ->
                    accountPrefs.sortMode = when (sort) {
                        SettingsAccountSort.NAME -> SortMode.NAMA
                        SettingsAccountSort.FAVORITES_FIRST -> SortMode.FAVORIT_DULU
                        SettingsAccountSort.LAST_OPENED -> SortMode.TERAKHIR_DIBUKA
                        SettingsAccountSort.ACTIVE_SESSION_FIRST -> SortMode.SESI_AKTIF_DULU
                    }
                    renderList()
                },
                onAccountFilterChange = { filter ->
                    accountPrefs.sessionFilter = when (filter) {
                        SettingsAccountFilter.ALL -> SessionFilter.SEMUA
                        SettingsAccountFilter.WITH_SESSION -> SessionFilter.AKTIF
                        SettingsAccountFilter.WITHOUT_SESSION -> SessionFilter.BELUM_MASUK
                        SettingsAccountFilter.FAVORITES -> SessionFilter.FAVORIT
                    }
                    renderList()
                },
                onAddCustomService = { addCustomServiceDialog() },
                onEditCustomService = { svc ->
                    SettingsUi.showCustomServiceDialog(this, svc) { name, url ->
                        if (store.editCustomService(svc.id, name, url) == null) {
                            toast("URL tidak valid")
                        } else {
                            toast("Layanan $name diperbarui")
                        }
                        refreshSettings()
                        renderList()
                    }
                },
                onDeleteCustomService = { svc ->
                    // Konfirmasi sudah ditampilkan panel; jangan dobel.
                    store.deleteCustomService(svc.id)
                    if (SingleSlotCache.serviceId == svc.id) SingleSlotCache.clear()
                    refreshSettings()
                    renderList()
                    toast("Layanan ${svc.name} dihapus beserta akunnya")
                },
                onToggleProxy = { wantOn ->
                    if (wantOn && (store.proxyHost().isBlank() || store.proxyPort() <= 0)) {
                        // Switch panel bergerak optimistis: kembalikan ke keadaan asli.
                        refreshSettings()
                        showProxyDialog()
                    } else {
                        store.setProxyEnabled(wantOn)
                        val ok = ProxySettings.apply(this)
                        refreshProxyChip()
                        refreshSettings()
                        if (!ok) toast("WebView perangkat ini tidak mendukung proxy override")
                        else toast(ProxySettings.statusText(this))
                    }
                },
                onOpenProxySettings = { showProxyDialog() },
                onExportAllCookies = { exportAllCookies() },
                onImportAllCookies = {
                    pendingImportAccount = null
                    pendingImportAll = true
                    pendingSyncImport = false
                    pickFile()
                },
                onExportSync = {
                    pendingExportText = store.buildSyncJson().toString(2)
                    pendingExportFileName = "cloneku-sync.json"
                    createFile(pendingExportFileName, "application/json")
                },
                onImportSync = {
                    pendingImportAccount = null
                    pendingImportAll = false
                    pendingSyncImport = true
                    pickFile()
                },
                onBack = { settingsDialog?.dismiss() }
            )
        )
        settingsPanel = panel
        val dialog = ThemeManager.dialog(this)
            .setView(panel.view)
            .show()
        ThemeManager.tintDialog(dialog)
        settingsDialog = dialog
        dialog.setOnDismissListener {
            settingsPanel = null
            settingsDialog = null
            renderList()
        }
    }

    private fun addCustomServiceDialog() {
        SettingsUi.showCustomServiceDialog(this, null) { name, url ->
            val svc = store.addCustomService(name, url)
            if (svc == null) {
                toast("URL tidak valid")
            } else {
                currentTab = ServiceCategory.CUSTOM
                if (::navBar.isInitialized) navBar.setSelected(ServiceCategory.CUSTOM)
                expandedServices.add(svc.id)
                renderList()
                toast("Layanan $name ditambahkan")
            }
            refreshSettings()
        }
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
        refreshSettings()
        if (!ok) toast("WebView perangkat ini tidak mendukung proxy override")
        else toast(ProxySettings.statusText(this))
    }

    private fun showProxyDialog() {
        val layout = GlassUi.column(this).apply {
            setPadding(
                GlassUi.dp(this@MainActivity, 20), GlassUi.dp(this@MainActivity, 12),
                GlassUi.dp(this@MainActivity, 20), 0
            )
        }
        fun field(hintText: String, value: String, type: Int = InputType.TYPE_CLASS_TEXT) =
            EditText(this).apply {
                layoutParams = GlassUi.matchWrap()
                hint = hintText
                inputType = type
                setText(value)
                setTextColor(GlassUi.INK)
                setHintTextColor(GlassUi.SUB)
            }
        val hostInput = field("Host proxy, mis. proxy.contoh.com", store.proxyHost())
        val portInput = field(
            "Port proxy",
            if (store.proxyPort() > 0) store.proxyPort().toString() else "",
            InputType.TYPE_CLASS_NUMBER
        )
        val userInput = field("Username (boleh kosong)", store.proxyUsername())
        val passInput = field(
            "Password (boleh kosong)", store.proxyPassword(),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        )
        val showPass = CheckBox(this).apply {
            text = "Tampilkan password"
            setTextColor(GlassUi.INK)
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

        val dialog = ThemeManager.dialog(this)
            .setTitle("Pengaturan proxy")
            .setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                val host = hostInput.text.toString().trim()
                val port = portInput.text.toString().trim().toIntOrNull() ?: 0
                if (host.isBlank() || port !in 1..65535) {
                    toast("Host dan port proxy (1-65535) wajib valid")
                    refreshSettings()
                    return@setPositiveButton
                }
                store.saveProxy(host, port, userInput.text.toString(), passInput.text.toString())
                store.setProxyEnabled(true)
                ProxySettings.apply(this)
                refreshProxyChip()
                refreshSettings()
                toast("Proxy disimpan dan dinyalakan")
            }
            .setNeutralButton("Pakai default") { _, _ ->
                store.clearProxy()
                store.setProxyEnabled(false)
                ProxySettings.apply(this)
                refreshProxyChip()
                refreshSettings()
                toast("Proxy dikosongkan (default OFF)")
            }
            .setNegativeButton("Batal") { _, _ -> refreshSettings() }
            .show()
        ThemeManager.tintDialog(dialog)
    }

    // ================= Export / Import =================
    private fun exportAccountCookies(svc: ServiceDef, acc: Account) {
        val cookies = store.cookiesOf(acc)
        if (cookies.isEmpty()) {
            toast("Belum ada cookie tersimpan untuk akun ini. Buka akunnya dan login dulu.")
            return
        }
        val formats = arrayOf("JSON CloneKu", "EditThisCookie", "Netscape cookies.txt")
        val dialog = ThemeManager.dialog(this)
            .setTitle("Export cookie — ${acc.displayName(svc.name)}")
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
        ThemeManager.tintDialog(dialog)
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
                // File rusak/format asing tidak boleh membuat aplikasi crash.
                runCatching {
                    when {
                        pendingSyncImport -> importSync(text)
                        pendingImportAll -> importAll(text)
                        pendingImportAccount != null -> importToAccount(pendingImportAccount!!, text)
                    }
                }.onFailure { toast("File tidak bisa diimpor: format tidak dikenali") }
                pendingImportAccount = null
                pendingImportAll = false
                pendingSyncImport = false
                store.invalidateSessionCache()
                refreshSettings()
                renderList()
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
                    if (it.number != number) {
                        store.updateAccount(it.copy(number = number))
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
