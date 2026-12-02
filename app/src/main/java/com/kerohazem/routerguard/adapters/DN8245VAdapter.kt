package com.kerohazem.routerguard.adapters

import com.kerohazem.routerguard.*

/**
 * Huawei DN8245V / DN8245V-56 (WE Egypt VDSL home gateway).
 *
 * This model's real login and admin page paths are not published. Public guides show a Huawei
 * EchoLife-family web UI at 192.168.1.1 with a per-device MAC filter, so this adapter reuses the
 * HG8245-family flow and falls back to a generic page scan for the device list.
 *
 * Honest status: best effort, never run against a real DN8245V. Shown as تجريبي in the app.
 */
class DN8245VAdapter : RouterAdapter {
    override val id = "huawei_dn8245v"
    override val displayName = "Huawei DN8245V (WE VDSL)"
    override val maturity = "تجريبي: لم يُجرَّب على جهاز حقيقي بعد"
    override val canBlock = true

    private val ont = HuaweiOntAdapter()

    /** Extra pages scanned for the device list when the Huawei family page answers nothing. */
    private val fallbackPages = listOf(
        "/html/bbsp/userdevinfo/getuserdevinfo.asp",
        "/html/ssmp/deviceinfo/deviceinfo.asp",
        "/html/status/overview.asp",
        "/", "/dhcp.asp", "/lan_dhcp_clients.asp", "/device_list.html",
    )

    override fun detect(http: Http): Boolean {
        val b = http.get("/").body
        return b.contains("DN8245", true)
    }

    override fun login(http: Http, user: String, pass: String) {
        // DN8245V firmware is a Huawei EchoLife derivative: same rand-token + base64 login.cgi flow.
        ont.login(http, user, pass)
    }

    override fun clients(http: Http): List<Client> {
        val fromOnt = try { ont.clients(http) } catch (_: Exception) { emptyList() }
        if (fromOnt.isNotEmpty()) return fromOnt
        // Generic MAC-scan fallback across the pages this family is known to expose.
        val all = LinkedHashMap<String, Client>()
        for (p in fallbackPages) {
            val r = try { http.get(p) } catch (_: Exception) { continue }
            if (r.code != 200) continue
            Parse.macsWithContext(r.body).forEach { all.putIfAbsent(it.mac, it) }
        }
        return all.values.toList()
    }

    override fun block(http: Http, mac: String) {
        try {
            ont.block(http, mac)
        } catch (e: RouterException) {
            throw RouterException("الحظر في DN8245V تجريبي ولم يعمل هذه المرة. لو تقدر، صدّر صفحة فلتر MAC من التشخيص وابعتها. (${e.message})")
        }
    }

    override fun unblock(http: Http, mac: String) {
        try {
            ont.unblock(http, mac)
        } catch (e: RouterException) {
            throw RouterException("فك الحظر في DN8245V تجريبي ولم يعمل هذه المرة. (${e.message})")
        }
    }

    override fun diagnosticPaths() = listOf(
        "/", "/html/bbsp/userdevinfo/getuserdevinfo.asp", "/html/bbsp/macfilter/macfilter.asp",
        "/html/ssmp/deviceinfo/deviceinfo.asp", "/html/status/overview.asp",
    )
}
