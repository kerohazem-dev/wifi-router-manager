package com.kerohazem.routerguard

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Gravity
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

/**
 * Edits Wi-Fi name / password / hidden / max devices by driving the router's OWN web page in a tiny WebView
 * (same approach the Router Chef app uses on this ZTE web UI), so the router builds and signs the request itself.
 * Nothing here talks to the router outside that page. Values of the user's router are never logged or uploaded.
 */
class WifiEditActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private var radios = JSONArray()
    private var mode = "read"          // read | write | post
    private var target = "0"
    private var wr: JSONObject = JSONObject()
    private var finished = false
    private var loadTries = 0
    private var scheme = "https"
    private var hostName = "192.168.1.1"
    private var gotAny = false
    private lateinit var dbg: TextView
    private lateinit var errTv: TextView

    private lateinit var ssidIn: EditText
    private lateinit var passIn: EditText
    private lateinit var maxIn: EditText
    private lateinit var hideSw: Switch

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.init(this)
        val c = this
        Session.busy = true
        try { Session.bindWifi(this) } catch (_: Exception) { }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(c, 16), Ui.dp(c, 30), Ui.dp(c, 16), Ui.dp(c, 20)) }
        col.addView(Ui.title(this, "تعديل الواي فاي"))
        col.addView(Ui.text(this, "التعديل بيتم من صفحة الراوتر نفسها (زي تطبيق راوتر شيف). الراوتر هو اللي بيحفظ.", 12f, color = Ui.grey))
        status = Ui.text(this, "جاري الاتصال بالراوتر وقراءة الإعدادات... (حتى دقيقة)", 14f, color = Ui.primary).apply { setPadding(0, Ui.dp(c, 14), 0, Ui.dp(c, 6)) }
        col.addView(status)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(body)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
            settings.userAgentString = "Mozilla/5.0 (X11; U; Linux i686; en-US; rv:1.9.0.4) Gecko/20100101 Firefox/4.0"
            addJavascriptInterface(Bridge(), "KR")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(v: WebView, url: String?) { if (!finished) inject() }
                override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                    if (!r.isForMainFrame || finished) return
                    errTv.text = errTv.text.toString().takeLast(600) + "\nERR code=" + e.errorCode + " " + e.description + " url=" + r.url + " try=" + (loadTries + 1)
                    if (loadTries < 5) {
                        loadTries++
                        scheme = if (scheme == "http") "https" else "http"
                        v.postDelayed({ if (!finished) v.loadUrl("${'$'}scheme://${'$'}hostName/") }, 800)
                    } else fail("تعذر فتح صفحة الراوتر (" + e.description + "). اتأكد إنك على واي فاي الراوتر.")
                }
                override fun onReceivedHttpError(v: WebView, r: WebResourceRequest, e: android.webkit.WebResourceResponse) {
                    if (r.isForMainFrame) errTv.text = errTv.text.toString().takeLast(600) + "\nHTTP " + e.statusCode + " " + r.url
                }
                override fun onPageStarted(v: WebView, url: String?, f: Bitmap?) { errTv.text = errTv.text.toString().takeLast(600) + "\nSTART " + url }
                @SuppressLint("WebViewClientOnReceivedSslError")
                override fun onReceivedSslError(v: WebView, h: android.webkit.SslErrorHandler, e: android.net.http.SslError) { errTv.text = errTv.text.toString().takeLast(600) + "\nSSL " + e.primaryError; h.proceed() }
            }
        }
        dbg = Ui.text(this, "", 11f, color = Ui.grey).apply { setPadding(0, Ui.dp(c, 8), 0, 0) }
        col.addView(dbg)
        errTv = Ui.text(this, "", 11f, color = Ui.warn).apply { setPadding(0, Ui.dp(c, 6), 0, 0) }
        col.addView(errTv)
        setContentView(ScrollView(this).apply { addView(col); setBackgroundColor(Ui.bg) })
        Session.bindWifi(this)
        errTv.text = "host=" + (Session.prefs(this).getString("host", "?") ?: "?") + " gw=" + Session.gateway(this)
        hostName = Session.prefs(this).getString("host", "192.168.1.1") ?: "192.168.1.1"
        web.loadUrl("${'$'}scheme://${'$'}hostName/")
        web.postDelayed({ if (!finished && mode == "read" && radios.length() == 0 && !gotAny) fail("الراوتر مردش. شوف الرسالة اللي تحت وابعتلي صورة.") }, 45000)
    }

    override fun onDestroy() {
        finished = true
        try { web.evaluateJavascript("try{var l=document.getElementById('logout')||document.getElementById('mmLogout');if(l)l.click()}catch(e){}", null) } catch (_: Exception) { }
        Session.busy = false
        try { web.destroy() } catch (_: Exception) { }
        super.onDestroy()
    }

    override fun onResume() { super.onResume(); if (Lock.enabled(this) && !Lock.isUnlocked()) startActivity(Intent(this, LockActivity::class.java).putExtra("mode", "unlock")) }

    private fun fail(msg: String) { runOnUiThread { finished = true; status.setTextColor(Ui.bad); status.text = msg } }

    private fun inject() {
        val p = Session.prefs(this)
        val params = JSONObject().put("mode", mode).put("id", target).put("user", p.getString("user", "") ?: "").put("pass", p.getString("pass", "") ?: "")
            .put("ssid", wr.optString("ssid")).put("password", wr.optString("password")).put("hidden", wr.optBoolean("hidden")).put("open", wr.optBoolean("open")).put("max", wr.optString("max"))
            .put("timeout", if (mode == "post") 20000 else 40000)
        web.evaluateJavascript("(function(P){" + JS + "})(" + params.toString() + ");", null)
    }

    inner class Bridge {
        @JavascriptInterface
        fun cb(s: String) {
            val o = try { JSONObject(s) } catch (_: Exception) { return }
            runOnUiThread {
                gotAny = true
                when (o.optString("r")) {
                    "hb" -> { dbg.text = o.optString("d"); return@runOnUiThread }
                    "logging_in" -> status.text = "تسجيل الدخول للراوتر..."
                    "nav", "wait" -> status.text = "فتح صفحة الواي فاي..."
                    "read" -> { radios = o.optJSONArray("radios") ?: JSONArray(); showForm(0) }
                    "apply_clicked" -> { mode = "post"; status.text = "اتبعت الأمر للراوتر... استنى" }
                    "applied" -> done("تم الحفظ. لو الواي فاي فصل منك، اتصل بالاسم/الباسورد الجديد.")
                    "applied_unconfirmed" -> done("الأمر اتبعت للراوتر. لو الواي فاي فصل منك فغالبا اتطبق، اتصل بالاسم/الباسورد الجديد وراجع.")
                    "bad_login" -> fail("بيانات دخول الراوتر غلط. ارجع سجّل دخول من الشاشة الرئيسية.")
                    "busy" -> fail("الراوتر بيقول فيه مستخدم تاني داخل. استنى دقيقة وجرب تاني.")
                    "retry" -> fail("الراوتر طالب تستنى " + o.optInt("sec") + " ثانية قبل محاولة دخول تانية.")
                    "timeout" -> fail("الراوتر اتأخر أو الصفحة مختلفة عن المتوقع. مفيش حاجة اتغيرت.")
                }
            }
        }
    }

    private fun done(msg: String) { finished = true; status.setTextColor(Ui.ok); status.text = msg; body.removeAllViews()
        body.addView(Ui.button(this, "رجوع") { finish() }) }

    private var openSec = false
    private fun radioRow(c: android.content.Context, a: String, b: String, firstOn: Boolean, onSel: (Boolean) -> Unit): RadioGroup {
        val g = RadioGroup(c).apply { orientation = RadioGroup.VERTICAL }
        val r1 = RadioButton(c).apply { text = a; id = 101; setTextColor(Ui.ink) }
        val r2 = RadioButton(c).apply { text = b; id = 102; setTextColor(Ui.ink) }
        g.addView(r1); g.addView(r2)
        g.check(if (firstOn) 101 else 102)
        g.setOnCheckedChangeListener { _, id -> onSel(id == 101) }
        return g
    }

    private fun showForm(i: Int) {
        val c = this
        finished = true
        status.setTextColor(Ui.ok); status.text = "اتقرت الإعدادات"
        body.removeAllViews()
        if (radios.length() == 0) { fail("مفيش شبكات واي فاي اتقرت."); return }
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (k in 0 until radios.length()) {
            val r = radios.getJSONObject(i.coerceAtLeast(0).let { k })
            val on = k == i
            val t = r.optString("title")
            val nm = if (t.contains("5")) "تردد 5 جيجا" else if (k == 0) "تردد 2.4 جيجا" else t.ifEmpty { "شبكة ${k + 1}" }
            tabs.addView(Ui.text(this, nm, 14f, true, if (on) android.graphics.Color.WHITE else Ui.grey).apply {
                gravity = Gravity.CENTER; setPadding(Ui.dp(c, 14), Ui.dp(c, 9), Ui.dp(c, 14), Ui.dp(c, 9))
                background = if (on) Ui.gradient(c, 16, Ui.primary, Ui.primary2) else Ui.glass(c, 16, Ui.field)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = Ui.dp(c, 6) }
                setOnClickListener { showForm(k) }
            })
        }
        body.addView(tabs)
        val r = radios.getJSONObject(i)
        val card = Ui.cardView(this).apply { layoutParams = Ui.lp(top = 12, c = c) }
        card.addView(Ui.label(this, "اسم الشبكة"))
        ssidIn = Ui.input(this, "ادخل اسم الشبكة").apply { setText(r.optString("ssid")) }
        card.addView(ssidIn)
        var hid = r.optBoolean("hidden")
        card.addView(Ui.label(this, "الحالة"))
        card.addView(radioRow(this, "ظاهرة", "مخفية", !hid) { hid = !it; hideSw.isChecked = hid })
        hideSw = Switch(this).apply { isChecked = hid; visibility = android.view.View.GONE }
        card.addView(hideSw)
        card.addView(Ui.label(this, "الرقم السري (8 حروف على الأقل)"))
        passIn = Ui.input(this, "ادخل باسورد الشبكة").apply { setText(r.optString("password")) }
        card.addView(passIn)
        openSec = r.optString("enc").contains("No Security", true)
        card.addView(Ui.label(this, "الأمان"))
        card.addView(radioRow(this, "محمي", "مفتوح", !openSec) { openSec = !it })
        maxIn = Ui.input(this, "أقصى عدد أجهزة", number = true)
        if (r.optString("max").isNotEmpty()) { card.addView(Ui.label(this, "اقصى عدد")); maxIn.setText(r.optString("max")); card.addView(maxIn) }
        body.addView(card)
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = Ui.lp(top = 14, c = c) }
        bar.addView(Ui.button(this, "تطبيق الإعدادات") { save(r) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = Ui.dp(c, 8) } })
        bar.addView(Ui.tonal(this, "إعادة التحميل") { recreate() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        body.addView(bar)
    }

    private fun save(r: JSONObject) {
        val ssid = ssidIn.text.toString().trim(); val pw = passIn.text.toString()
        if (ssid.isEmpty() || ssid.length > 32) { Ui.toast(this, "اسم الشبكة من 1 لـ 32 حرف"); return }
        if (!openSec && pw.isNotEmpty() && pw.length < 8) { Ui.toast(this, "كلمة السر لازم 8 حروف على الأقل"); return }
        wr = JSONObject().put("ssid", ssid).put("password", pw).put("hidden", hideSw.isChecked).put("open", openSec)
            .put("max", if (r.optString("max").isNotEmpty()) maxIn.text.toString().trim() else "")
        target = r.optString("id", "0"); mode = "write"; finished = false
        status.setTextColor(Ui.primary); status.text = "جاري التطبيق على الراوتر..."; body.removeAllViews()
        inject()
    }

    companion object {
        private val JS = """
if (window.__krT) clearInterval(window.__krT);
var t0 = Date.now(), lastHb = 0, lastClick = 0, err = '', phase = '', queue = null, qi = 0, out = [], applied = false, at = 0, tries = 0;
function g(i) { return document.getElementById(i); }
function say(o) { try { KR.cb(JSON.stringify(o)); } catch (e) {} }
function done(o) { clearInterval(window.__krT); say(o); }
function ttl(s) { var e = document.querySelector(s); return e ? e.innerText : ''; }
function pwShown(i) {
  var sp = g('Switch_KeyPassType:' + i) || g('ShowKeyPassphrase:' + i);
  if (!sp) return true;
  var e = g('KeyPassphrase:' + i);
  return !!e && e.value.indexOf('\t') < 0 && e.value.replace(/\s/g, '') !== '';
}
function openRadio(i) {
  var c = g('changeArea_WLANSSIDConf:' + i);
  if (!c || c.style.display === 'none') { var a = g('instName_WLANSSIDConf:' + i); if (a) a.click(); return false; }
  var sp = g('Switch_KeyPassType:' + i) || g('ShowKeyPassphrase:' + i);
  if (sp && !pwShown(i)) { sp.click(); return false; }
  return true;
}
function step() {
  if (Date.now() - t0 > P.timeout) { done({r: 'timeout', phase: phase, err: err}); return; }
  var html = document.documentElement.innerHTML;
  if (Date.now() - lastHb > 2000) {
    lastHb = Date.now();
    var le0 = g('login_error_span'), tw = g('login_error_waittime');
    say({r: 'hb', d: 'phase=' + phase + ' t=' + Math.round((Date.now() - t0) / 1000) + 's login=' + (g('Frm_Username') ? 1 : 0) + ' home=' + ((g('homeWrapper') || g('WANUrl')) ? 1 : 0) + ' nav=' + (g('mainNavigator') ? 1 : 0) + ' wlan=' + (g('WLANSSIDConf_container') ? 1 : 0) + ' err=' + (le0 ? le0.innerText.slice(0, 40) : '') + ' wait=' + (tw ? tw.value : '') + ' title=' + document.title.slice(0, 30)});
  }
  var tw2 = g('login_error_waittime');
  if (tw2 && parseInt(tw2.value) > 1) { done({r: 'retry', sec: parseInt(tw2.value)}); return; }
  if (html.indexOf('Another user has logged in') >= 0) { done({r: 'busy'}); return; }
  var cl = g('confirmLayer');
  if (P.mode === 'post') {
    if (cl && cl.style.display === 'block') { var ok = cl.querySelector('input[value="OK"]') || g('confirmOK'); if (ok) ok.click(); }
    var sc = document.querySelector('#changeArea_WLANSSIDConf\\:' + P.id + ' .succHint');
    if (sc && sc.style.display !== 'none') { setTimeout(function () { say({r: 'applied'}); }, 800); clearInterval(window.__krT); }
    return;
  }
  var u = g('Frm_Username');
  if ((u || g('login_error_span')) && !g('homeWrapper') && !g('WANUrl')) {
    if (!u) { phase = 'login-wait'; return; }
    var le = g('login_error_span');
    if (tries > 0 && le && /error\./.test(le.innerText)) { done({r: 'bad_login'}); return; }
    if (tries >= 3) { done({r: 'bad_login'}); return; }
    if (Date.now() - lastClick < 6000) return;
    lastClick = Date.now();
    phase = 'login'; tries++; say({r: 'logging_in'});
    u.value = P.user; g('Frm_Password').value = P.pass;
    var b = g('LoginId') || g('loginBtn'); if (b) b.click();
    return;
  }
  var skip = document.querySelector('input[value="Skip"]'); if (skip) { skip.click(); return; }
  if (cl && cl.style.display === 'block') { var ok2 = cl.querySelector('input[value="OK"]'); if (ok2) ok2.click(); return; }
  if (!g('mainNavigator')) { phase = 'wait-ui'; return; }
  var info = g('WLANSSIDConf_container');
  if (!(info && info.style.display === '')) {
    phase = 'nav'; say({r: 'nav'});
    if (ttl('#mainNavigator .SelectMenuItem') !== 'Local Network') { var m = g('localnet') || g('mmLocalnet'); if (m) m.click(); return; }
    if (ttl('#commLeft .selectClass2Menu') !== 'WLAN') { var s = document.querySelector('a[title="WLAN"]'); if (s) s.click(); return; }
    if (ttl('#commRight .AEleMenu3Selected') !== 'WLAN Basic') { var v = g('wlanBasic') || g('ssmWlanBasicAd'); if (v) v.click(); return; }
    var bar = document.querySelector('#WLANSSIDConfBar'); if (bar) bar.click();
    return;
  }
  if (P.mode === 'read') {
    phase = 'read';
    if (!queue) {
      queue = [].slice.call(document.querySelectorAll('a[id^="instName_WLANSSIDConf:"]')).slice(0, 4).map(function (a) { return {id: a.id.split(':')[1], title: a.getAttribute('title') || a.innerText}; });
      if (!queue.length) queue = [{id: '0', title: ''}];
    }
    var q = queue[qi];
    if (!q) { done({r: 'read', radios: out}); return; }
    if (!openRadio(q.id)) return;
    var se = document.querySelector('#changeArea_WLANSSIDConf\\:' + q.id + ' input[id^="ESSID:"]');
    var pe = g('KeyPassphrase:' + q.id), hs = g('ESSIDHideEnable1:' + q.id), ec = g('EncryptionType:' + q.id), mx = g('MaxUserNum:' + q.id);
    var sp0 = g('Switch_KeyPassType:' + q.id) || g('ShowKeyPassphrase:' + q.id);
    out.push({id: q.id, title: q.title, ssid: se ? se.value : '', password: (pe && sp0) ? pe.value : (pe ? pe.value : ''), hidden: hs ? !hs.checked : false, enc: ec ? ec.value : '', max: mx ? mx.value : ''});
    qi++;
    return;
  }
  if (P.mode === 'write') {
    phase = 'write';
    if (!openRadio(P.id)) return;
    var i = P.id;
    var se2 = document.querySelector('#changeArea_WLANSSIDConf\\:' + i + ' input[id^="ESSID:"]');
    if (se2) se2.value = P.ssid;
    var h0 = g('ESSIDHideEnable0:' + i), h1 = g('ESSIDHideEnable1:' + i);
    if (P.hidden) { if (h0) h0.checked = true; } else { if (h1) h1.checked = true; }
    var ec2 = g('EncryptionType:' + i), pe2 = g('KeyPassphrase:' + i);
    if (P.open) { if (ec2) ec2.value = 'No Security'; } else if (P.password) {
      if (ec2 && ec2.value.indexOf('WPA') < 0 && ec2.value.indexOf('11i') < 0) ec2.value = 'WPA/WPA2-PSK-TKIP/AES';
      if (pe2) pe2.value = P.password;
    }
    var mx2 = g('MaxUserNum:' + i); if (mx2 && P.max) mx2.value = P.max;
    var ap = g('Btn_apply_WLANSSIDConf:' + i);
    if (ap) { say({r: 'apply_clicked'}); ap.click(); applied = true; clearInterval(window.__krT); }
  }
}
window.__krT = setInterval(function () { try { step(); } catch (e) { err = String(e); } }, 500);
"""
    }
}
