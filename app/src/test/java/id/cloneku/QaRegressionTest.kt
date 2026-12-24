package id.cloneku

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regresi QA v1.3.0 (lane 10) — invarian keamanan & parsing murni yang
 * belum dicakup CookieIOTest: allowlist host (kamera/mik + host luar),
 * tepi format cookie, dan round-trip JSON model.
 * Semua test hijau di kode v1.2.0; celah yang masih merah dicatat di
 * laporan QA (parse JSON non-objek, BOM, #HttpOnly_ Netscape).
 */
class QaRegressionTest {

    // ---------- Allowlist host: gerbang kamera/mik & host luar ----------
    private val googleHosts = listOf("muse.ai", "accounts.google.com", "google.com")

    @Test
    fun hostAllowedExactAndSubdomain() {
        assertTrue(hostAllowed("muse.ai", googleHosts))
        assertTrue(hostAllowed("www.muse.ai", googleHosts))
        assertTrue(hostAllowed("accounts.google.com", googleHosts))
        assertTrue(hostAllowed("mail.google.com", googleHosts))
    }

    @Test
    fun hostAllowedRejectsLookalikeSuffix() {
        // Tanpa titik pemisah, domain peniru tidak boleh lolos.
        assertFalse(hostAllowed("evilmuse.ai", googleHosts))
        assertFalse(hostAllowed("muse.ai.evil.com", googleHosts))
        assertFalse(hostAllowed("notgoogle.com", googleHosts))
        assertFalse(hostAllowed("google.com.evil.io", googleHosts))
    }

    @Test
    fun hostAllowedRejectsNullBlankAndEmptyAllowlist() {
        assertFalse(hostAllowed(null, googleHosts))
        assertFalse(hostAllowed("", googleHosts))
        assertFalse(hostAllowed("   ", googleHosts))
        assertFalse(hostAllowed("muse.ai", emptyList()))
    }

    @Test
    fun hostAllowedCaseInsensitive() {
        assertTrue(hostAllowed("WWW.MUSE.AI", googleHosts))
        assertTrue(hostAllowed("muse.ai", listOf("MUSE.AI")))
    }

    @Test
    fun hostOfParsesAndLowercases() {
        assertEquals("www.instagram.com", hostOf("https://WWW.Instagram.com:443/path?q=1"))
        assertEquals("muse.ai", hostOf("https://user:pass@muse.ai/login"))
        assertNull(hostOf("bukan url"))
        assertNull(hostOf(""))
    }

    // ---------- Tepi parsing header cookie ----------
    @Test
    fun headerToPairsKeepsEqualsInsideValue() {
        val pairs = CookieIO.headerToPairs("token=abc==; theme=dark").toMap()
        assertEquals("abc==", pairs["token"])
        assertEquals("dark", pairs["theme"])
    }

    @Test
    fun headerToPairsDropsNamelessAndKeepsEmptyValue() {
        val pairs = CookieIO.headerToPairs("=tanpa-nama; kosong=; ; a=1").toMap()
        assertEquals("", pairs["kosong"])
        assertEquals("1", pairs["a"])
        assertEquals(2, pairs.size)
    }

    @Test
    fun mergeHeadersWithEmptySide() {
        assertEquals("a=1", CookieIO.mergeHeaders("", "a=1"))
        assertEquals("a=1", CookieIO.mergeHeaders("a=1", ""))
        assertEquals("", CookieIO.mergeHeaders("", ""))
    }

    // ---------- Format impor: penolakan & normalisasi domain ----------
    @Test
    fun parseCloneKuJsonRejectsForeignApp() {
        assertNull(CookieIO.parseCloneKuJson("""{"app":"lain","cookies":[]}"""))
        assertNull(CookieIO.parseCloneKuJson("""{"cookies":[]}"""))
        assertNull(CookieIO.parseCloneKuJson("bukan json"))
    }

    @Test
    fun parseEditThisCookieNormalizesLeadingDotDomain() {
        val parsed = CookieIO.parseEditThisCookie(
            """[{"name":"SID","value":"xyz","domain":".google.com","path":"/"}]"""
        )
        assertNotNull(parsed)
        assertEquals("SID=xyz", parsed!!["google.com"])
    }

    @Test
    fun parseEditThisCookieEmptyArrayIsNull() {
        assertNull(CookieIO.parseEditThisCookie("[]"))
        assertNull(CookieIO.parseEditThisCookie("""[{"name":"","domain":""}]"""))
    }

    @Test
    fun parseNetscapeSkipsCommentsAndShortLines() {
        val text = "# Netscape HTTP Cookie File\n" +
            "baris-pendek\n" +
            ".muse.ai\tTRUE\t/\tTRUE\t4102444800\tsession\tabc\n"
        val parsed = CookieIO.parseNetscape(text)
        assertNotNull(parsed)
        assertEquals("session=abc", parsed!!["muse.ai"])
    }

    @Test
    fun exportAllContainsNoProxyOrPasswordFields() {
        // Password proxy tidak boleh ikut export cookie semua akun.
        val acc = Account(id = "id-1", serviceId = "muse", number = 1)
        val text = CookieIO.exportCloneKuJsonAll(
            listOf(acc to mapOf("muse.ai" to "session=abc"))
        ).lowercase()
        assertFalse(text.contains("password"))
        assertFalse(text.contains("proxy"))
    }

    // ---------- Round-trip JSON model (dipakai sync & prefs) ----------
    @Test
    fun accountJsonRoundTrip() {
        val acc = Account(
            id = "id-9", serviceId = "instagram", number = 7,
            nameOverride = "Akun Utama", favorite = true
        )
        val back = Account.fromJson(JSONObject(acc.toJson().toString()))
        assertEquals(acc, back)
        assertEquals("Akun Utama", back.displayName("Instagram"))
        assertEquals(
            "7 Instagram",
            Account(id = "x", serviceId = "instagram", number = 7).displayName("Instagram")
        )
    }

    @Test
    fun serviceDefJsonRoundTripAndCategoryFallback() {
        val svc = ServiceDef(
            id = "custom-abc", name = "Contoh", url = "https://contoh.com",
            hosts = listOf("contoh.com"), maxAccounts = 100,
            category = ServiceCategory.CUSTOM, custom = true
        )
        assertEquals(svc, ServiceDef.fromJson(JSONObject(svc.toJson().toString())))

        // JSON lama/rusak tanpa category yang dikenal -> CUSTOM, bukan crash.
        val legacy = JSONObject(
            """{"id":"custom-x","name":"X","url":"https://x.example","hosts":["x.example"]}"""
        )
        assertEquals(ServiceCategory.CUSTOM, ServiceDef.fromJson(legacy).category)
        val bogus = JSONObject(
            """{"id":"custom-y","name":"Y","url":"https://y.example","hosts":[],"category":"NGACO"}"""
        )
        assertEquals(ServiceCategory.CUSTOM, ServiceDef.fromJson(bogus).category)
    }
}
