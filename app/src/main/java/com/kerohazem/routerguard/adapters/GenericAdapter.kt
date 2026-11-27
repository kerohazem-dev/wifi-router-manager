package com.kerohazem.routerguard.adapters

import android.util.Base64
import com.kerohazem.routerguard.*

/** Unknown router: HTTP Basic login + scan of common DHCP / client pages. Lists devices, cannot block. */
class GenericAdapter : RouterAdapter {
    override val id = "generic"
    override val displayName = "راوتر عام (عرض الأجهزة فقط)"
    override val maturity = "عرض فقط"
    override val canBlock = false

    private val pages = listOf(
        "/", "/dhcp.asp", "/DHCPTable.asp", "/lan_dhcp_clients.asp", "/status_dhcp.html",
        "/html/status/overview.asp", "/userRpm/AssignedIpAddrListRpm.htm", "/cgi-bin/dhcp_clients.asp",
        "/dhcp_clients.html", "/ARP.asp", "/lan_status.html", "/device_list.html",
    )

    override fun detect(http: Http) = false

    override fun login(http: Http, user: String, pass: String) {
        http.basicAuth = Base64.encodeToString("$user:$pass".toByteArray(), Base64.NO_WRAP)
        val r = http.get("/")
        if (r.code == 401 || r.code == 403) throw RouterException("اسم المستخدم أو كلمة المرور غير صحيحة")
    }

    override fun clients(http: Http): List<Client> {
        val all = LinkedHashMap<String, Client>()
        for (p in pages) {
            val r = try { http.get(p) } catch (_: Exception) { continue }
            if (r.code != 200) continue
            Parse.macsWithContext(r.body).forEach { all.putIfAbsent(it.mac, it) }
        }
        return all.values.toList()
    }

    override fun block(http: Http, mac: String) = throw RouterException("هذا الموديل لا يدعم الحظر بعد")
    override fun unblock(http: Http, mac: String) = throw RouterException("هذا الموديل لا يدعم الحظر بعد")
    override fun diagnosticPaths() = pages
}
