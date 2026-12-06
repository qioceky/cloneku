package id.cloneku

import org.json.JSONArray
import org.json.JSONObject

/**
 * Export/import cookie dalam 3 format:
 * 1. JSON sendiri CloneKu: {"app":"cloneku","cookies":[{"host":..,"header":..}]}
 *    atau gabungan banyak akun: {"app":"cloneku","accounts":[{serviceId,number,cookies:{host:header}}]}
 * 2. EditThisCookie: array [{name,value,domain,path,secure,httpOnly,expirationDate}]
 * 3. Netscape cookies.txt: domain \t flag \t path \t secure \t expires \t name \t value
 *
 * CookieManager Android hanya memberi pasangan name=value, jadi atribut
 * path/secure/expires diekspor dengan nilai aman bawaan.
 */
object CookieIO {

    fun headerToPairs(header: String): List<Pair<String, String>> =
        header.split(";").mapNotNull { part ->
            val p = part.trim()
            val idx = p.indexOf('=')
            if (idx <= 0) null else p.substring(0, idx).trim() to p.substring(idx + 1).trim()
        }

    fun pairsToHeader(pairs: List<Pair<String, String>>): String =
        pairs.joinToString("; ") { "${it.first}=${it.second}" }

    /** Gabungkan dua header: pasangan dari [incoming] menimpa nama yang sama di [existing]. */
    fun mergeHeaders(existing: String, incoming: String): String {
        val map = LinkedHashMap<String, String>()
        headerToPairs(existing).forEach { map[it.first] = it.second }
        headerToPairs(incoming).forEach { map[it.first] = it.second }
        return pairsToHeader(map.entries.map { it.key to it.value })
    }

    // ---------- Format 1: JSON CloneKu ----------
    fun exportCloneKuJson(hostCookies: Map<String, String>): String {
        val arr = JSONArray()
        hostCookies.forEach { (host, header) ->
            arr.put(JSONObject().put("host", host).put("header", header))
        }
        return JSONObject().put("app", "cloneku").put("cookies", arr).toString(2)
    }

    fun exportCloneKuJsonAll(accounts: List<Pair<Account, Map<String, String>>>): String {
        val accArr = JSONArray()
        accounts.forEach { (acc, cookies) ->
            val o = JSONObject()
            o.put("serviceId", acc.serviceId)
            o.put("number", acc.number)
            val c = JSONObject()
            cookies.forEach { (host, header) -> c.put(host, header) }
            o.put("cookies", c)
            accArr.put(o)
        }
        return JSONObject().put("app", "cloneku").put("accounts", accArr).toString(2)
    }

    fun parseCloneKuJson(text: String): Map<String, String>? {
        val root = runCatching { JSONObject(text.trim()) }.getOrNull() ?: return null
        if (root.optString("app") != "cloneku") return null
        val arr = root.optJSONArray("cookies") ?: return null
        val result = mutableMapOf<String, String>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val host = o.optString("host", "")
            val header = o.optString("header", "")
            if (host.isNotBlank() && header.isNotBlank()) result[host] = header
        }
        return result
    }

    fun parseCloneKuJsonAll(text: String): List<Triple<String, Int, Map<String, String>>>? {
        val root = runCatching { JSONObject(text.trim()) }.getOrNull() ?: return null
        if (root.optString("app") != "cloneku") return null
        val arr = root.optJSONArray("accounts") ?: return null
        val result = mutableListOf<Triple<String, Int, Map<String, String>>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val cookiesObj = o.optJSONObject("cookies") ?: continue
            val map = mutableMapOf<String, String>()
            cookiesObj.keys().forEach { host -> map[host] = cookiesObj.optString(host, "") }
            result.add(Triple(o.optString("serviceId", ""), o.optInt("number", 0), map))
        }
        return result
    }

    // ---------- Format 2: EditThisCookie ----------
    fun exportEditThisCookie(hostCookies: Map<String, String>): String {
        val arr = JSONArray()
        hostCookies.forEach { (host, header) ->
            headerToPairs(header).forEach { (name, value) ->
                arr.put(
                    JSONObject()
                        .put("name", name)
                        .put("value", value)
                        .put("domain", host)
                        .put("path", "/")
                        .put("secure", true)
                        .put("httpOnly", false)
                        .put("hostOnly", false)
                        .put("session", false)
                        .put("expirationDate", 4102444800L) // 2100-01-01
                )
            }
        }
        return arr.toString(2)
    }

    fun parseEditThisCookie(text: String): Map<String, String>? {
        val arr = runCatching { JSONArray(text.trim()) }.getOrNull() ?: return null
        val byHost = mutableMapOf<String, MutableList<Pair<String, String>>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "")
            val value = o.optString("value", "")
            val domain = o.optString("domain", "").trim().trimStart('.')
            if (name.isBlank() || domain.isBlank()) continue
            byHost.getOrPut(domain) { mutableListOf() }.add(name to value)
        }
        if (byHost.isEmpty()) return null
        return byHost.mapValues { pairsToHeader(it.value) }
    }

    // ---------- Format 3: Netscape cookies.txt ----------
    fun exportNetscape(hostCookies: Map<String, String>): String {
        val sb = StringBuilder()
        sb.appendLine("# Netscape HTTP Cookie File")
        sb.appendLine("# Diekspor dari CloneKu")
        hostCookies.forEach { (host, header) ->
            headerToPairs(header).forEach { (name, value) ->
                sb.appendLine("$host\tTRUE\t/\tTRUE\t4102444800\t$name\t$value")
            }
        }
        return sb.toString()
    }

    fun parseNetscape(text: String): Map<String, String>? {
        val byHost = mutableMapOf<String, MutableList<Pair<String, String>>>()
        text.lines().forEach { line ->
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("#")) return@forEach
            val parts = t.split("\t")
            if (parts.size < 7) return@forEach
            val domain = parts[0].trim().trimStart('.')
            val name = parts[5].trim()
            val value = parts[6].trim()
            if (domain.isBlank() || name.isBlank()) return@forEach
            byHost.getOrPut(domain) { mutableListOf() }.add(name to value)
        }
        if (byHost.isEmpty()) return null
        return byHost.mapValues { pairsToHeader(it.value) }
    }

    /** Deteksi format otomatis untuk impor per-akun. */
    fun parseAny(text: String): Map<String, String>? {
        val t = text.trim()
        return when {
            t.startsWith("{") -> parseCloneKuJson(t)
            t.startsWith("[") -> parseEditThisCookie(t)
            else -> parseNetscape(t)
        }
    }
}
