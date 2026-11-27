package com.kerohazem.routerguard.adapters

import com.kerohazem.routerguard.*
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * ZTE ZXHN H188A (V2 and V6) / H168N / H108N / H298A / F6xx.
 *
 * Two web generations exist:
 *  - "new" (H188A V6, H298A, H288A, F66xx): JSON/XML routes like /?_type=loginData&_tag=login_entry, session token,
 *    password = SHA-256(password + loginToken). Device pages: accessdev_landevs_lua.lua and accessdev_ssiddev_lua.lua.
 *    Login and device-list flow follow the public Home Assistant "zte_tracker" client.
 *  - "legacy" (H168N, older H188A V2): Frm_Username / Frm_Logintoken form and getpage.lua pages.
 *
 * Blocking is NOT implemented: the MAC-filter form is not documented publicly for these builds and a wrong
 * request could change router settings. The diagnostics export gathers the pages needed to finish it.
 */
class ZteAdapter : RouterAdapter {
    override val id = "zte"
    override val displayName = "ZTE ZXHN H188A / H168N / H108N / F670"
    override val maturity = "عرض الأجهزة: مبني على توثيق عام. الحظر: لسه مش مفعّل لحد ما نشوف تشخيص راوترك"
    override val canBlock = false

    private var modern = false
    private var guid = System.currentTimeMillis()
    private fun g(): Long = guid++

    override fun detect(http: Http): Boolean {
        val b = http.get("/").body
        if (b.contains("ZXHN", true) || b.contains("Frm_Logintoken") || b.contains("Frm_Username") || b.contains("_sessionTOKEN")) return true
        val j = try { http.get("/?_type=loginData&_tag=login_entry").body } catch (_: Exception) { "" }
        return j.contains("sess_token")
    }

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    override fun login(http: Http, user: String, pass: String) {
        val probe = try { http.get("/?_type=loginData&_tag=login_entry").body } catch (_: Exception) { "" }
        val sess = Regex("\"sess_token\"\\s*:\\s*\"([^\"]*)\"").find(probe)?.groupValues?.get(1)
        if (sess != null) { modern = true; loginModern(http, user, pass, sess, probe) } else { modern = false; loginLegacy(http, user, pass) }
    }

    private fun loginModern(http: Http, user: String, pass: String, sess: String, probe: String) {
        val locked = Regex("\"lockingTime\"\\s*:\\s*(-?\\d+)").find(probe)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        if (locked != 0) throw RouterException("الراوتر قافل الدخول مؤقتا بسبب محاولات كتير غلط. استنى كام دقيقة وجرب.")
        val tokXml = http.get("/?_type=loginData&_tag=login_token&_=${g()}").body
        val loginToken = Regex("<ajax_response_xml_root>([^<]+)<").find(tokXml)?.groupValues?.get(1)?.trim()
            ?: throw RouterException("الراوتر مردّش بتوكن الدخول المتوقع")
        val r = http.postForm(
            "/?_type=loginData&_tag=login_entry",
            mapOf("action" to "login", "Password" to sha256(pass + loginToken), "Username" to user, "_sessionTOKEN" to sess),
        )
        val err = Regex("\"loginErrMsg\"\\s*:\\s*\"([^\"]*)\"").find(r.body)?.groupValues?.get(1) ?: ""
        val lock2 = Regex("\"lockingTime\"\\s*:\\s*(-?\\d+)").find(r.body)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        if (r.code >= 400 || err.isNotEmpty() || lock2 != 0) {
            throw RouterException("فشل تسجيل الدخول: اتأكد من اسم المستخدم وكلمة المرور" + if (err.isNotEmpty()) " ($err)" else "")
        }
    }

    private fun loginLegacy(http: Http, user: String, pass: String) {
        val first = http.get("/")
        var token = Regex("Frm_Logintoken\"\\s*\\)?\\.?value\\s*=\\s*\"(\\d+)\"").find(first.body)?.groupValues?.get(1)
            ?: Regex("Frm_Logintoken[^0-9]{1,40}(\\d{4,})").find(first.body)?.groupValues?.get(1)
        if (token == null) {
            val t = try { http.get("/function_module/login_module/login_page/logintoken_lua.lua").body } catch (_: Exception) { "" }
            token = Regex("(\\d{4,})").find(t)?.value
        }
        val form = LinkedHashMap<String, String>()
        form["action"] = "login"
        form["Username"] = user
        form["Password"] = if (token != null) sha256(pass + token) else pass
        form["Frm_Logintoken"] = token ?: ""
        form["Frm_Username"] = user
        form["Frm_Password"] = pass
        val r = http.postForm("/", form)
        val failed = r.body.contains("Frm_Password") && r.body.contains("Frm_Logintoken") ||
            r.body.contains("loginfail", true) || r.body.contains("incorrect", true)
        if (r.code >= 400 || failed) throw RouterException("فشل تسجيل الدخول: اتأكد من اسم المستخدم وكلمة المرور")
    }

    override fun clients(http: Http): List<Client> {
        val all = LinkedHashMap<String, Client>()
        if (modern) {
            try { http.get("/?_type=menuView&_tag=localNetStatus&_=${g()}") } catch (_: Exception) { }
            val feeds = listOf("accessdev_landevs_lua.lua" to "OBJ_ACCESSDEV_ID", "accessdev_ssiddev_lua.lua" to "OBJ_WLANAD_ID", "wlan_client_stat_lua.lua" to "OBJ_WLAN_AD_ID")
            for ((tag, node) in feeds) {
                val r = try { http.get("/?_type=menuData&_tag=$tag&_=${g()}") } catch (_: Exception) { continue }
                if (r.code != 200) continue
                try { parseDevices(r.body, node).forEach { all.putIfAbsent(it.mac, it) } } catch (_: Exception) { }
            }
            if (all.isEmpty()) throw RouterException("الدخول نجح بس مقدرتش أقرأ قائمة الأجهزة من الراوتر. اعمل تصدير تشخيص وابعته.")
            return all.values.toList()
        }
        for (p in legacyPages) {
            val r = try { http.get(p) } catch (_: Exception) { continue }
            if (r.code != 200) continue
            Parse.macsWithContext(r.body).forEach { all.putIfAbsent(it.mac, it) }
        }
        return all.values.toList()
    }

    private val legacyPages = listOf(
        "/getpage.lua?pid=1002&nextpage=net_dhcp_dynamic_t.lua",
        "/getpage.gch?pid=1002&nextpage=net_dhcp_dynamic_t.gch",
        "/getpage.lua?pid=1002&nextpage=net_wlan_assoc_t.lua",
        "/getpage.gch?pid=1002&nextpage=net_wlan_assoc_t.gch",
    )

    override fun block(http: Http, mac: String) = throw RouterException("حظر أجهزة ZTE لسه مش مفعّل: صدّر التشخيص وابعته عشان نضبطه على نسختك")
    override fun unblock(http: Http, mac: String) = block(http, mac)

    /** Read-only pages. The first one is the logged-in home page, whose menu lists the route tags (needed to finish blocking). */
    override fun diagnosticPaths(): List<String> {
        val t = System.currentTimeMillis()
        val base = listOf("/", "/?_type=menuView&_tag=localNetStatus&_=$t",
            "/?_type=menuData&_tag=accessdev_landevs_lua.lua&_=${t + 1}",
            "/?_type=menuData&_tag=accessdev_ssiddev_lua.lua&_=${t + 2}")
        val tags = listOf("wlanBasic", "firewall", "wlanMacFilter", "macFilter", "securityMacFilter", "ipFilter", "ipv4Filter", "urlFilter", "accessControl", "wlanAccessControl", "wlanAdvanced", "wlanMultiSsid", "wlanSsid", "wlanGuest", "wlanWps", "lanMgr", "lanAdmin", "dhcpServer", "lanDhcp", "deviceMgr", "sysManage", "reboot", "restart", "parentControl", "securityFilter", "macFilterSet", "wlanFilter", "wifiMacFilter")
        return base + tags.map { "/?_type=menuView&_tag=$it&Menu3Location=0&_=${t + 3}" } + legacyPages
    }

    companion object {
        /** Parses ZTE's <ajax_response_xml_root> with <Instance><ParaName/><ParaValue/>... rows. */
        fun parseDevices(xml: String, node: String): List<Client> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(xml.trim().toByteArray()))
            val out = ArrayList<Client>()
            val nodes = doc.getElementsByTagName(node)
            if (nodes.length == 0) return emptyList()
            for (n in 0 until nodes.length) {
                val inst = (nodes.item(n) as Element).getElementsByTagName("Instance")
                for (i in 0 until inst.length) {
                    val kids = (0 until inst.item(i).childNodes.length).map { inst.item(i).childNodes.item(it) }.filterIsInstance<Element>()
                    val props = HashMap<String, String>()
                    var k = 0
                    while (k + 1 < kids.size) { props[kids[k].textContent.trim()] = kids[k + 1].textContent.trim(); k += 2 }
                    val mac = props["MACAddress"] ?: props["ADMACAddress"] ?: continue
                    if (mac.isEmpty()) continue
                    val active = props["Active"]?.lowercase()?.let { it == "1" || it == "true" || it == "yes" } ?: true
                    out.add(Client(Mac.normalize(mac), props["IPAddress"] ?: props["ADIPAddress"] ?: "", props["HostName"] ?: props["DeviceName"] ?: "", active))
                }
            }
            return out
        }
    }
}
