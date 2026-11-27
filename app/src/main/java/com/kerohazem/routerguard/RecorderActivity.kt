package com.kerohazem.routerguard

import android.annotation.SuppressLint
import android.app.Activity
import android.net.http.SslError
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.*
import android.widget.LinearLayout
import java.util.concurrent.Executors

/**
 * Opens the router's own web page inside the app. Requests the page sends (POSTs and menu loads) are recorded
 * with passwords and tokens masked, so the exact write request of this router model can be copied into an adapter.
 */
class RecorderActivity : Activity() {
    private lateinit var web: WebView

    private val hook = """
(function(){
  if (window.__kr) return; window.__kr = 1;
  function mask(b){ if (b==null) return ''; try { b = String(b); } catch(e){ return ''; }
    return b.split('&').map(function(p){ var i=p.indexOf('='); if(i<0) return p; var k=p.slice(0,i);
      return /pass|psk|key|token|pwd|secret/i.test(decodeURIComponent(k.replace(/\+/g,' '))) ? k+'=***' : p; }).join('&'); }
  var o = XMLHttpRequest.prototype.open, s = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.open = function(m,u){ this.__m=m; this.__u=u; if(String(u).indexOf('menuView')>=0) window.__lv=String(u); return o.apply(this, arguments); };
  XMLHttpRequest.prototype.send = function(b){ var x=this; var body=mask(b);
    x.addEventListener('loadend', function(){ try {
      var u = String(x.__u); var post = String(x.__m).toUpperCase()!=='GET';
      var resp = post ? String(x.responseText||'').replace(/<[^>]*>/g,' ').replace(/\s+/g,' ').slice(0,400) : '';
      var data='';
      if(!post && u.indexOf('menuData')>=0){ data=' data='+String(x.responseText||'').replace(/(<ParaName>[^<]*(?:pass|psk|key|token|pwd|secret)[^<]*<\/ParaName>\s*<ParaValue>)[^<]*/gi,function(m,a){return a+'***';}).replace(/<\/?(?:Instance|ajax_response_xml_root|IF_ERROR[A-Z]*)>/g,'').replace(/<\/ParaName>\s*<ParaValue>/g,'=').replace(/<\/ParaValue>/g,' ; ').replace(/<ParaName>/g,'').replace(/\s+/g,' ').slice(0,1800); }
      KR.log((post?'POST ':'GET ')+u+(post?' body='+body:'')+' status='+x.status+(post?' resp='+resp:'')+data);
      if(!post && u.indexOf('menuView')>=0){ setTimeout(dump,1200); }
    } catch(e){} });
    return s.apply(this, arguments); };
  function dump(){ try {
    var o=[]; document.querySelectorAll('input,select,textarea').forEach(function(e){
      var n=e.name||e.id||''; if(!n) return; var v=e.value||''; if(e.type==='password'||/pass|psk|key|token|pwd|secret/i.test(n)) v='***';
      o.push(n+'['+(e.type||e.tagName)+']='+String(v).slice(0,60)); });
    var m=[]; document.querySelectorAll('a,li,span,button').forEach(function(e){ var t=(e.id||e.getAttribute('data-tag')||e.getAttribute('tag')||''); var x=(e.innerText||'').trim();
      if((t||x)&&x.length<40&&e.children.length<2&&/menu|tag|Btn|submit|apply|form/i.test(t+' '+e.className)) m.push((t?t+':':'')+x); });
    KR.log('STRUCT '+location.href+' lastView='+(window.__lv||'')+' inputs: '+o.slice(0,80).join(' ; ')+' menu/buttons: '+m.slice(0,120).join(' | '));
  } catch(e){} }
  setTimeout(dump,2500); setTimeout(dump,6000);
})();
"""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.rtl(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.bg) }
        val tip = Ui.text(this, "وضع التسجيل: ادخل على صفحة الراوتر هنا، اعمل التغيير اللي عايز التطبيق يتعلمه (مثلا حظر جهاز من Access Control، أو إعادة تشغيل)، وبعدين ارجع واضغط تصدير التشخيص وابعته. الباسوردات بتتخفي.", 12f, color = Ui.grey)
        tip.setTextColor(Ui.grey); tip.setPadding(Ui.dp(this,16),Ui.dp(this,40),Ui.dp(this,16),Ui.dp(this,8)); root.addView(tip)
        web = WebView(this).apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f) }
        root.addView(web)
        root.addView(Ui.button(this, "رجوع") { finish() })
        setContentView(root)

        val base = Session.baseUrl(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        web.addJavascriptInterface(object { @JavascriptInterface fun log(s: String) { DebugLog.add("REC", s) } }, "KR")
        web.webViewClient = object : WebViewClient() {
            override fun onReceivedSslError(v: WebView, h: SslErrorHandler, e: SslError) {
                if (Http.isPrivateHost(java.net.URL(e.url).host)) h.proceed() else h.cancel()
            }
            override fun onPageStarted(v: WebView, url: String?, f: android.graphics.Bitmap?) { v.evaluateJavascript(hook, null) }
            override fun onPageFinished(v: WebView, url: String?) { v.evaluateJavascript(hook, null) }
        }
        web.loadUrl(base + "/")
    }

    override fun onDestroy() { web.destroy(); super.onDestroy() }
}
