package id.cloneku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CookieIOTest {

    private val sample = mapOf(
        "muse.ai" to "session=abc; theme=dark",
        "google.com" to "SID=xyz"
    )

    @Test
    fun cloneKuJsonRoundTrip() {
        val text = CookieIO.exportCloneKuJson(sample)
        val parsed = CookieIO.parseCloneKuJson(text)
        assertNotNull(parsed)
        assertEquals("abc", CookieIO.headerToPairs(parsed!!["muse.ai"]!!).toMap()["session"])
        assertEquals("xyz", CookieIO.headerToPairs(parsed["google.com"]!!).toMap()["SID"])
    }

    @Test
    fun editThisCookieRoundTrip() {
        val text = CookieIO.exportEditThisCookie(sample)
        val parsed = CookieIO.parseEditThisCookie(text)
        assertNotNull(parsed)
        assertEquals("dark", CookieIO.headerToPairs(parsed!!["muse.ai"]!!).toMap()["theme"])
    }

    @Test
    fun netscapeRoundTrip() {
        val text = CookieIO.exportNetscape(sample)
        val parsed = CookieIO.parseNetscape(text)
        assertNotNull(parsed)
        assertEquals("abc", CookieIO.headerToPairs(parsed!!["muse.ai"]!!).toMap()["session"])
    }

    @Test
    fun mergeHeadersIncomingWins() {
        val merged = CookieIO.mergeHeaders("a=1; b=2", "b=99; c=3")
        val map = CookieIO.headerToPairs(merged).toMap()
        assertEquals("1", map["a"])
        assertEquals("99", map["b"])
        assertEquals("3", map["c"])
    }

    @Test
    fun parseAnyRejectsGarbage() {
        assertNull(CookieIO.parseAny("bukan cookie sama sekali"))
    }

    @Test
    fun parseAllRoundTrip() {
        val acc = Account(id = "id-1", serviceId = "muse", number = 1)
        val text = CookieIO.exportCloneKuJsonAll(listOf(acc to sample))
        val parsed = CookieIO.parseCloneKuJsonAll(text)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.size)
        assertEquals("muse", parsed[0].first)
        assertEquals(1, parsed[0].second)
    }
}
