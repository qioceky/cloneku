package id.cloneku

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Penyimpanan lokal CloneKu: layanan kustom, akun, cookie per akun per host,
 * dan pengaturan proxy. Cookie sesi disimpan sebagai header string per host
 * (format bawaan CookieManager.getCookie).
 */
class Store(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("cloneku_data", Context.MODE_PRIVATE)
    private val cookiePrefs: SharedPreferences =
        context.getSharedPreferences("cloneku_cookies", Context.MODE_PRIVATE)

    /** Cache status sesi per akun (id akun -> punya cookie tersimpan). Null = perlu dibangun ulang. */
    private var sessionCache: MutableMap<String, Boolean>? = null

    // ---------- Layanan ----------
    fun customServices(): List<ServiceDef> {
        val raw = prefs.getString(KEY_CUSTOM_SERVICES, null) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return List(arr.length()) { ServiceDef.fromJson(arr.getJSONObject(it)) }
    }

    fun saveCustomServices(list: List<ServiceDef>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_CUSTOM_SERVICES, arr.toString()).apply()
    }

    fun allServices(): List<ServiceDef> = BuiltInServices.ALL + customServices()

    fun serviceById(id: String): ServiceDef? = allServices().firstOrNull { it.id == id }

    fun addCustomService(name: String, url: String): ServiceDef? {
        val host = hostOf(url) ?: return null
        val svc = ServiceDef(
            id = "custom-" + UUID.randomUUID().toString().take(8),
            name = name,
            url = url,
            hosts = listOf(host),
            maxAccounts = 100,
            category = ServiceCategory.CUSTOM,
            custom = true
        )
        saveCustomServices(customServices() + svc)
        return svc
    }

    /** Edit layanan kustom di tempat; id/akun/cookie tidak disentuh. */
    fun editCustomService(id: String, name: String, url: String): ServiceDef? {
        val host = hostOf(url) ?: return null
        val current = customServices()
        val existing = current.firstOrNull { it.id == id } ?: return null
        val updated = existing.copy(name = name, url = url, hosts = listOf(host))
        saveCustomServices(current.map { if (it.id == id) updated else it })
        return updated
    }

    fun deleteCustomService(id: String) {
        saveCustomServices(customServices().filterNot { it.id == id })
        val doomed = accounts().filter { it.serviceId == id }
        doomed.forEach { deleteCookiesOfAccount(it) }
        saveAccounts(accounts().filterNot { it.serviceId == id })
    }

    // ---------- Akun ----------
    fun accounts(): List<Account> {
        val raw = prefs.getString(KEY_ACCOUNTS, null) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return List(arr.length()) { Account.fromJson(arr.getJSONObject(it)) }
    }

    fun saveAccounts(list: List<Account>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_ACCOUNTS, arr.toString()).apply()
    }

    fun accountsOf(serviceId: String): List<Account> =
        accounts().filter { it.serviceId == serviceId }.sortedBy { it.number }

    fun addAccount(serviceId: String): Account? {
        val svc = serviceById(serviceId) ?: return null
        val current = accountsOf(serviceId)
        if (current.size >= svc.maxAccounts) return null
        val nextNumber = (current.maxOfOrNull { it.number } ?: 0) + 1
        val acc = Account(
            id = UUID.randomUUID().toString(),
            serviceId = serviceId,
            number = nextNumber
        )
        saveAccounts(accounts() + acc)
        return acc
    }

    fun updateAccount(account: Account) {
        // lastOpenedAt tidak boleh mundur: objek lama di tangan pemanggil
        // (mis. toggle favorit dari daftar sebelum akun dibuka) tidak boleh
        // menimpa cap waktu buka yang lebih baru di penyimpanan.
        saveAccounts(accounts().map { stored ->
            if (stored.id != account.id) stored
            else account.copy(lastOpenedAt = maxOf(stored.lastOpenedAt, account.lastOpenedAt))
        })
    }

    /**
     * Catat waktu akun dibuka (untuk sortir "Terakhir dibuka").
     * Hanya menyentuh field lastOpenedAt akun tersimpan — nama/favorit/cookie
     * tidak diubah. Objek [account] ikut diperbarui agar UI yang memegangnya
     * konsisten tanpa muat ulang. Mengembalikan false bila akun tidak ditemukan.
     */
    fun touchAccount(account: Account, now: Long = System.currentTimeMillis()): Boolean {
        val stamp = now.coerceAtLeast(0L)
        var found = false
        saveAccounts(accounts().map { stored ->
            if (stored.id == account.id) {
                found = true
                stored.copy(lastOpenedAt = maxOf(stored.lastOpenedAt, stamp))
            } else stored
        })
        if (found) account.lastOpenedAt = maxOf(account.lastOpenedAt, stamp)
        return found
    }

    /** Hapus akun SEKALIGUS cookie tersimpannya (perbaikan dari aplikasi asal). */
    fun deleteAccount(account: Account) {
        deleteCookiesOfAccount(account)
        saveAccounts(accounts().filterNot { it.id == account.id })
    }

    // ---------- Cookie per akun per host ----------
    private fun cookieKey(account: Account, host: String): String =
        "cookies_${account.serviceId}:${account.id}_$host"

    fun saveCookies(account: Account, hostCookies: Map<String, String>) {
        val editor = cookiePrefs.edit()
        hostCookies.forEach { (host, header) ->
            if (header.isBlank()) editor.remove(cookieKey(account, host))
            else editor.putString(cookieKey(account, host), header)
        }
        editor.apply()
        sessionCache = null
    }

    /** Paksa baca ulang status sesi (mis. sesudah WebViewActivity memanen cookie). */
    fun invalidateSessionCache() { sessionCache = null }

    /** Apakah akun punya cookie tersimpan — dari cache memori, bukan baca prefs per kartu. */
    fun hasSession(account: Account): Boolean {
        val cache = sessionCache ?: mutableMapOf<String, Boolean>().also { built ->
            cookiePrefs.all.keys.forEach { k ->
                // kunci: cookies_<serviceId>:<accountId>_<host>
                val id = k.substringAfter(":", "").substringBefore("_")
                if (id.isNotEmpty()) built[id] = true
            }
            sessionCache = built
        }
        return cache[account.id] == true
    }

    fun cookiesOf(account: Account): Map<String, String> {
        val prefix = "cookies_${account.serviceId}:${account.id}_"
        val result = mutableMapOf<String, String>()
        cookiePrefs.all.forEach { (k, v) ->
            if (k.startsWith(prefix) && v is String) {
                result[k.removePrefix(prefix)] = v
            }
        }
        return result
    }

    fun setCookiesOf(account: Account, hostCookies: Map<String, String>, merge: Boolean) {
        if (!merge) deleteCookiesOfAccount(account)
        saveCookies(account, hostCookies)
    }

    fun deleteCookiesOfAccount(account: Account) {
        val prefix = "cookies_${account.serviceId}:${account.id}_"
        val editor = cookiePrefs.edit()
        cookiePrefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.apply()
        sessionCache = null
    }

    // ---------- Proxy ----------
    fun proxyEnabled(): Boolean = prefs.getBoolean(KEY_PROXY_ENABLED, false)
    fun setProxyEnabled(value: Boolean) = prefs.edit().putBoolean(KEY_PROXY_ENABLED, value).apply()

    fun proxyHost(): String = prefs.getString(KEY_PROXY_HOST, "") ?: ""
    fun proxyPort(): Int = prefs.getInt(KEY_PROXY_PORT, 0)
    fun proxyUsername(): String = prefs.getString(KEY_PROXY_USER, "") ?: ""
    fun proxyPassword(): String = prefs.getString(KEY_PROXY_PASS, "") ?: ""

    fun saveProxy(host: String, port: Int, username: String, password: String) {
        prefs.edit()
            .putString(KEY_PROXY_HOST, host.trim())
            .putInt(KEY_PROXY_PORT, port)
            .putString(KEY_PROXY_USER, username)
            .putString(KEY_PROXY_PASS, password)
            .apply()
    }

    fun clearProxy() = saveProxy("", 0, "", "")

    // ---------- Sync file (tanpa password proxy) ----------
    fun buildSyncJson(): JSONObject {
        val root = JSONObject()
        root.put("app", "cloneku")
        root.put("version", 1)
        val svcArr = JSONArray()
        customServices().forEach { svcArr.put(it.toJson()) }
        root.put("customServices", svcArr)
        val accArr = JSONArray()
        accounts().forEach { acc ->
            val o = acc.toJson()
            val cookies = JSONObject()
            cookiesOf(acc).forEach { (host, header) -> cookies.put(host, header) }
            o.put("cookies", cookies)
            accArr.put(o)
        }
        root.put("accounts", accArr)
        return root
    }

    /** Impor sync dengan merge: akun yang sudah ada (serviceId+number) diperbarui. */
    fun importSyncJson(root: JSONObject): Int {
        val svcArr = root.optJSONArray("customServices") ?: JSONArray()
        val existingServices = customServices().toMutableList()
        for (i in 0 until svcArr.length()) {
            val svc = runCatching { ServiceDef.fromJson(svcArr.getJSONObject(i)) }.getOrNull() ?: continue
            if (existingServices.none { it.id == svc.id } && BuiltInServices.ALL.none { it.id == svc.id }) {
                existingServices.add(svc)
            }
        }
        saveCustomServices(existingServices)

        val accArr = root.optJSONArray("accounts") ?: return 0
        val current = accounts().toMutableList()
        var imported = 0
        for (i in 0 until accArr.length()) {
            val o = runCatching { accArr.getJSONObject(i) }.getOrNull() ?: continue
            val incoming = runCatching { Account.fromJson(o) }.getOrNull() ?: continue
            val matchIdx = current.indexOfFirst {
                it.serviceId == incoming.serviceId && it.number == incoming.number
            }
            val target: Account
            if (matchIdx >= 0) {
                target = current[matchIdx].copy(
                    nameOverride = incoming.nameOverride,
                    favorite = incoming.favorite,
                    // lastOpenedAt ikut sync (lewat Account.toJson), tetapi
                    // impor tidak boleh memundurkannya: ambil yang terbesar.
                    // File sync lama tanpa field ini terbaca 0 (fromJson),
                    // jadi cap lokal tetap utuh dan impor tidak gagal.
                    lastOpenedAt = maxOf(current[matchIdx].lastOpenedAt, incoming.lastOpenedAt)
                )
                current[matchIdx] = target
            } else {
                target = incoming
                current.add(target)
            }
            val cookiesObj = o.optJSONObject("cookies") ?: JSONObject()
            val map = mutableMapOf<String, String>()
            cookiesObj.keys().forEach { host -> map[host] = cookiesObj.optString(host, "") }
            setCookiesOf(target, map, merge = true)
            imported++
        }
        saveAccounts(current)
        return imported
    }

    companion object {
        private const val KEY_CUSTOM_SERVICES = "custom_services"
        private const val KEY_ACCOUNTS = "accounts"
        private const val KEY_PROXY_ENABLED = "proxy_enabled"
        private const val KEY_PROXY_HOST = "proxy_host"
        private const val KEY_PROXY_PORT = "proxy_port"
        private const val KEY_PROXY_USER = "proxy_user"
        private const val KEY_PROXY_PASS = "proxy_pass"
    }
}
