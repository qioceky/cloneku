package id.cloneku

import java.net.IDN
import java.util.Locale

/**
 * Validasi + normalisasi input layanan kustom (nama + URL).
 *
 * Fungsi murni tanpa Android/Store: dipakai dialog tambah/edit layanan
 * kustom dan diuji unit test JVM. Aturan:
 * - Nama wajib, dirapikan (trim + spasi ganda jadi satu), maks [MAX_NAME_LENGTH].
 * - URL tanpa skema dilengkapi `https://`; `//host` juga jadi https.
 * - Skema selain http/https ditolak (javascript:, data:, file:, intent:, …).
 * - Host harus domain lengkap / localhost / IP; label host divalidasi,
 *   domain internasional diubah ke punycode.
 * - Username/password di URL ditolak; port harus 1–65535.
 * - Hasil [Result.Valid.url] ternormalisasi: skema + host huruf kecil,
 *   path/query/fragment dipertahankan apa adanya.
 */
object CustomServiceValidator {

    const val MAX_NAME_LENGTH = 60
    const val MAX_URL_LENGTH = 2048

    enum class Field { NAME, URL }

    sealed interface Result {
        /**
         * @param host host ternormalisasi (punycode, huruf kecil; IPv6 dengan
         *   kurung siku) — persis sama dengan `hostOf(url)`, siap jadi allowlist.
         * @param usesHttp true bila skema http (tanpa enkripsi; UI memberi
         *   peringatan, dan cleartext diblokir manifest).
         */
        data class Valid(
            val name: String,
            val url: String,
            val host: String,
            val usesHttp: Boolean
        ) : Result

        data class Invalid(val field: Field, val message: String) : Result
    }

    fun validate(rawName: String, rawUrl: String): Result {
        val name = rawName.trim().replace(WHITESPACE_RUN, " ")
        if (name.isEmpty()) {
            return Result.Invalid(Field.NAME, "Nama layanan wajib diisi.")
        }
        if (name.length > MAX_NAME_LENGTH) {
            return Result.Invalid(
                Field.NAME,
                "Nama layanan terlalu panjang (maksimal $MAX_NAME_LENGTH karakter)."
            )
        }
        if (name.any { it.isISOControl() }) {
            return Result.Invalid(Field.NAME, "Nama layanan mengandung karakter yang tidak valid.")
        }
        return validateUrl(name, rawUrl)
    }

    private fun validateUrl(name: String, rawUrl: String): Result {
        fun invalid(message: String) = Result.Invalid(Field.URL, message)

        var input = rawUrl.trim()
        if (input.isEmpty()) return invalid("URL layanan wajib diisi.")
        if (input.length > MAX_URL_LENGTH) {
            return invalid("URL terlalu panjang (maksimal $MAX_URL_LENGTH karakter).")
        }
        if (input.any { it.isWhitespace() || it.isISOControl() }) {
            return invalid("URL tidak boleh mengandung spasi. Periksa lagi alamatnya.")
        }
        if ('\\' in input) {
            return invalid("URL tidak boleh mengandung karakter garis miring terbalik (\\). Gunakan /.")
        }

        // ---- Skema ----
        var scheme = "https"
        when {
            input.startsWith("//") -> input = input.removePrefix("//")
            "://" in input -> {
                val rawScheme = input.substringBefore("://")
                scheme = rawScheme.lowercase(Locale.US)
                if (scheme != "http" && scheme != "https") {
                    return invalid(
                        "Skema \"$rawScheme\" tidak didukung. Gunakan alamat http:// atau https://."
                    )
                }
                input = input.substringAfter("://")
            }
            else -> {
                // Bentuk "skema:isi" tanpa //. "contoh.com:8080" dan
                // "localhost:8080" adalah host:port, bukan skema.
                val colon = input.indexOf(':')
                if (colon > 0) {
                    val before = input.substring(0, colon)
                    val after = input.substring(colon + 1)
                    val looksLikeHostPort = '.' in before ||
                        before.equals("localhost", ignoreCase = true) ||
                        after.firstOrNull()?.isDigit() == true
                    if (!looksLikeHostPort && SCHEME_PATTERN.matches(before)) {
                        val lowered = before.lowercase(Locale.US)
                        if (lowered != "http" && lowered != "https") {
                            return invalid(
                                "Skema \"$before\" tidak didukung. Gunakan alamat http:// atau https://."
                            )
                        }
                        scheme = lowered
                        input = after.trimStart('/')
                    }
                }
            }
        }
        if (input.isEmpty()) return invalid("URL belum lengkap. Contoh: https://contoh.com")

        // ---- Authority vs path/query/fragment ----
        val authorityEnd = input.indexOfFirst { it == '/' || it == '?' || it == '#' }
            .let { if (it < 0) input.length else it }
        val authority = input.substring(0, authorityEnd)
        val suffix = input.substring(authorityEnd)
        if (authority.isEmpty()) {
            return invalid("URL belum lengkap. Contoh: https://contoh.com")
        }
        if ('@' in authority) {
            return invalid(
                "URL tidak boleh berisi username/password. Tulis alamat situsnya saja, " +
                    "login dilakukan di halaman webnya."
            )
        }

        // ---- Host + port ----
        val hostPart: String
        val portPart: String?
        val isIpv6 = authority.startsWith("[")
        if (isIpv6) {
            val close = authority.indexOf(']')
            if (close < 0) return invalid("Alamat IPv6 di URL tidak lengkap (kurung siku penutup hilang).")
            hostPart = authority.substring(1, close)
            val rest = authority.substring(close + 1)
            portPart = when {
                rest.isEmpty() -> null
                rest.startsWith(":") -> rest.substring(1)
                else -> return invalid("URL tidak valid di sekitar alamat host.")
            }
        } else {
            val colon = authority.lastIndexOf(':')
            if (colon >= 0) {
                hostPart = authority.substring(0, colon)
                portPart = authority.substring(colon + 1)
                if (':' in hostPart) {
                    return invalid("URL tidak valid. Alamat IPv6 harus ditulis dalam kurung siku, mis. [::1].")
                }
            } else {
                hostPart = authority
                portPart = null
            }
        }

        var port: Int? = null
        if (portPart != null) {
            if (portPart.isEmpty() || !portPart.all { it.isDigit() }) {
                return invalid("Port di URL harus berupa angka, mis. contoh.com:8080.")
            }
            port = portPart.toIntOrNull()
            if (port == null || port !in 1..65535) {
                return invalid("Port di URL harus antara 1 dan 65535.")
            }
        }

        val host = normalizeHost(hostPart, isIpv6)
            ?: return invalid(
                "Host URL tidak valid. Gunakan domain lengkap, mis. contoh.com atau app.contoh.co.id."
            )

        // hostOf() (java.net.URI) mengembalikan IPv6 dengan kurung siku,
        // jadi Valid.host memakai bentuk yang sama agar allowlist konsisten.
        val hostOut = if (isIpv6) "[$host]" else host
        val authorityOut = buildString {
            append(hostOut)
            if (port != null) append(':').append(port)
        }
        return Result.Valid(
            name = name,
            url = "$scheme://$authorityOut$suffix",
            host = hostOut,
            usesHttp = scheme == "http"
        )
    }

    /**
     * Host ternormalisasi atau null bila tidak valid. Menerima domain
     * (termasuk IDN → punycode), localhost, IPv4, dan IPv6 (tanpa kurung).
     */
    private fun normalizeHost(rawHost: String, isIpv6: Boolean): String? {
        if (rawHost.isEmpty()) return null
        if (isIpv6) {
            // Cukup bentuk dasar: hex, titik dua, dan titik (IPv4-mapped).
            val h = rawHost.lowercase(Locale.US)
            return if (':' in h && h.all { it.isDigit() || it in 'a'..'f' || it == ':' || it == '.' }) h else null
        }

        var host = rawHost.lowercase(Locale.US).removeSuffix(".")
        if (host.isEmpty() || host.startsWith(".") || host.startsWith("-")) return null
        if ('_' in host) return null

        if (host == "localhost") return host

        // IPv4: empat oktet angka.
        if (host.all { it.isDigit() || it == '.' }) {
            val octets = host.split('.')
            val valid = octets.size == 4 && octets.all {
                it.isNotEmpty() && it.length <= 3 && (it.toIntOrNull() ?: -1) in 0..255
            }
            return if (valid) host else null
        }

        // Domain: minimal dua label (nama + TLD), tiap label sah.
        if (host.any { it.code > 127 }) {
            host = runCatching {
                host.split('.').joinToString(".") { IDN.toASCII(it) }
            }.getOrNull() ?: return null
            host = host.lowercase(Locale.US)
        }
        val labels = host.split('.')
        if (labels.size < 2) return null
        if (host.length > 253) return null
        for (label in labels) {
            if (label.isEmpty() || label.length > 63) return null
            if (label.startsWith("-") || label.endsWith("-")) return null
            if (!label.all { (it.isLetterOrDigit() && it.code < 128) || it == '-' }) return null
        }
        // TLD tidak boleh murni angka (itu alamat IP yang rusak).
        if (labels.last().all { it.isDigit() }) return null
        return host
    }

    private val WHITESPACE_RUN = Regex("\\s+")
    private val SCHEME_PATTERN = Regex("[a-zA-Z][a-zA-Z0-9+.-]*")
}
