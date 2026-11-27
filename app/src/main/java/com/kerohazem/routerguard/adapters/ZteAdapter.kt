package com.kerohazem.routerguard.adapters

import com.kerohazem.routerguard.*
import java.security.MessageDigest

/**
 * ZTE ZXHN H168N / H108N / H188A / F6xx style UI (token + SHA-256 login, getpage.lua / getpage.gch pages).
 * Device listing tries the known page names for this family and parses MAC/IP pairs.
 * Blocking is NOT implemented: the MAC-filter form differs between firmware builds and a wrong
 * guess could change router settings. Use the diagnostics export to add it for your exact build.
 */
class ZteAdapter : RouterAdapter {
    override val id = "zte"
    override val displayName = "ZTE ZXHN H168N / H108N / H188A / F670"
    override val maturity = "عرض الأجهزة: تجريبي. الحظر: غير مفعّل لحد ما نعرف نسخة الراوتر"
    override val canBlock = false

    override fun detect(http: Http): Boolean {
        val b = http.get("/").body
        return b.contains("ZXHN", true) || b.contains("Frm_Logintoken") || b.contains("Frm_Username") ||
            b.contains("ZTE", true) && b.contains("login", true)
    }

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    override fun login(http: Http, user: String, pass: String) {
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
        if (r.code >= 400 || failed) {
            throw RouterException("فشل تسجيل الدخول: تأكد من اسم المستخدم وكلمة المرور (راوتر WE غالبا admin وكلمة السر مكتوبة تحت الراوتر)")
        }
    }

    private val listPages = listOf(
        "/getpage.lua?pid=1002&nextpage=net_dhcp_dynamic_t.lua",
        "/getpage.gch?pid=1002&nextpage=net_dhcp_dynamic_t.gch",
        "/getpage.lua?pid=1002&nextpage=net_wlan_assoc_t.lua",
        "/getpage.gch?pid=1002&nextpage=net_wlan_assoc_t.gch",
        "/getpage.lua?pid=1002&nextpage=app_ssid_t.lua",
    )

    override fun clients(http: Http): List<Client> {
        val all = LinkedHashMap<String, Client>()
        for (p in listPages) {
            val r = try { http.get(p) } catch (_: Exception) { continue }
            if (r.code != 200) continue
            Parse.macsWithContext(r.body).forEach { all.putIfAbsent(it.mac, it) }
        }
        return all.values.toList()
    }

    override fun block(http: Http, mac: String) = throw RouterException("حظر أجهزة ZTE لسه مش مفعّل: صدّر التشخيص وابعته عشان نضبطه على نسختك")
    override fun unblock(http: Http, mac: String) = block(http, mac)
    override fun diagnosticPaths() = listPages + listOf(
        "/getpage.lua?pid=1002&nextpage=net_wlanm_secrity1_t.lua",
        "/getpage.lua?pid=1002&nextpage=sec_mac_filter_t.lua",
        "/getpage.lua?pid=1002&nextpage=net_wlanm_mac_filter_t.lua",
    )
}
