package com.kerohazem.routerguard.adapters

import android.util.Base64
import com.kerohazem.routerguard.*

/**
 * Huawei HG8245 / DG8045 / EG8145 style ONT web UI.
 * Login flow (POST /asp/GetRandCount.asp, then POST /login.cgi with base64 password and the token)
 * and the device list page /html/bbsp/userdevinfo/getuserdevinfo.asp follow public scripts for this family.
 * The MAC-filter calls are best effort and have not been run against a real WE device.
 */
class HuaweiOntAdapter : RouterAdapter {
    override val id = "huawei_ont"
    override val displayName = "Huawei DG8045 / HG8245 / EG8145"
    override val maturity = "عرض الأجهزة: مبني على توثيق عام. الحظر: تجريبي"
    override val canBlock = true

    override fun detect(http: Http): Boolean {
        val r = http.get("/")
        val b = r.body
        return b.contains("GetRandCount") || b.contains("HG8") || b.contains("DG8045", true) ||
            b.contains("EG8145") || b.contains("Huawei", true) && b.contains("login.cgi")
    }

    override fun login(http: Http, user: String, pass: String) {
        val rand = try { http.postRaw("/asp/GetRandCount.asp", "") } catch (_: Exception) { http.get("/asp/GetRandCount.asp") }
        val token = rand.body.trim().takeLast(32)
        val r = http.postForm(
            "/login.cgi",
            mapOf(
                "UserName" to user,
                "PassWord" to Base64.encodeToString(pass.toByteArray(), Base64.NO_WRAP),
                "x.X_HW_Token" to token,
            ),
            mapOf("Cookie" to "Cookie=body:Language:english:id=-1"),
        )
        // The session cookie is named "Cookie" on this firmware family; the jar keeps what the router sent.
        if (r.code >= 400 || http.cookies["Cookie"].isNullOrEmpty() || r.body.contains("loginfail", true)) {
            throw RouterException("فشل تسجيل الدخول: تأكد من اسم المستخدم وكلمة المرور (غالبا لراوتر WE: admin أو telecomadmin)")
        }
    }

    override fun clients(http: Http): List<Client> {
        val r = http.get("/html/bbsp/userdevinfo/getuserdevinfo.asp")
        val text = Parse.unescapeHex(r.body)
        val out = LinkedHashMap<String, Client>()
        Regex("new USERDevice\\(([^)]*)\\)").findAll(text).forEach { m ->
            val f = m.groupValues[1].split(Regex("\"\\s*,\\s*\"")).map { it.trim().trim('"') }
            if (f.size >= 3) {
                val mac = Mac.normalize(f[2])
                if (Mac.find(mac).isNotEmpty()) {
                    val online = f.getOrNull(5)?.contains("online", true) ?: true
                    out[mac] = Client(mac, f[1], f.getOrNull(8) ?: "", online)
                }
            }
        }
        if (out.isEmpty()) Parse.macsWithContext(text).forEach { out[it.mac] = it }
        return out.values.toList()
    }

    private fun macPage(http: Http): String = http.get("/html/bbsp/macfilter/macfilter.asp").body

    private fun token(html: String): String =
        Regex("id=\"hwonttoken\"[^>]*value=\"([^\"]+)\"").find(html)?.groupValues?.get(1)
            ?: Regex("name=\"onttoken\"[^>]*value=\"([^\"]+)\"").find(html)?.groupValues?.get(1)
            ?: throw RouterException("لم أجد صفحة فلتر MAC في الراوتر")

    override fun block(http: Http, mac: String) {
        val html = macPage(http)
        val r = http.postForm(
            "/html/bbsp/macfilter/add.cgi?x=InternetGatewayDevice.X_HW_Security.MacFilter&RequestFile=html/bbsp/macfilter/macfilter.asp",
            mapOf("x.SourceMACAddress" to mac, "x.X_HW_Token" to token(html)),
        )
        if (r.code >= 400) throw RouterException("الراوتر رفض أمر الحظر (${r.code})")
    }

    override fun unblock(http: Http, mac: String) {
        val html = Parse.unescapeHex(macPage(http))
        val idx = Regex("(InternetGatewayDevice\\.X_HW_Security\\.MacFilter\\.\\d+)[^;]*?${Regex.escape(mac)}", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1) ?: return
        http.postForm(
            "/html/bbsp/macfilter/del.cgi?RequestFile=html/bbsp/macfilter/macfilter.asp",
            mapOf(idx to "", "x.X_HW_Token" to token(html)),
        )
    }

    override fun diagnosticPaths() = listOf(
        "/html/bbsp/userdevinfo/getuserdevinfo.asp", "/html/bbsp/macfilter/macfilter.asp",
        "/html/bbsp/common/wan_list.asp", "/html/ssmp/deviceinfo/deviceinfo.asp",
    )
}
