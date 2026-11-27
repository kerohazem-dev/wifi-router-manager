package com.kerohazem.routerguard

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.kerohazem.routerguard.adapters.Adapters

/** Holds the logged-in router connection shared by the UI and the background service. */
object DebugLog {
    private val lines = ArrayList<String>()
    @Synchronized fun add(t: String, body: String) { lines.add("## " + t + "\n" + Session.clean(body).take(2500)); if (lines.size > 800) lines.removeAt(0) }
    @Synchronized fun dump() = lines.joinToString("\n")
}

object Session {
    private var http: Http? = null
    var adapter: RouterAdapter? = null
        private set
    var lastError: String = ""
    /** True while the Wi-Fi editor drives the router's own web page (the router allows one admin session at a time). */
    @Volatile var busy = false

    fun prefs(c: Context) = c.getSharedPreferences("routerguard", Context.MODE_PRIVATE)
    fun store(c: Context) = PolicyStore(prefs(c))

    /** Default gateway of the current Wi-Fi, which is the router's admin address. */
    fun gateway(c: Context): String {
        val wm = c.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val g = wm.dhcpInfo?.gateway ?: 0
        if (g == 0) return "192.168.1.1"
        return "${g and 0xff}.${g shr 8 and 0xff}.${g shr 16 and 0xff}.${g shr 24 and 0xff}"
    }

    /** Make sure traffic to the router goes over Wi-Fi even if mobile data is on. */
    fun bindWifi(c: Context) {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION")
        cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
            ?.let { cm.bindProcessToNetwork(it) }
    }

    @Synchronized
    fun connect(c: Context, host: String, user: String, pass: String, adapterId: String) {
        bindWifi(c)
        val h = Http("http://$host")
        val a = if (adapterId == "auto") Adapters.detect(h) else Adapters.byId(adapterId)
        val fresh = Http("http://$host")
        a.login(fresh, user, pass)
        http = fresh
        adapter = a
        prefs(c).edit().putString("host", host).putString("user", user).putString("pass", pass)
            .putString("adapter", a.id).apply()
    }

    fun logout() { http = null; adapter = null }

    fun baseUrl(c: Context): String = ensure(c).first.base

    /** Re-login with saved credentials (used by the service after the router session expires). */
    @Synchronized
    fun ensure(c: Context): Pair<Http, RouterAdapter> {
        val p = prefs(c)
        if (http == null || adapter == null) reconnect(c)
        return Pair(http!!, adapter!!)
    }

    @Synchronized
    fun reconnect(c: Context) {
        val p = prefs(c)
        val host = p.getString("host", null) ?: throw RouterException("سجّل دخول الأول")
        connect(c, host, p.getString("user", "") ?: "", p.getString("pass", "") ?: "", p.getString("adapter", "auto") ?: "auto")
    }

    fun <T> withRouter(c: Context, f: (Http, RouterAdapter) -> T): T {
        if (busy) throw RouterException("الراوتر مشغول بتعديل الواي فاي، استنى ثواني")
        try {
            val (h, a) = ensure(c)
            return f(h, a)
        } catch (e: Exception) {
            // Session may have expired: log in again once and retry.
            reconnect(c)
            val (h, a) = ensure(c)
            return f(h, a)
        }
    }

    /** Strips styles/whitespace and hides Wi-Fi passwords before the export leaves the phone. */
    fun clean(body: String): String {
        var t = Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE).replace(body, "")
        t = Regex("(<ParaName>(?:KeyPassphrase|WPAKey|PreSharedKey|WEPKey|Password|UserPassword|X_[A-Za-z]*Pass[A-Za-z]*)</ParaName>\\s*<ParaValue>)[^<]*", RegexOption.IGNORE_CASE).replace(t, "$1***")
        t = Regex("(\"(?:KeyPassphrase|WPAKey|PreSharedKey|Password|passphrase|sess_token|_sessionTOKEN)\"\\s*:\\s*\")[^\"]*", RegexOption.IGNORE_CASE).replace(t, "$1***")
        t = Regex("(_sessionTmpToken\\s*=\\s*\")[^\"]*", RegexOption.IGNORE_CASE).replace(t, "$1***")
        return t.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n\\s*\\n+"), "\n")
    }

    /** Keeps the useful part: the logged-in home page keeps long JSON/menu lines + tail, view pages skip the shared jQuery boilerplate. */
    fun shrink(path: String, body: String): String {
        if (body.contains("404 Not Found")) return "404"
        if (path == "/") {
            val keep = body.lines().filter { it.length > 1500 || Regex("menu|Menu3|_tag|MenuTree|\"id\"").containsMatchIn(it) && it.length > 60 }
            return (keep.joinToString("\n") { it.take(20000) } + "\n--- tail ---\n" + body.takeLast(12000)).take(60000)
        }
        if (path.contains("_type=menuView")) {
            val i = body.indexOf("</script>")
            val rest = if (i in 0..9000) body.substring(i + 9) else body
            return rest.take(30000)
        }
        return body.take(if (path.endsWith(".js")) 200000 else 10000)
    }

    fun diagnostics(c: Context): String {
        val (h, a) = ensure(c)
        val sb = StringBuilder("Kero Router diagnostics\nadapter=${a.id}\n")
        for (p in a.diagnosticPaths()) {
            sb.append("\n===== ").append(p.replace(Regex("&_=\\d+"), "")).append(" =====\n")
            try {
                val r = h.get(p)
                sb.append("HTTP ").append(r.code).append('\n').append(shrink(p, clean(r.body))).append('\n')
            } catch (e: Exception) { sb.append("error: ").append(e.message).append('\n') }
        }
        sb.append("\n===== block/unblock log =====\n").append(DebugLog.dump()).append('\n')
        return sb.toString()
    }
}
