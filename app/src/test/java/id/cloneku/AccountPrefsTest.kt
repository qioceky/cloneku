package id.cloneku

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountPrefsTest {

    private fun acc(
        id: String,
        number: Int,
        name: String = "",
        favorite: Boolean = false,
        lastOpenedAt: Long = 0L,
        serviceId: String = "muse"
    ) = Account(
        id = id,
        serviceId = serviceId,
        number = number,
        nameOverride = name,
        favorite = favorite,
        lastOpenedAt = lastOpenedAt
    )

    private val budi = acc("a1", 1, name = "Budi", lastOpenedAt = 100L)
    private val ani = acc("a2", 2, name = "ani", favorite = true, lastOpenedAt = 300L)
    private val nomor3 = acc("a3", 3)
    private val nomor10 = acc("a4", 10, favorite = true, lastOpenedAt = 200L)
    private val all = listOf(budi, ani, nomor3, nomor10)

    private fun ids(list: List<Account>) = list.map { it.id }

    // ---------- Sortir ----------

    @Test
    fun sortNamaAkunBernomorDuluLaluAbjad() {
        // Tanpa nama khusus urut angka (3 sebelum 10), lalu nama A-Z
        // case-insensitive ("ani" sebelum "Budi").
        assertEquals(
            listOf("a3", "a4", "a2", "a1"),
            ids(AccountPrefs.applySort(all, SortMode.NAMA))
        )
    }

    @Test
    fun sortNamaPakaiDisplayNameBilaDisuplai() {
        val sorted = AccountPrefs.applySort(all, SortMode.NAMA, nameOf = { it.displayName("Muse AI") })
        // Kunci = displayName persis yang dilihat pengguna:
        // "10 Muse AI" < "3 Muse AI" < "ani" < "Budi" (angka < huruf).
        assertEquals(listOf("a4", "a3", "a2", "a1"), ids(sorted))
    }

    @Test
    fun sortFavoritDulu() {
        // Favorit: nomor10 (bernomor) lalu ani; sisanya urutan nama.
        assertEquals(
            listOf("a4", "a2", "a3", "a1"),
            ids(AccountPrefs.applySort(all, SortMode.FAVORIT_DULU))
        )
    }

    @Test
    fun sortTerakhirDibukaBelumPernahDiBawah() {
        assertEquals(
            listOf("a2", "a4", "a1", "a3"),
            ids(AccountPrefs.applySort(all, SortMode.TERAKHIR_DIBUKA))
        )
    }

    @Test
    fun sortSesiAktifDulu() {
        val active = setOf("a1", "a3")
        val sorted = AccountPrefs.applySort(all, SortMode.SESI_AKTIF_DULU, hasSession = { it.id in active })
        // Bersesi dulu (budi 100 sebelum nomor3 0), lalu sisanya per recency.
        assertEquals(listOf("a1", "a3", "a2", "a4"), ids(sorted))
    }

    @Test
    fun sortTidakMengubahDaftarMasukan() {
        val input = all.toMutableList()
        AccountPrefs.applySort(input, SortMode.TERAKHIR_DIBUKA)
        assertEquals(listOf("a1", "a2", "a3", "a4"), ids(input))
    }

    // ---------- Filter ----------

    @Test
    fun filterSemuaAktifBelumMasukFavorit() {
        val active = setOf("a2", "a4")
        val has = { a: Account -> a.id in active }
        assertEquals(ids(all), ids(AccountPrefs.applyFilter(all, SessionFilter.SEMUA, has)))
        assertEquals(listOf("a2", "a4"), ids(AccountPrefs.applyFilter(all, SessionFilter.AKTIF, has)))
        assertEquals(listOf("a1", "a3"), ids(AccountPrefs.applyFilter(all, SessionFilter.BELUM_MASUK, has)))
        assertEquals(listOf("a2", "a4"), ids(AccountPrefs.applyFilter(all, SessionFilter.FAVORIT, has)))
    }

    @Test
    fun applyFilterLaluSortir() {
        val active = setOf("a1", "a2", "a4")
        val result = AccountPrefs.apply(
            all, SortMode.TERAKHIR_DIBUKA, SessionFilter.AKTIF,
            hasSession = { it.id in active }
        )
        assertEquals(listOf("a2", "a4", "a1"), ids(result))
    }

    @Test
    fun parseNamaEnumRusakJatuhKeDefault() {
        assertEquals(SortMode.TERAKHIR_DIBUKA, AccountPrefs.sortModeFromName("TERAKHIR_DIBUKA"))
        assertEquals(SortMode.NAMA, AccountPrefs.sortModeFromName("mode-dari-masa-depan"))
        assertEquals(SortMode.NAMA, AccountPrefs.sortModeFromName(null))
        assertEquals(SessionFilter.BELUM_MASUK, AccountPrefs.sessionFilterFromName("BELUM_MASUK"))
        assertEquals(SessionFilter.SEMUA, AccountPrefs.sessionFilterFromName(""))
        assertEquals(SessionFilter.SEMUA, AccountPrefs.sessionFilterFromName(null))
    }

    // ---------- Kompatibilitas JSON lama ----------

    @Test
    fun jsonLamaTanpaLastOpenedAtTerbacaNol() {
        // Persis format Account.toJson v1.2.0 (tanpa lastOpenedAt).
        val legacy = JSONObject(
            """{"id":"id-1","serviceId":"muse","number":1,"name":"Utama","favorite":true}"""
        )
        val parsed = Account.fromJson(legacy)
        assertEquals("id-1", parsed.id)
        assertEquals("Utama", parsed.nameOverride)
        assertTrue(parsed.favorite)
        assertEquals(0L, parsed.lastOpenedAt)
    }

    @Test
    fun jsonSyncLamaDenganCookiesTetapTerbaca() {
        // Entri akun di file sync lama: field akun + "cookies" bersarang.
        val legacySyncEntry = JSONObject(
            """{"id":"id-2","serviceId":"instagram","number":2,"name":"","favorite":false,""" +
                """"cookies":{"instagram.com":"sessionid=abc"}}"""
        )
        val parsed = Account.fromJson(legacySyncEntry)
        assertEquals(2, parsed.number)
        assertEquals(0L, parsed.lastOpenedAt)
    }

    @Test
    fun roundTripLastOpenedAt() {
        val original = acc("a9", 9, name = "Sembilan", favorite = true, lastOpenedAt = 1_700_000_000_000L)
        val parsed = Account.fromJson(JSONObject(original.toJson().toString()))
        assertEquals(original, parsed)
        assertEquals(1_700_000_000_000L, parsed.lastOpenedAt)
    }

    @Test
    fun lastOpenedAtNegatifDijepitKeNol() {
        val parsed = Account.fromJson(
            JSONObject("""{"id":"x","serviceId":"muse","number":1,"lastOpenedAt":-5}""")
        )
        assertEquals(0L, parsed.lastOpenedAt)
    }
}
