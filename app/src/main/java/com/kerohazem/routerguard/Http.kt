package com.kerohazem.routerguard

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/** Tiny HTTP client with a cookie jar, Basic auth and redirect handling. No external deps. */
class Http(val base: String) {
    val cookies = LinkedHashMap<String, String>()
    var basicAuth: String? = null

    data class Resp(val code: Int, val body: String, val url: String)

    fun get(path: String, headers: Map<String, String> = emptyMap()): Resp =
        request("GET", path, null, headers)

    fun postForm(path: String, form: Map<String, String>, headers: Map<String, String> = emptyMap()): Resp =
        request("POST", path, encode(form), headers + ("Content-Type" to "application/x-www-form-urlencoded"))

    fun postRaw(path: String, body: String, headers: Map<String, String> = emptyMap()): Resp =
        request("POST", path, body, headers)

    fun request(method: String, path: String, body: String?, extra: Map<String, String>): Resp {
        var url = if (path.startsWith("http")) path else base + path
        var m = method
        var b = body
        for (i in 0 until 6) {
            val c = URL(url).openConnection() as HttpURLConnection
            if (c is HttpsURLConnection && isPrivateHost(c.url.host)) {
                // Home routers use self-signed certificates; only trusted for private LAN addresses.
                val tm = object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<java.security.cert.X509Certificate>?, authType: String?) {}
                    override fun checkServerTrusted(chain: Array<java.security.cert.X509Certificate>?, authType: String?) {}
                    override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = emptyArray()
                }
                val ctx = SSLContext.getInstance("TLS"); ctx.init(null, arrayOf<TrustManager>(tm), null)
                c.sslSocketFactory = ctx.socketFactory
                c.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
            }
            c.requestMethod = m
            c.connectTimeout = 6000
            c.readTimeout = 10000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) RouterGuard/1.0")
            c.setRequestProperty("Accept", "*/*")
            if (cookies.isNotEmpty()) {
                c.setRequestProperty("Cookie", cookies.entries.joinToString("; ") { it.key + "=" + it.value })
            }
            basicAuth?.let { c.setRequestProperty("Authorization", "Basic $it") }
            c.setRequestProperty("Referer", base + "/")
            for ((k, v) in extra) c.setRequestProperty(k, v)
            if (b != null) {
                c.doOutput = true
                if (extra["Content-Type"] == null) c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.outputStream.use { it.write(b!!.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            c.headerFields["Set-Cookie"]?.forEach { sc ->
                val first = sc.substringBefore(';')
                val idx = first.indexOf('=')
                if (idx > 0) cookies[first.substring(0, idx).trim()] = first.substring(idx + 1).trim()
            }
            val stream = if (code >= 400) c.errorStream else c.inputStream
            val text = stream?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            val loc = c.getHeaderField("Location")
            if (code in intArrayOf(301, 302, 303, 307, 308) && loc != null) {
                url = URL(URL(url), loc).toString()
                m = "GET"; b = null
                continue
            }
            return Resp(code, text, url)
        }
        throw java.io.IOException("too many redirects")
    }

    companion object {
        fun isPrivateHost(h: String): Boolean {
            val p = h.split('.').mapNotNull { it.toIntOrNull() }
            if (p.size != 4) return false
            return p[0] == 10 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31)
        }
        fun encode(form: Map<String, String>): String =
            form.entries.joinToString("&") { URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8") }
    }
}
