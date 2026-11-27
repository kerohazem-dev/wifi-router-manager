package com.kerohazem.routerguard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
import org.json.JSONObject

/**
 * Hidden engine that drives the router's own web page (same idea Router Chef uses on the H188A).
 * It is never shown. It preloads the Wi-Fi settings in the background so the editor opens instantly,
 * keeps the session for a short while, then logs out so the app's normal polling can resume.
 * Router values live only in memory.
 */
object WifiEngine {
    private val main = Handler(Looper.getMainLooper())
    private var web: WebView? = null
    private var app: Context? = null
    @Volatile var radios: JSONArray? = null
    @Volatile var readAt = 0L
    @Volatile var state = "idle"     // idle, loading, ready, applying, applied, error
    @Volatile var message = ""
    @Volatile var diag = ""
    @Volatile var listener: (() -> Unit)? = null
    private var mode = "read"
    private var target = "0"
    private var wr = JSONObject()
    private var scheme = "https"
    private var host = "192.168.1.1"
    private var loadTries = 0
    private var live = false
    private val shutdownRun = Runnable { shutdown() }
    private val watchdog = Runnable { if (state == "loading" || state == "applying") fail("الراوتر اتأخر. جرب تاني بعد ثواني.") }

    private fun notifyUi() { main.post { listener?.invoke() } }
    fun fresh() = radios != null && System.currentTimeMillis() - readAt < 120_000

    /** Start the background read if there is nothing fresh. Call from any thread. */
    fun prefetch(c: Context) { main.post { if (!live && !fresh()) start(c.applicationContext, "read", JSONObject(), "0") else keepAlive(60_000) } }

    fun apply(c: Context, id: String, w: JSONObject) {
        main.post {
            if (live && web != null && state != "loading") { mode = "write"; target = id; wr = w; state = "applying"; message = ""; arm(40_000); notifyUi(); inject() }
            else start(c.applicationContext, "write", w, id)
        }
    }

    fun keepAlive(ms: Long) { main.removeCallbacks(shutdownRun); if (live && state != "loading" && state != "applying") main.postDelayed(shutdownRun, ms) }
    fun release(ms: Long) { keepAlive(ms) }
    fun cancelRelease() { main.removeCallbacks(shutdownRun) }

    private fun arm(ms: Long) { main.removeCallbacks(watchdog); main.postDelayed(watchdog, ms) }

    @SuppressLint("SetJavaScriptEnabled")
    private fun start(c: Context, m: String, w: JSONObject, id: String) {
        shutdown(false)
        app = c; mode = m; wr = w; target = id
        state = if (m == "read") "loading" else "applying"; message = ""; diag = ""; loadTries = 0; scheme = "https"; live = true
        Session.busy = true
        try { Session.bindWifi(c) } catch (_: Exception) { }
        host = Session.prefs(c).getString("host", null) ?: Session.gateway(c)
        val v = WebView(c)
        web = v
        v.settings.javaScriptEnabled = true; v.settings.domStorageEnabled = true
        v.settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        v.settings.cacheMode = WebSettings.LOAD_NO_CACHE
        v.settings.userAgentString = "Mozilla/5.0 (X11; U; Linux i686; en-US; rv:1.9.0.4) Gecko/20100101 Firefox/4.0"
        v.addJavascriptInterface(Bridge(), "KR")
        v.webViewClient = object : WebViewClient() {
            override fun onPageStarted(w2: WebView, url: String?, f: Bitmap?) { diag = (diag + "\nSTART " + url).takeLast(500) }
            override fun onPageFinished(w2: WebView, url: String?) { if (live && state != "error") inject() }
            override fun onReceivedError(w2: WebView, r: WebResourceRequest, e: WebResourceError) {
                if (!r.isForMainFrame || !live) return
                diag = (diag + "\nERR " + e.errorCode + " " + e.description + " " + r.url).takeLast(500)
                if (loadTries < 5) {
                    loadTries++
                    scheme = if (scheme == "http") "https" else "http"
                    w2.postDelayed({ if (live) w2.loadUrl("$scheme://$host/") }, 600)
                } else fail("تعذر فتح صفحة الراوتر. اتأكد إنك على واي فاي الراوتر.")
            }
            override fun onReceivedHttpError(w2: WebView, r: WebResourceRequest, e: WebResourceResponse) {
                if (r.isForMainFrame) diag = (diag + "\nHTTP " + e.statusCode + " " + r.url).takeLast(500)
            }
            @SuppressLint("WebViewClientOnReceivedSslError")
            override fun onReceivedSslError(w2: WebView, h: SslErrorHandler, e: android.net.http.SslError) { h.proceed() }
        }
        arm(if (m == "read") 45_000 else 60_000)
        notifyUi()
        v.loadUrl("$scheme://$host/")
    }

    private fun inject() {
        val v = web ?: return
        val c = app ?: return
        val p = Session.prefs(c)
        val params = JSONObject().put("mode", mode).put("id", target)
            .put("user", p.getString("user", "") ?: "").put("pass", p.getString("pass", "") ?: "")
            .put("ssid", wr.optString("ssid")).put("password", wr.optString("password")).put("hidden", wr.optBoolean("hidden"))
            .put("open", wr.optBoolean("open")).put("max", wr.optString("max"))
            .put("timeout", if (mode == "post") 20000 else 40000)
        v.evaluateJavascript("(function(P){" + JS + "})(" + params.toString() + ");", null)
    }

    private fun fail(msg: String) { main.post { main.removeCallbacks(watchdog); state = "error"; message = msg; notifyUi(); shutdown() } }

    fun shutdown(clearUi: Boolean = true) {
        main.removeCallbacks(shutdownRun); main.removeCallbacks(watchdog)
        val v = web
        if (v != null) {
            try { v.evaluateJavascript("try{var l=document.getElementById('logout')||document.getElementById('mmLogout');if(l)l.click()}catch(e){}", null) } catch (_: Exception) { }
            main.postDelayed({ try { v.destroy() } catch (_: Exception) { } }, 1500)
        }
        web = null
        val was = live
        live = false
        Session.busy = false
        if (was && clearUi) { if (state == "loading" || state == "applying") state = "idle"; notifyUi() }
    }

    private class Bridge {
        @JavascriptInterface
        fun cb(s: String) {
            val o = try { JSONObject(s) } catch (_: Exception) { return }
            main.post { handle(o) }
        }
    }

    private fun handle(o: JSONObject) {
        if (!live) return
        when (o.optString("r")) {
            "hb" -> { diag = (o.optString("d") + "\n" + diag).take(500); return }
            "read" -> {
                radios = o.optJSONArray("radios"); readAt = System.currentTimeMillis()
                main.removeCallbacks(watchdog)
                if (mode == "read") { state = "ready"; message = ""; notifyUi(); keepAlive(60_000) }
            }
            "apply_clicked" -> { mode = "post"; arm(30_000) }
            "applied", "applied_unconfirmed" -> {
                main.removeCallbacks(watchdog)
                val arr = radios
                if (arr != null) for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    if (r.optString("id") == target) {
                        r.put("ssid", wr.optString("ssid")); r.put("hidden", wr.optBoolean("hidden"))
                        if (wr.optString("password").isNotEmpty()) r.put("password", wr.optString("password"))
                        if (wr.optString("max").isNotEmpty()) r.put("max", wr.optString("max"))
                        r.put("enc", if (wr.optBoolean("open")) "No Security" else "WPA/WPA2-PSK-TKIP/AES")
                    }
                }
                state = "applied"
                message = if (o.optString("r") == "applied") "اتحفظ واتطبق في الراوتر" else "اتبعت للراوتر. لو الواي فاي فصل منك، اتصل بالاسم والباسورد الجديد"
                mode = "idle"; notifyUi(); keepAlive(20_000)
            }
            "bad_login" -> fail("بيانات دخول الراوتر غلط. سجّل دخول من الشاشة الرئيسية.")
            "busy" -> fail("الراوتر بيقول فيه مستخدم تاني داخل. استنى دقيقة وجرب تاني.")
            "retry" -> fail("الراوتر طالب تستنى " + o.optInt("sec") + " ثانية قبل محاولة دخول تانية.")
            "timeout" -> fail("الراوتر اتأخر أو الصفحة مختلفة عن المتوقع.")
        }
    }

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
      var an = [].slice.call(document.querySelectorAll('a[id^="instName_WLANSSIDConf:"]')).map(function (a) { return {id: a.id.split(':')[1], title: a.getAttribute('title') || a.innerText}; });
      queue = [];
      var a0 = an.filter(function (x) { return x.id === '0'; })[0];
      var a5 = an.filter(function (x) { return x.title.indexOf('5GHz') >= 0; })[0];
      if (a0) queue.push(a0);
      if (a5) queue.push(a5);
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
