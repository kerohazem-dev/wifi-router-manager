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
    override val maturity = ""
    override val canBlock = true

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

    // ---- Wi-Fi MAC black-list (H188A new-gen UI). Request shape from the router's own page: IF_ACTION=Apply + OBJ_ACLCFG_ID.* fields.
    // Every write is verified by reading the rule list back. Attempts are logged into the diagnostics export.
    private fun hexToken(body: String): String? {
        val m = Regex("_sessionTmpToken\\s*=\\s*\"((?:\\\\x[0-9a-fA-F]{2})+)\"").findAll(body).lastOrNull() ?: return null
        return Regex("\\\\x([0-9a-fA-F]{2})").findAll(m.groupValues[1]).map { it.groupValues[1].toInt(16).toChar() }.joinToString("")
    }

    private fun props(body: String): List<Map<String, String>> {
        val out = ArrayList<Map<String, String>>()
        try {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(body.trim().toByteArray()))
            val inst = doc.getElementsByTagName("Instance")
            for (i in 0 until inst.length) {
                val kids = (0 until inst.item(i).childNodes.length).map { inst.item(i).childNodes.item(it) }.filterIsInstance<Element>()
                val m = HashMap<String, String>(); var k = 0
                while (k + 1 < kids.size) { m[kids[k].textContent.trim()] = kids[k + 1].textContent.trim(); k += 2 }
                out.add(m)
            }
        } catch (_: Exception) { }
        return out
    }

    private class Ctx(val token: String, val policyInst: String, val rules: List<Map<String, String>>)

    private fun loadCtx(http: Http): Ctx {
        val view = http.get("/?_type=menuView&_tag=wlanAdvanced&Menu3Location=0&_=${g()}")
        val tok = hexToken(view.body) ?: throw RouterException("مقدرتش أجيب توكن الجلسة من الراوتر (صفحة التحكم في الوصول)")
        val pol = http.get("/?_type=menuData&_tag=wlan_macfilteraclpolicy_lua.lua&_=${g()}")
        val rules = http.get("/?_type=menuData&_tag=wlan_macfilterrule_m.lua&_=${g()}")
        DebugLog.add("policy feed", pol.body); DebugLog.add("rules feed", rules.body)
        val pInst = props(pol.body).firstOrNull()?.get("_InstID") ?: ""
        return Ctx(tok, pInst, props(rules.body))
    }

    private fun rv(m: Map<String, String>, k: String) = m["OBJ_ACLCFG_ID.$k"] ?: m[k] ?: ""
    private fun ruleMac(m: Map<String, String>) = Mac.normalize(rv(m, "MACAddress"))
    private fun ruleInst(m: Map<String, String>) = m["OBJ_ACLCFG_ID._OBJ_InstID"] ?: m["_InstID"] ?: ""

    // Writes on this firmware family are signed: header "Check" = base64(RSA-PKCS1v15(publicKey, sha256hex(body))).
    // Protocol as implemented by the open source client github.com/juacas/zte_tracker (zte_client.py, reboot()).
    private val key2048 = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAodPTerkUVCYmv28SOfRV7UKHVujx/HjCUTAWy9l0L5H0JV0LfDudTdMNPEKloZsNam3YrtEnq6jqMLJV4ASb1d6axmIgJ636wyTUS99gj4BKs6bQSTUSE8h/QkUYv4gEIt3saMS0pZpd90y6+B/9hZxZE/RKU8e+zgRqp1/762TB7vcjtjOwXRDEL0w71Jk9i8VUQ59MR1Uj5E8X3WIcfYSK5RWBkMhfaTRM6ozS9Bqhi40xlSOb3GBxCmliCifOJNLoO9kFoWgAIw5hkSIbGH+4Csop9Uy8VvmmB+B3ubFLN35qIa5OG5+SDXn4L7FeAA5lRiGxRi8tsWrtew8wnwIDAQAB"

    private fun checkHeader(body: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(body.toByteArray()).joinToString("") { "%02x".format(it) }
        val kf = java.security.KeyFactory.getInstance("RSA")
        val pub = kf.generatePublic(java.security.spec.X509EncodedKeySpec(android.util.Base64.decode(key2048, android.util.Base64.DEFAULT)))
        val c = javax.crypto.Cipher.getInstance("RSA/ECB/PKCS1Padding")
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, pub)
        return android.util.Base64.encodeToString(c.doFinal(digest.toByteArray()), android.util.Base64.NO_WRAP)
    }

    private fun sessToken(http: Http): String? {
        val j = try { http.get("/?_type=loginData&_tag=login_entry").body } catch (_: Exception) { "" }
        return Regex("\"sess_token\"\\s*:\\s*\"([^\"]*)\"").find(j)?.groupValues?.get(1)
    }

    /** Sends a signed write. Tries the page token first, then the session token. Returns true when the router says SUCC. */
    private fun post(http: Http, tag: String, token: String, fields: List<Pair<String, String>>): Boolean {
        val tokens = listOfNotNull(token, sessToken(http)).distinct()
        for (t in tokens) {
            val body = (fields + ("_sessionTOKEN" to t)).joinToString("&") { java.net.URLEncoder.encode(it.first, "UTF-8") + "=" + java.net.URLEncoder.encode(it.second, "UTF-8") }
            val r = http.postRaw("/?_type=menuData&_tag=$tag&_=${g()}", body, mapOf(
                "Check" to checkHeader(body), "Content-Type" to "application/x-www-form-urlencoded",
                "X-Requested-With" to "XMLHttpRequest", "Origin" to http.base, "Referer" to http.base + "/"))
            DebugLog.add("POST $tag fields=" + fields.joinToString(",") { it.first } + " tokenSrc=" + (if (t == token) "page" else "sess") + " code=" + r.code, r.body.take(1200))
            if (Regex("<IF_ERRORSTR>\\s*SUCC").containsMatchIn(r.body)) return true
        }
        return false
    }

    override fun reboot(http: Http) {
        if (!modern) throw RouterException("إعادة التشغيل مدعومة لواجهة H188A الجديدة بس")
        val view = http.get("/?_type=menuView&_tag=rebootAndReset&Menu3Location=0&_=${g()}")
        val tok = hexToken(view.body) ?: ""
        if (!post(http, "devmgr_restartmgr_lua.lua", tok, listOf("IF_ACTION" to "Restart", "Btn_restart" to "")))
            throw RouterException("الراوتر مقبلش إعادة التشغيل. صدّر التشخيص وابعته.")
    }

    private fun apOf(http: Http, mac: String): String {
        http.get("/?_type=menuView&_tag=localNetStatus&_=${g()}")
        val feed = http.get("/?_type=menuData&_tag=accessdev_ssiddev_lua.lua&_=${g()}")
        val inst = props(feed.body).firstOrNull { Mac.normalize(it["ADMACAddress"] ?: "") == Mac.normalize(mac) }?.get("_InstID")
        val ap = inst?.let { Regex("(DEV\\.WIFI\\.AP\\d+)").find(it)?.value }
        return ap ?: throw RouterException("الجهاز مش متصل بالواي فاي دلوقتي، فمقدرش أحدد الشبكة اللي أحظره منها")
    }

    override fun block(http: Http, mac: String) {
        if (!modern) throw RouterException("الحظر مدعوم لواجهة H188A الجديدة بس")
        val m = Mac.normalize(mac)
        var ap = try { apOf(http, m) } catch (e: RouterException) { null }
        val ctx = loadCtx(http)
        if (ap == null) ap = ctx.rules.firstOrNull { ruleMac(it) == m }?.let { rv(it, "Interface") } ?: throw RouterException("الجهاز مش متصل بالواي فاي دلوقتي، فمقدرش أحدد الشبكة اللي أحظره منها")
        if (ctx.rules.any { ruleMac(it) == m && rv(it, "Interface") == ap }) { setPolicy(http, ap, "Ban"); return }
        setPolicy(http, ap, "Ban")
        val name = "KR" + m.replace(":", "").takeLast(6)
        var ok = false
        for (action in listOf("Apply", "Add")) {
            val c2 = loadCtx(http)
            post(http, "wlan_macfilterrule_m.lua", c2.token, listOf(
                "IF_ACTION" to action, "OBJ_ACLCFG_ID._OBJ_InstID" to "-1",
                "OBJ_ACLCFG_ID.Name" to name, "OBJ_ACLCFG_ID.Interface" to ap!!, "OBJ_ACLCFG_ID.MACAddress" to m.lowercase()))
            val after = loadCtx(http)
            if (after.rules.any { ruleMac(it) == m }) { ok = true; break }
        }
        if (!ok) throw RouterException("الراوتر مقبلش قاعدة الحظر. صدّر التشخيص وابعته عشان أضبط الطلب.")
    }

    private fun policyOf(http: Http, ap: String): String? =
        props(http.get("/?_type=menuData&_tag=wlan_macfilteraclpolicy_lua.lua&_=${g()}").body).firstOrNull { it["_InstID"] == ap }?.get("ACLPolicy")

    private fun setPolicy(http: Http, ap: String?, mode: String) {
        if (ap == null) return
        if (policyOf(http, ap) == mode) return
        val ctx = loadCtx(http)
        post(http, "wlan_macfilteraclpolicy_lua.lua", ctx.token, listOf("IF_ACTION" to "Apply", "_InstID" to ap, "ACLPolicy" to mode))
        if (policyOf(http, ap) != mode) throw RouterException("الراوتر مقبلش تفعيل القائمة السوداء. صدّر التشخيص وابعته.")
    }

    override fun unblock(http: Http, mac: String) {
        if (!modern) throw RouterException("الحظر مدعوم لواجهة H188A الجديدة بس")
        val m = Mac.normalize(mac)
        val ctx = loadCtx(http)
        val mine = ctx.rules.filter { ruleMac(it) == m }
        if (mine.isEmpty()) return
        for (r in mine) {
            val c2 = loadCtx(http)
            post(http, "wlan_macfilterrule_m.lua", c2.token, listOf("IF_ACTION" to "Delete", "OBJ_ACLCFG_ID._OBJ_InstID" to ruleInst(r)))
        }
        if (loadCtx(http).rules.any { ruleMac(it) == m }) throw RouterException("الراوتر مقبلش إلغاء الحظر. صدّر التشخيص وابعته.")
    }

    /** Read-only pages. The first one is the logged-in home page, whose menu lists the route tags (needed to finish blocking). */
    override fun diagnosticPaths(): List<String> {
        val t = System.currentTimeMillis()
        val l = ArrayList<String>()
        var n = 0L
        fun view(tag: String) { l.add("/?_type=menuView&_tag=$tag&Menu3Location=0&_=${t + n++}") }
        fun feed(tag: String) { l.add("/?_type=menuData&_tag=$tag&_=${t + n++}") }
        // Read-only probe: each page is loaded first, then its data feeds (the router rejects feeds without the page).
        view("wlanAdvanced"); feed("wlan_macfilteraclpolicy_lua.lua"); feed("wlan_macfilterrule_m.lua"); feed("wlan_acllist_status_lua.lua"); feed("accessdev_ssiddev_lua.lua")
        view("dns"); feed("dns_localdns_lua.lua"); feed("dns_hostname_lua.lua")
        view("wlanBasic"); feed("wlan_basiconoff_lua.lua"); feed("wlan_basicadconf_lua.lua"); feed("wlan_status_lua.lua"); feed("wlan_homepage_lua.lua&InstNum=5")
        view("localNetStatus"); feed("wlan_status_lua.lua"); feed("accessdev_landevs_lua.lua")
        view("networkDiag"); feed("networkdiag_dsl_lua.lua")
        view("statusMgr"); feed("devmgr_statusmgr_lua.lua")
        view("arpTable"); feed("arp_arptable_lua.lua")
        view("mmTopology"); feed("topo_lua.lua")
        for (tag in listOf("wlanSsidConf", "wlanSsidSetting", "wlanSecurity", "wlanMultiSsidConf", "internet", "wanStatus", "trafficStat", "flowStat")) view(tag)
        return l
    }

    override fun info(http: Http): List<InfoSection> {
        val out = ArrayList<InfoSection>()
        fun load(view: String, feed: String, node: String): List<Map<String, String>> {
            try { http.get("/?_type=menuView&_tag=$view&Menu3Location=0&_=${g()}") } catch (_: Exception) { }
            val r = try { http.get("/?_type=menuData&_tag=$feed&_=${g()}") } catch (_: Exception) { return emptyList() }
            return try { parseRows(r.body, node) } catch (_: Exception) { emptyList() }
        }
        load("statusMgr", "devmgr_statusmgr_lua.lua", "OBJ_DEVINFO_ID").firstOrNull()?.let { d ->
            out.add(InfoSection("الراوتر", listOf("الموديل: ${d["ModelName"] ?: "-"}", "نسخة السوفتوير: ${d["SoftwareVer"] ?: "-"}", "نسخة الهاردوير: ${d["HardwareVer"] ?: "-"}")))
        }
        val aps = load("localNetStatus", "wlan_status_lua.lua", "OBJ_WLANAP_ID").filter { it["Enable"] == "1" }
        if (aps.isNotEmpty()) {
            fun gb(v: String?): String { val b = v?.toLongOrNull() ?: return "-"; return if (b >= 1L shl 30) String.format(java.util.Locale.US, "%.2f GB", b / 1073741824.0) else String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0) }
            out.add(InfoSection("شبكات الواي فاي (الاستهلاك من آخر تشغيل للراوتر)", aps.map { a ->
                val band = when (a["WLANViewName"]) { "DEV.WIFI.RD1" -> "2.4GHz"; "DEV.WIFI.RD2" -> "5GHz"; else -> "" }
                "${a["ESSID"] ?: a["Alias"] ?: "-"} ($band)\nنزّل ${gb(a["TotalBytesReceived"])}  |  رفع ${gb(a["TotalBytesSent"])}\nقناة ${a["ChannelInUsed"] ?: "-"}"
            }))
        }
        val on = load("wlanBasic", "wlan_basiconoff_lua.lua", "OBJ_WLANSETTING_ID").associate { (it["Band"] ?: "") to it["RadioStatus"] }
        val rad = load("wlanBasic", "wlan_basicadconf_lua.lua", "OBJ_WLANSETTING_ID")
        if (rad.isNotEmpty()) out.add(InfoSection("الراديو", rad.map { r ->
            val b = r["Band"] ?: "-"
            "$b: ${if (on[b] == "1") "شغال" else "مقفول"}  |  ${r["Standard"] ?: ""}  |  قناة ${if (r["AutoChannelEnabled"] == "1") "تلقائي" else (r["Channel"] ?: "-")}  |  قوة ${r["TxPower"] ?: "-"}"
        }))
        return out
    }

    companion object {
        fun parseRows(xml: String, node: String): List<Map<String, String>> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(xml.trim().toByteArray()))
            val res = ArrayList<Map<String, String>>()
            val nodes = doc.getElementsByTagName(node)
            for (n in 0 until nodes.length) {
                val inst = (nodes.item(n) as Element).getElementsByTagName("Instance")
                for (i in 0 until inst.length) {
                    val kids = (0 until inst.item(i).childNodes.length).map { inst.item(i).childNodes.item(it) }.filterIsInstance<Element>()
                    val props = HashMap<String, String>()
                    var k = 0
                    while (k + 1 < kids.size) { props[kids[k].textContent.trim()] = kids[k + 1].textContent.trim(); k += 2 }
                    res.add(props)
                }
            }
            return res
        }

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
