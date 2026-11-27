package com.kerohazem.routerguard.adapters

import android.util.Base64
import com.kerohazem.routerguard.*

/**
 * TP-Link classic web UI (TL-WR / TD-W / Archer-C older firmware): Basic auth cookie,
 * /userRpm/AssignedIpAddrListRpm.htm for clients, /userRpm/WlanMacFilterRpm.htm for the wireless MAC filter.
 * Blocking needs the wireless MAC filter set once to "deny listed stations". Best effort, untested on real hardware.
 */
class TpLinkAdapter : RouterAdapter {
    override val id = "tplink"
    override val displayName = "TP-Link (واجهة كلاسيك)"
    override val maturity = "عرض الأجهزة: مبني على توثيق عام. الحظر: تجريبي"
    override val canBlock = true

    override fun detect(http: Http): Boolean {
        val r = http.get("/")
        val server = r.body
        return r.code == 401 && server.contains("TP-LINK", true) || server.contains("TP-LINK", true) || server.contains("userRpm")
    }

    override fun login(http: Http, user: String, pass: String) {
        val b64 = Base64.encodeToString("$user:$pass".toByteArray(), Base64.NO_WRAP)
        http.basicAuth = b64
        http.cookies["Authorization"] = "Basic%20$b64"
        val r = http.get("/userRpm/StatusRpm.htm")
        if (r.code == 401 || r.code == 403) throw RouterException("اسم المستخدم أو كلمة المرور غير صحيحة")
    }

    override fun clients(http: Http): List<Client> {
        val r = http.get("/userRpm/AssignedIpAddrListRpm.htm")
        return parseDhcp(r.body).ifEmpty { Parse.macsWithContext(r.body) }
    }

    override fun block(http: Http, mac: String) {
        val m = mac.replace(':', '-')
        val r = http.get("/userRpm/WlanMacFilterRpm.htm?Mac=$m&Desc=RouterGuard&Type=1&entryEnabled=1&Changed=1&SelIndex=0&Page=1&vapIdx=1&Save=Save")
        if (r.code >= 400) throw RouterException("الراوتر رفض أمر الحظر (${r.code})")
    }

    override fun unblock(http: Http, mac: String) {
        val m = mac.replace(':', '-')
        val page = http.get("/userRpm/WlanMacFilterRpm.htm").body
        val macs = Regex("([0-9A-Fa-f]{2}-){5}[0-9A-Fa-f]{2}").findAll(page).map { it.value.uppercase() }.toList()
        val i = macs.indexOf(m.uppercase())
        if (i >= 0) http.get("/userRpm/WlanMacFilterRpm.htm?Del=$i&Page=1&vapIdx=1")
    }

    override fun diagnosticPaths() = listOf(
        "/userRpm/AssignedIpAddrListRpm.htm", "/userRpm/WlanMacFilterRpm.htm",
        "/userRpm/StatusRpm.htm", "/userRpm/WlanStationRpm.htm",
    )

    companion object {
        /** TP-Link pages embed rows as: "name", "AA-BB-CC-DD-EE-FF", "192.168.0.10", "lease". */
        fun parseDhcp(html: String): List<Client> {
            val re = Regex("\"([^\"]*)\"\\s*,\\s*\"((?:[0-9A-Fa-f]{2}-){5}[0-9A-Fa-f]{2})\"\\s*,\\s*\"((?:\\d{1,3}\\.){3}\\d{1,3})\"")
            return re.findAll(html).map { Client(Mac.normalize(it.groupValues[2]), it.groupValues[3], it.groupValues[1]) }.toList()
        }
    }
}
