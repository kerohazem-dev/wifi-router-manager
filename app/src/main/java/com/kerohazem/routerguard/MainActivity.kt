package com.kerohazem.routerguard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var list: ListView
    private lateinit var header: TextView
    private lateinit var runBtn: Button
    private var rows: List<Row> = emptyList()

    data class Row(val mac: String, val client: Client?, val p: Policy)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.rtl(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.bg); setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 30), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 10)) }
        root.addView(Ui.text(this, "Kero Router | الأجهزة المتصلة", 22f, true, Ui.primary))
        header = Ui.text(this, "", 13f, color = Ui.grey)
        root.addView(header)
        list = ListView(this).apply { divider = null; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f) }
        root.addView(list)
        root.addView(Ui.button(this, "تحديث القائمة") { refresh() })
        runBtn = Ui.button(this, "") { toggleService() }
        root.addView(runBtn)
        root.addView(Ui.button(this, "إعادة تشغيل الراوتر", Ui.bad) {
            AlertDialog.Builder(this).setTitle("إعادة تشغيل الراوتر؟").setMessage("الإنترنت هيفصل دقيقة تقريبا.").setPositiveButton("أيوه") { _, _ ->
                io.execute { try { Session.withRouter(this) { h, a -> a.reboot(h) }; runOnUiThread { Ui.toast(this, "تم إرسال أمر إعادة التشغيل") } } catch (e: Exception) { runOnUiThread { Ui.toast(this, e.message ?: "فشل") } } }
            }.setNegativeButton("لأ", null).show()
        })
        root.addView(Ui.button(this, "وضع التسجيل (علّم التطبيق خطوة جديدة)", Ui.grey) { startActivity(Intent(this, RecorderActivity::class.java)) })
        root.addView(Ui.button(this, "تصدير تشخيص الراوتر (للدعم)", Ui.grey) { exportDiag() })
        setContentView(root)
        list.setOnItemClickListener { _, _, i, _ -> actions(rows[i]) }
        updateRunBtn()
        refresh()
    }

    private val ticker = object : Runnable { override fun run() { refresh(); window.decorView.postDelayed(this, 20000) } }
    override fun onResume() { super.onResume(); window.decorView.postDelayed(ticker, 20000) }
    override fun onPause() { window.decorView.removeCallbacks(ticker); super.onPause() }

    private fun updateRunBtn() {
        val on = Session.prefs(this).getBoolean("running", false)
        runBtn.text = if (on) "إيقاف المراقبة التلقائية" else "تشغيل المراقبة التلقائية (الحدود والجلسات)"
        runBtn.background = Ui.rounded(if (on) Ui.bad else Ui.ok)
    }

    private fun toggleService() {
        if (Session.prefs(this).getBoolean("running", false)) EnforcerService.stop(this) else {
            EnforcerService.start(this)
            val pm = getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                try { startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName"))) } catch (_: Exception) { }
            }
        }
        window.decorView.postDelayed({ updateRunBtn() }, 400)
    }

    private fun refresh() {
        header.text = "جاري التحديث..."
        io.execute {
            try {
                val cl = Session.withRouter(this) { h, a -> a.clients(h) }
                val store = Session.store(this)
                store.edit { pol ->
                    cl.forEach { c ->
                        val p = pol.getOrPut(c.mac) { Policy(c.mac) }
                        if (c.ip.isNotEmpty()) p.ip = c.ip
                        if (c.name.isNotEmpty() && p.name.isEmpty()) p.name = c.name
                    }
                }
                val pol = store.all()
                val byMac = cl.associateBy { it.mac }
                val r = (cl.map { it.mac } + pol.keys.filter { it !in byMac }).distinct().map { Row(it, byMac[it], pol[it]!!) }
                val a = Session.adapter
                runOnUiThread {
                    rows = r
                    val running = Session.prefs(this).getBoolean("running", false)
                    val lt = Session.prefs(this).getLong("lastTick", 0L)
                    val mon = if (!running) "المراقبة: متوقفة (العداد مش شغال لحد ما تشغلها)" else if (lt == 0L) "المراقبة: شغالة، في انتظار أول فحص" else "المراقبة: شغالة، آخر فحص " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(lt))
                    header.text = "الراوتر: ${a?.displayName ?: ""}\n${a?.maturity ?: ""}\n$mon\nعدد الأجهزة: ${cl.size}"
                    list.adapter = RowAdapter()
                    updateRunBtn()
                }
            } catch (e: Exception) {
                runOnUiThread { header.text = "خطأ: ${e.message}" }
            }
        }
    }

    inner class RowAdapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(i: Int) = rows[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, p: ViewGroup?): View {
            val r = rows[i]
            val card = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.rounded(Color.WHITE, 24f)
                setPadding(Ui.dp(context, 14), Ui.dp(context, 12), Ui.dp(context, 14), Ui.dp(context, 12))
                layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val wrap = FrameLayout(this@MainActivity).apply { setPadding(0, Ui.dp(context, 5), 0, Ui.dp(context, 5)); addView(card) }
            val title = r.p.name.ifEmpty { r.client?.name?.ifEmpty { null } ?: "جهاز غير معروف" }
            card.addView(Ui.text(this@MainActivity, title, 16f, true))
            card.addView(Ui.text(this@MainActivity, "${r.p.ip.ifEmpty { "-" }}  |  ${r.mac}", 12f, color = Ui.grey))
            val state = when {
                r.p.blocked -> "محظور" to Ui.bad
                r.client == null || !r.client.online -> "غير متصل" to Ui.grey
                else -> "متصل" to Ui.ok
            }
            card.addView(Ui.text(this@MainActivity, state.first, 13f, true, state.second))
            val info = StringBuilder()
            val usedTxt = "${r.p.usedSec / 60} د ${r.p.usedSec % 60} ث"
            if (r.p.dailyLimitMin >= 0) info.append("الحد اليومي: ${r.p.dailyLimitMin} د، استخدم $usedTxt. ")
            else if (r.p.usedSec > 0) info.append("أونلاين النهاردة: $usedTxt. ")
            if (r.p.sessionEnd > System.currentTimeMillis()) info.append("جلسة مؤقتة باقي ${(r.p.sessionEnd - System.currentTimeMillis()) / 60000} د.")
            if (info.isNotEmpty()) card.addView(Ui.text(this@MainActivity, info.toString(), 12f, color = Ui.primary))
            return wrap
        }
    }

    private fun actions(r: Row) {
        val items = arrayOf("تحديد وقت يومي", "جلسة مؤقتة (وقت محدد)", "فصل / حظر الآن", "فك الحظر", "تسمية الجهاز", "إلغاء الحد والجلسة")
        AlertDialog.Builder(this).setTitle(r.p.name.ifEmpty { r.mac }).setItems(items) { _, w ->
            when (w) {
                0 -> askMinutes("الحد اليومي بالدقائق") { m -> Session.store(this).update(r.mac) { it.dailyLimitMin = m; it.sessionEnd = 0 }; autoStart(); refresh() }
                1 -> askMinutes("مدة الجلسة بالدقائق") { m -> startSession(r, m) }
                2 -> doRouter(r, true)
                3 -> doRouter(r, false)
                4 -> askText("الاسم") { n -> Session.store(this).update(r.mac) { it.name = n }; refresh() }
                5 -> { Session.store(this).update(r.mac) { it.dailyLimitMin = -1; it.sessionEnd = 0; it.usedSec = 0 }; refresh() }
            }
        }.show()
    }

    private fun autoStart() { if (!Session.prefs(this).getBoolean("running", false)) { EnforcerService.start(this); window.decorView.postDelayed({ updateRunBtn() }, 400) } }

    private fun startSession(r: Row, minutes: Int) {
        io.execute {
            try {
                if (r.p.blocked) Session.withRouter(this) { h, a -> a.unblock(h, r.mac) }
                Session.store(this).update(r.mac) { it.blocked = false; it.sessionEnd = System.currentTimeMillis() + minutes * 60000L }
                runOnUiThread { autoStart(); Ui.toast(this, "تم: الجهاز متاح لمدة $minutes دقيقة وبعدها هيتفصل (خلي المراقبة شغالة)"); refresh() }
            } catch (e: Exception) { runOnUiThread { Ui.toast(this, e.message ?: "فشل") } }
        }
    }

    private fun doRouter(r: Row, block: Boolean) {
        io.execute {
            try {
                Session.withRouter(this) { h, a -> if (block) a.block(h, r.mac) else a.unblock(h, r.mac) }
                Session.store(this).update(r.mac) { it.blocked = block; if (!block) it.sessionEnd = 0 }
                runOnUiThread { Ui.toast(this, if (block) "تم الحظر" else "تم فك الحظر"); refresh() }
            } catch (e: Exception) { runOnUiThread { Ui.toast(this, e.message ?: "فشل") } }
        }
    }

    private fun askMinutes(title: String, ok: (Int) -> Unit) {
        val e = Ui.input(this, "عدد الدقائق", number = true)
        AlertDialog.Builder(this).setTitle(title).setView(e).setPositiveButton("تمام") { _, _ ->
            e.text.toString().toIntOrNull()?.takeIf { it >= 0 }?.let(ok) ?: Ui.toast(this, "رقم غير صحيح")
        }.setNegativeButton("إلغاء", null).show()
    }

    private fun askText(title: String, ok: (String) -> Unit) {
        val e = Ui.input(this, title)
        AlertDialog.Builder(this).setTitle(title).setView(e).setPositiveButton("تمام") { _, _ -> ok(e.text.toString().trim()) }
            .setNegativeButton("إلغاء", null).show()
    }

    private fun exportDiag() {
        io.execute {
            try {
                val txt = Session.diagnostics(this)
                val dir = File(cacheDir, "diag").also { it.mkdirs() }
                val f = File(dir, "kero-router-diagnostics.txt").also { it.writeText(txt) }
                val uri = androidx_uri(f)
                runOnUiThread {
                    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(Intent.createChooser(i, "مشاركة التشخيص (ملف)"))
                }
            } catch (e: Exception) { runOnUiThread { Ui.toast(this, e.message ?: "فشل") } }
        }
    }

    private fun androidx_uri(f: File) = android.net.Uri.parse("content://$packageName.diag/" + f.name)
}
