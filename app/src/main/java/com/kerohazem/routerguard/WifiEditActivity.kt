package com.kerohazem.routerguard

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject

/** Native Wi-Fi editor. The router's own page is only used by the hidden WifiEngine underneath. */
class WifiEditActivity : Activity() {
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private lateinit var diag: TextView
    private var sel = 0
    // Edits kept per tab while the user switches tabs.
    private val edits = HashMap<String, JSONObject>()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.init(this)
        val c = this
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(c, 16), Ui.dp(c, 30), Ui.dp(c, 16), Ui.dp(c, 20)) }
        col.addView(Ui.title(this, "إعدادات الواي فاي"))
        status = Ui.text(this, "", 13f, color = Ui.primary).apply { setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 4)) }
        col.addView(status)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(body)
        diag = Ui.text(this, "", 10f, color = Ui.grey).apply { setPadding(0, Ui.dp(c, 12), 0, 0); visibility = View.GONE }
        col.addView(diag)
        setContentView(ScrollView(this).apply { addView(col); setBackgroundColor(Ui.bg) })
        WifiEngine.cancelRelease()
        WifiEngine.prefetch(this)
        render()
    }

    override fun onResume() {
        super.onResume()
        WifiEngine.cancelRelease()
        if (Lock.enabled(this) && !Lock.isUnlocked()) startActivity(Intent(this, LockActivity::class.java).putExtra("mode", "unlock"))
        WifiEngine.listener = { if (!isFinishing) render() }
        render()
    }

    override fun onPause() { super.onPause(); WifiEngine.listener = null; WifiEngine.release(20_000) }

    private fun label(r: JSONObject, k: Int) = if (r.optString("title").contains("5")) "تردد 5 جيجا" else if (k == 0) "تردد 2.4 جيجا" else "شبكة ${k + 1}"

    private fun radioRow(a: String, b2: String, firstOn: Boolean, onSel: (Boolean) -> Unit): RadioGroup {
        val c = this
        val g = RadioGroup(c).apply { orientation = RadioGroup.VERTICAL }
        g.addView(RadioButton(c).apply { text = a; id = 101; setTextColor(Ui.ink) })
        g.addView(RadioButton(c).apply { text = b2; id = 102; setTextColor(Ui.ink) })
        g.check(if (firstOn) 101 else 102)
        g.setOnCheckedChangeListener { _, id -> onSel(id == 101) }
        return g
    }

    private fun render() {
        val c = this
        val st = WifiEngine.state
        val arr = WifiEngine.radios
        status.setTextColor(if (st == "error") Ui.bad else if (st == "applied") Ui.ok else Ui.primary)
        status.text = when (st) {
            "loading" -> "بيقرا الإعدادات من الراوتر..."
            "applying" -> "بيطبق على الراوتر..."
            "error", "applied" -> WifiEngine.message
            else -> if (arr == null) "" else "اتقرت الإعدادات"
        }
        diag.visibility = if (st == "error") View.VISIBLE else View.GONE
        diag.text = WifiEngine.diag
        body.removeAllViews()
        val n = arr?.length() ?: 0
        if (sel >= maxOf(n, 1)) sel = 0
        // tabs (2.4 / 5)
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val names = if (n == 0) listOf("تردد 2.4 جيجا", "تردد 5 جيجا") else (0 until n).map { label(arr!!.getJSONObject(it), it) }
        names.forEachIndexed { k, nm ->
            val on = k == sel
            tabs.addView(Ui.text(this, nm, 14f, true, if (on) android.graphics.Color.WHITE else Ui.grey).apply {
                gravity = Gravity.CENTER; setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10))
                background = if (on) Ui.gradient(c, 16, Ui.primary, Ui.primary2) else Ui.glass(c, 16, Ui.field)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = Ui.dp(c, 6) }
                setOnClickListener { stash(); sel = k; render() }
            })
        }
        body.addView(tabs)
        val card = Ui.cardView(this).apply { layoutParams = Ui.lp(top = 12, c = c) }
        val r = if (n > sel) arr!!.getJSONObject(sel) else null
        val key = r?.optString("id") ?: "x$sel"
        val e = edits[key]
        val ready = r != null && st != "loading" && st != "applying"
        fun v(name: String, def: String) = e?.optString(name, def) ?: def
        card.addView(Ui.label(this, "اسم الشبكة"))
        ssidIn = Ui.input(this, "ادخل اسم الشبكة").apply { setText(v("ssid", r?.optString("ssid") ?: "")); isEnabled = ready }
        card.addView(ssidIn)
        hid = e?.optBoolean("hidden", false) ?: (r?.optBoolean("hidden") ?: false)
        card.addView(Ui.label(this, "الحالة"))
        card.addView(radioRow("ظاهرة", "مخفية", !hid) { hid = !it }.apply { isEnabled = ready })
        card.addView(Ui.label(this, "الرقم السري (8 حروف على الأقل)"))
        passIn = Ui.input(this, "ادخل باسورد الشبكة").apply { setText(v("password", r?.optString("password") ?: "")); isEnabled = ready }
        card.addView(passIn)
        openSec = e?.optBoolean("open", false) ?: (r?.optString("enc")?.contains("No Security", true) ?: false)
        card.addView(Ui.label(this, "الأمان"))
        card.addView(radioRow("محمي", "مفتوح", !openSec) { openSec = !it }.apply { isEnabled = ready })
        maxIn = Ui.input(this, "أقصى عدد أجهزة", number = true)
        hasMax = r != null && r.optString("max").isNotEmpty()
        if (hasMax) { card.addView(Ui.label(this, "أقصى عدد")); maxIn.setText(v("max", r!!.optString("max"))); maxIn.isEnabled = ready; card.addView(maxIn) }
        body.addView(card)
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = Ui.lp(top = 14, c = c) }
        bar.addView(Ui.button(this, "تطبيق الإعدادات") { save(r) }.apply { isEnabled = ready; alpha = if (ready) 1f else 0.5f; layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = Ui.dp(c, 8) } })
        bar.addView(Ui.tonal(this, "إعادة التحميل") { edits.clear(); WifiEngine.radios = null; WifiEngine.shutdown(false); WifiEngine.prefetch(this); render() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        body.addView(bar)
    }

    private lateinit var ssidIn: EditText
    private lateinit var passIn: EditText
    private lateinit var maxIn: EditText
    private var hid = false
    private var openSec = false
    private var hasMax = false

    private fun stash() {
        val arr = WifiEngine.radios ?: return
        if (sel >= arr.length() || !::ssidIn.isInitialized) return
        val id = arr.getJSONObject(sel).optString("id")
        edits[id] = JSONObject().put("ssid", ssidIn.text.toString()).put("password", passIn.text.toString()).put("hidden", hid).put("open", openSec).put("max", if (hasMax) maxIn.text.toString() else "")
    }

    private fun save(r: JSONObject?) {
        if (r == null) return
        val ssid = ssidIn.text.toString().trim(); val pw = passIn.text.toString()
        if (ssid.isEmpty() || ssid.length > 32) { Ui.toast(this, "اسم الشبكة من 1 لـ 32 حرف"); return }
        if (!openSec && pw.isNotEmpty() && pw.length < 8) { Ui.toast(this, "كلمة السر لازم 8 حروف على الأقل"); return }
        val w = JSONObject().put("ssid", ssid).put("password", pw).put("hidden", hid).put("open", openSec)
            .put("max", if (hasMax) maxIn.text.toString().trim() else "")
        edits.remove(r.optString("id"))
        WifiEngine.apply(this, r.optString("id", "0"), w)
        render()
    }
}
