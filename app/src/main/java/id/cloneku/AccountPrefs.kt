package id.cloneku

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale

/** Mode sortir daftar akun. [label] siap tampil di UI (Bahasa Indonesia). */
enum class SortMode(val label: String) {
    NAMA("Nama"),
    FAVORIT_DULU("Favorit dulu"),
    TERAKHIR_DIBUKA("Terakhir dibuka"),
    SESI_AKTIF_DULU("Sesi aktif dulu")
}

/** Filter daftar akun berdasarkan status sesi/favorit. */
enum class SessionFilter(val label: String) {
    SEMUA("Semua"),
    AKTIF("Sesi aktif"),
    BELUM_MASUK("Belum masuk"),
    FAVORIT("Favorit")
}

/**
 * Sortir & filter akun — fungsi murni (tanpa Android, tanpa mengubah daftar
 * masukan) agar bisa di-unit-test dan dipakai ulang dari UI mana pun.
 *
 * Status sesi tidak disimpan di [Account]; pemanggil menyuplai [hasSession],
 * biasanya `store::hasSession`.
 *
 * Semua mode deterministik: seri (tie) selalu dipecah sampai unik dengan
 * urutan nama efektif → serviceId → number → id, jadi daftar tidak "melompat"
 * antar-render untuk data yang sama.
 */
object AccountPrefs {

    /**
     * Urutkan [list] menurut [mode]; daftar masukan tidak diubah.
     *
     * - [SortMode.NAMA]: nama efektif A→Z (case-insensitive). Nama efektif =
     *   [nameOf] bila disuplai (mis. `{ it.displayName(svc.name) }`), selain
     *   itu nameOverride; akun tanpa nama khusus diurutkan menurut number
     *   (akun bernomor tampil lebih dulu, urut angka, bukan leksikografis).
     * - [SortMode.FAVORIT_DULU]: favorit di atas, lalu urutan NAMA.
     * - [SortMode.TERAKHIR_DIBUKA]: lastOpenedAt terbesar di atas; akun yang
     *   belum pernah dibuka (0) di bawah, lalu urutan NAMA.
     * - [SortMode.SESI_AKTIF_DULU]: akun bersesi di atas, lalu terakhir
     *   dibuka, lalu urutan NAMA. Tanpa [hasSession] semua dianggap belum
     *   masuk sehingga hasilnya setara TERAKHIR_DIBUKA.
     */
    fun applySort(
        list: List<Account>,
        mode: SortMode,
        hasSession: (Account) -> Boolean = { false },
        nameOf: ((Account) -> String)? = null
    ): List<Account> {
        val byName = nameComparator(nameOf)
        return when (mode) {
            SortMode.NAMA -> list.sortedWith(byName)
            SortMode.FAVORIT_DULU -> list.sortedWith(
                compareByDescending<Account> { it.favorite }.then(byName)
            )
            SortMode.TERAKHIR_DIBUKA -> list.sortedWith(
                compareByDescending<Account> { it.lastOpenedAt }.then(byName)
            )
            SortMode.SESI_AKTIF_DULU -> {
                // Hitung status sesi sekali per akun, bukan per perbandingan.
                val session = list.associate { it.id to hasSession(it) }
                list.sortedWith(
                    compareByDescending<Account> { session[it.id] == true }
                        .thenByDescending { it.lastOpenedAt }
                        .then(byName)
                )
            }
        }
    }

    /** Saring [list] menurut [filter]; daftar masukan tidak diubah. */
    fun applyFilter(
        list: List<Account>,
        filter: SessionFilter,
        hasSession: (Account) -> Boolean = { false }
    ): List<Account> = when (filter) {
        SessionFilter.SEMUA -> list.toList()
        SessionFilter.AKTIF -> list.filter { hasSession(it) }
        SessionFilter.BELUM_MASUK -> list.filter { !hasSession(it) }
        SessionFilter.FAVORIT -> list.filter { it.favorite }
    }

    /** Filter lalu sortir — jalur yang biasanya dipakai UI daftar akun. */
    fun apply(
        list: List<Account>,
        mode: SortMode,
        filter: SessionFilter,
        hasSession: (Account) -> Boolean = { false },
        nameOf: ((Account) -> String)? = null
    ): List<Account> = applySort(applyFilter(list, filter, hasSession), mode, hasSession, nameOf)

    /** Parse nama enum tersimpan; nilai rusak/asing jatuh ke default aman. */
    fun sortModeFromName(name: String?): SortMode =
        SortMode.entries.firstOrNull { it.name == name } ?: SortMode.NAMA

    /** Parse nama enum tersimpan; nilai rusak/asing jatuh ke default aman. */
    fun sessionFilterFromName(name: String?): SessionFilter =
        SessionFilter.entries.firstOrNull { it.name == name } ?: SessionFilter.SEMUA

    private fun nameComparator(nameOf: ((Account) -> String)?): Comparator<Account> =
        compareBy<Account> { effectiveNameKey(it, nameOf) }
            .thenBy { it.serviceId }
            .thenBy { it.number }
            .thenBy { it.id }

    private fun effectiveNameKey(account: Account, nameOf: ((Account) -> String)?): String {
        val supplied = nameOf?.invoke(account)?.trim().orEmpty()
        if (supplied.isNotEmpty()) return supplied.lowercase(Locale.ROOT)
        val override = account.nameOverride.trim()
        // Akun tanpa nama khusus: kunci angka ber-padding agar "2" < "10"
        // dan akun bernomor mendahului akun bernama huruf.
        return if (override.isNotEmpty()) override.lowercase(Locale.ROOT)
        else account.number.toString().padStart(6, '0')
    }
}

/**
 * Penyimpanan pilihan sortir/filter (global, bukan per layanan) di
 * SharedPreferences terpisah dari data akun/cookie, jadi pilihan tampilan
 * tidak ikut file sync dan tidak menyentuh logika cookie/proxy/export.
 */
class AccountPrefsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var sortMode: SortMode
        get() = AccountPrefs.sortModeFromName(prefs.getString(KEY_SORT_MODE, null))
        set(value) = prefs.edit().putString(KEY_SORT_MODE, value.name).apply()

    var sessionFilter: SessionFilter
        get() = AccountPrefs.sessionFilterFromName(prefs.getString(KEY_SESSION_FILTER, null))
        set(value) = prefs.edit().putString(KEY_SESSION_FILTER, value.name).apply()

    companion object {
        private const val PREFS_NAME = "cloneku_account_prefs"
        private const val KEY_SORT_MODE = "sort_mode"
        private const val KEY_SESSION_FILTER = "session_filter"
    }
}
