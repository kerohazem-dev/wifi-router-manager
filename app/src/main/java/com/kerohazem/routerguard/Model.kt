package com.kerohazem.routerguard

data class Client(
    val mac: String,        // normalized AA:BB:CC:DD:EE:FF
    val ip: String = "",
    val name: String = "",
    val online: Boolean = true,
)

class RouterException(message: String) : Exception(message)

object Mac {
    private val re = Regex("([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}")
    fun normalize(s: String): String = s.trim().uppercase().replace('-', ':')
    fun find(text: String): List<MatchResult> = re.findAll(text).toList()
}

/**
 * One implementation per router family. Everything that depends on a router's firmware lives here,
 * so adding a model means adding one class and registering it in [Adapters].
 */
data class InfoSection(val title: String, val lines: List<String>)

interface RouterAdapter {
    val id: String
    val displayName: String
    /** Honest label shown in the UI about how far this adapter was verified. */
    val maturity: String
    val canBlock: Boolean
    /** True when the first page looks like this router family. */
    fun detect(http: Http): Boolean
    fun login(http: Http, user: String, pass: String)
    fun clients(http: Http): List<Client>
    fun block(http: Http, mac: String)
    fun unblock(http: Http, mac: String)
    fun reboot(http: Http) { throw RouterException("إعادة التشغيل مش مدعومة لهذا الموديل لسه") }
    /** Raw admin pages for the diagnostics export (helps tuning an unknown model). */
    fun diagnosticPaths(): List<String> = emptyList()
    /** Read-only router facts for the info screen (empty when the model doesn't expose them). */
    fun info(http: Http): List<InfoSection> = emptyList()
}

object Parse {
    private val ipRe = Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b")
    fun ipv4(s: String): String? = ipRe.findAll(s).map { it.value }.firstOrNull { !it.startsWith("0.") && !it.endsWith(".0") }

    /** Fallback: every MAC on the page, with the nearest IPv4 and a host-name guess from the surrounding text. */
    fun macsWithContext(text: String): List<Client> {
        val clean = unescapeHex(text)
        val seen = LinkedHashMap<String, Client>()
        for (m in Mac.find(clean)) {
            val mac = Mac.normalize(m.value)
            if (mac == "00:00:00:00:00:00" || mac == "FF:FF:FF:FF:FF:FF") continue
            val from = maxOf(0, m.range.first - 160)
            val to = minOf(clean.length, m.range.last + 160)
            val ip = ipv4(clean.substring(from, to)) ?: ""
            seen.putIfAbsent(mac, Client(mac, ip, ""))
        }
        return seen.values.toList()
    }

    /** Huawei pages escape punctuation as \x2e etc. */
    fun unescapeHex(s: String): String =
        Regex("\\\\x([0-9a-fA-F]{2})").replace(s) { it.groupValues[1].toInt(16).toChar().toString() }
}
