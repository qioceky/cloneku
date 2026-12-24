package id.cloneku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomServiceValidatorTest {

    private fun valid(name: String, url: String): CustomServiceValidator.Result.Valid {
        val result = CustomServiceValidator.validate(name, url)
        assertTrue("expected Valid for <$name> <$url>, got $result",
            result is CustomServiceValidator.Result.Valid)
        return result as CustomServiceValidator.Result.Valid
    }

    private fun invalid(name: String, url: String): CustomServiceValidator.Result.Invalid {
        val result = CustomServiceValidator.validate(name, url)
        assertTrue("expected Invalid for <$name> <$url>, got $result",
            result is CustomServiceValidator.Result.Invalid)
        return result as CustomServiceValidator.Result.Invalid
    }

    // ---------- Nama ----------

    @Test
    fun blankNameRejected() {
        val r = invalid("   ", "https://contoh.com")
        assertEquals(CustomServiceValidator.Field.NAME, r.field)
        assertTrue(r.message.contains("wajib"))
    }

    @Test
    fun nameTrimmedAndWhitespaceCollapsed() {
        assertEquals("Situs Saya", valid("  Situs   Saya  ", "contoh.com").name)
    }

    @Test
    fun overlongNameRejected() {
        val r = invalid("a".repeat(CustomServiceValidator.MAX_NAME_LENGTH + 1), "contoh.com")
        assertEquals(CustomServiceValidator.Field.NAME, r.field)
    }

    // ---------- Skema ----------

    @Test
    fun missingSchemeGetsHttps() {
        val r = valid("Contoh", "contoh.com")
        assertEquals("https://contoh.com", r.url)
        assertEquals("contoh.com", r.host)
        assertFalse(r.usesHttp)
    }

    @Test
    fun protocolRelativeGetsHttps() {
        assertEquals("https://contoh.com/login", valid("Contoh", "//contoh.com/login").url)
    }

    @Test
    fun httpAcceptedButFlagged() {
        val r = valid("Contoh", "http://contoh.com")
        assertEquals("http://contoh.com", r.url)
        assertTrue(r.usesHttp)
    }

    @Test
    fun schemeAndHostLowercasedPathPreserved() {
        val r = valid("Contoh", "HTTPS://App.Contoh.COM/Login?next=/Home")
        assertEquals("https://app.contoh.com/Login?next=/Home", r.url)
        assertEquals("app.contoh.com", r.host)
    }

    @Test
    fun dangerousSchemesRejected() {
        for (url in listOf(
            "javascript:alert(1)",
            "data:text/html;base64,SGVsbG8=",
            "file:///sdcard/berkas.html",
            "intent://contoh.com#Intent;scheme=https;end",
            "ftp://contoh.com",
            "chrome://settings"
        )) {
            val r = invalid("Contoh", url)
            assertEquals("url=$url", CustomServiceValidator.Field.URL, r.field)
            assertTrue("url=$url msg=${r.message}", r.message.contains("tidak didukung"))
        }
    }

    @Test
    fun schemeWithoutSlashesNormalized() {
        assertEquals("https://contoh.com", valid("Contoh", "https:contoh.com").url)
    }

    // ---------- Host ----------

    @Test
    fun blankUrlRejected() {
        assertEquals(CustomServiceValidator.Field.URL, invalid("Contoh", "  ").field)
    }

    @Test
    fun urlWithSpaceRejected() {
        assertTrue(invalid("Contoh", "https://contoh .com").message.contains("spasi"))
    }

    @Test
    fun singleLabelHostRejected() {
        assertTrue(invalid("Contoh", "https://contoh").message.contains("domain lengkap"))
    }

    @Test
    fun underscoreHostRejected() {
        invalid("Contoh", "https://situs_saya.contoh.com")
    }

    @Test
    fun hyphenEdgeLabelRejected() {
        invalid("Contoh", "https://-contoh.com")
        invalid("Contoh", "https://contoh-.com")
    }

    @Test
    fun trailingDotHostNormalized() {
        assertEquals("https://contoh.com", valid("Contoh", "contoh.com.").url)
    }

    @Test
    fun localhostAccepted() {
        val r = valid("Lokal", "localhost:3000/app")
        assertEquals("https://localhost:3000/app", r.url)
        assertEquals("localhost", r.host)
    }

    @Test
    fun ipv4AcceptedBrokenIpv4Rejected() {
        assertEquals("192.168.1.10", valid("Router", "192.168.1.10:8080").host)
        invalid("Router", "192.168.1.999")
        invalid("Router", "192.168.1")
    }

    @Test
    fun ipv6AcceptedHostWithBracketsLikeHostOf() {
        val r = valid("Lokal", "http://[::1]:8080/app")
        assertEquals("http://[::1]:8080/app", r.url)
        // hostOf() mengembalikan IPv6 dengan kurung siku; Valid.host sama persis.
        assertEquals("[::1]", r.host)
    }

    @Test
    fun idnHostConvertedToPunycode() {
        val r = valid("Contoh", "https://münchen.de")
        assertEquals("xn--mnchen-3ya.de", r.host)
        assertEquals("https://xn--mnchen-3ya.de", r.url)
    }

    // ---------- Port & kredensial ----------

    @Test
    fun hostPortWithoutSchemeAccepted() {
        val r = valid("Contoh", "contoh.com:8443/login")
        assertEquals("https://contoh.com:8443/login", r.url)
        assertEquals("contoh.com", r.host)
    }

    @Test
    fun invalidPortsRejected() {
        invalid("Contoh", "https://contoh.com:0")
        invalid("Contoh", "https://contoh.com:65536")
        invalid("Contoh", "https://contoh.com:abc")
        invalid("Contoh", "https://contoh.com:")
    }

    @Test
    fun credentialsInUrlRejected() {
        val r = invalid("Contoh", "https://user:rahasia@contoh.com")
        assertTrue(r.message.contains("username/password"))
    }

    // ---------- Konsistensi dengan hostOf (allowlist Store) ----------

    @Test
    fun validHostMatchesHostOfUrl() {
        for (url in listOf(
            "contoh.com",
            "https://App.Contoh.co.id:8443/login?x=1#atas",
            "localhost:3000",
            "192.168.0.1/admin",
            "http://[2001:db8::1]/app",
            "https://münchen.de"
        )) {
            val r = valid("Contoh", url)
            assertEquals("url=$url", r.host, hostOf(r.url))
        }
    }
}
