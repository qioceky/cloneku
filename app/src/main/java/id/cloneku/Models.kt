package id.cloneku

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale

enum class ServiceCategory { AI, SOCIAL, CUSTOM }

data class ServiceDef(
    val id: String,
    val name: String,
    val url: String,
    val hosts: List<String>,
    val maxAccounts: Int,
    val category: ServiceCategory,
    val custom: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("url", url)
        put("hosts", JSONArray(hosts)); put("max", maxAccounts)
        put("category", category.name); put("custom", custom)
    }

    companion object {
        fun fromJson(o: JSONObject): ServiceDef {
            val hostsArr = o.optJSONArray("hosts") ?: JSONArray()
            val hosts = List(hostsArr.length()) { hostsArr.optString(it) }
            return ServiceDef(
                id = o.getString("id"),
                name = o.getString("name"),
                url = o.getString("url"),
                hosts = hosts,
                maxAccounts = o.optInt("max", 100),
                category = runCatching { ServiceCategory.valueOf(o.optString("category", "CUSTOM")) }
                    .getOrDefault(ServiceCategory.CUSTOM),
                custom = o.optBoolean("custom", false)
            )
        }
    }
}

data class Account(
    val id: String,
    val serviceId: String,
    val number: Int,
    var nameOverride: String = "",
    var favorite: Boolean = false,
    /** Epoch millis terakhir akun dibuka; 0 = belum pernah dibuka / data lama. */
    var lastOpenedAt: Long = 0L
) {
    fun displayName(serviceName: String): String =
        if (nameOverride.isBlank()) "$number $serviceName" else nameOverride

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("serviceId", serviceId); put("number", number)
        put("name", nameOverride); put("favorite", favorite)
        put("lastOpenedAt", lastOpenedAt)
    }

    companion object {
        fun fromJson(o: JSONObject): Account = Account(
            id = o.getString("id"),
            serviceId = o.getString("serviceId"),
            number = o.getInt("number"),
            nameOverride = o.optString("name", ""),
            favorite = o.optBoolean("favorite", false),
            // Kompatibel mundur: JSON lama (v1.2.0 ke bawah) tanpa field ini
            // terbaca sebagai 0; nilai negatif/rusak dijepit ke 0.
            lastOpenedAt = o.optLong("lastOpenedAt", 0L).coerceAtLeast(0L)
        )
    }
}

object BuiltInServices {
    val ALL: List<ServiceDef> = listOf(
        ServiceDef(
            id = "muse", name = "Muse AI", url = "https://muse.ai",
            hosts = listOf("muse.ai", "accounts.google.com", "google.com"),
            maxAccounts = 1000, category = ServiceCategory.AI
        ),
        ServiceDef(
            id = "instagram", name = "Instagram", url = "https://www.instagram.com",
            hosts = listOf("instagram.com", "facebook.com"),
            maxAccounts = 100, category = ServiceCategory.SOCIAL
        ),
        ServiceDef(
            id = "facebook", name = "Facebook", url = "https://www.facebook.com",
            hosts = listOf("facebook.com", "messenger.com"),
            maxAccounts = 100, category = ServiceCategory.SOCIAL
        ),
        ServiceDef(
            id = "tiktok", name = "TikTok", url = "https://www.tiktok.com",
            hosts = listOf("tiktok.com"),
            maxAccounts = 100, category = ServiceCategory.SOCIAL
        ),
        ServiceDef(
            id = "youtube", name = "YouTube", url = "https://www.youtube.com",
            hosts = listOf("youtube.com", "accounts.google.com", "google.com"),
            maxAccounts = 100, category = ServiceCategory.SOCIAL
        ),
        ServiceDef(
            id = "x", name = "X", url = "https://x.com",
            hosts = listOf("x.com", "twitter.com"),
            maxAccounts = 100, category = ServiceCategory.SOCIAL
        ),
        ServiceDef(
            id = "threads", name = "Threads", url = "https://www.threads.net",
            hosts = listOf("threads.net", "instagram.com"),
            maxAccounts = 100, category = ServiceCategory.SOCIAL
        )
    )
}

fun hostOf(url: String): String? = runCatching {
    URI(url).host?.lowercase(Locale.US)
}.getOrNull()

fun hostAllowed(host: String?, allowedHosts: List<String>): Boolean {
    if (host.isNullOrBlank()) return false
    val h = host.lowercase(Locale.US)
    return allowedHosts.any { a ->
        val al = a.lowercase(Locale.US)
        h == al || h.endsWith(".$al")
    }
}
