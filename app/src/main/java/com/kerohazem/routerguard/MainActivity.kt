package com.kerohazem.routerguard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var list: ListView
    private lateinit var routerTitle: TextView
    private lateinit var routerSub: TextView
    private lateinit var chips: LinearLayout
    private lateinit var usageTv: TextView
    private lateinit var monTv: TextView
    private lateinit var runBtn: Button
    private var rows: List<Row> = emptyList()

    data class Row(val mac: String, val client: Client?, val p: Policy)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.init(this)
        val c = this
        list = ListView(this).apply { divider = null; setBackgroundColor(Ui.bg); clipToPadding = false; setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), Ui.dp(c, 16)); selector = android.graphics.drawable.ColorDrawable(0) }

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF0B1B4D.toInt(), 0xFF1F4FD8.toInt(), 0xFF00A8E8.toInt())).apply { cornerRadius = Ui.dp(c, 26).toFloat() }
            setPadding(Ui.dp(c, 20), Ui.dp(c, 18), Ui.dp(c, 20), Ui.dp(c, 18))
            layoutParams = AbsListView.LayoutParams(-1, -2)
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(ImageView(this).apply { setImageResource(R.drawable.logo); layoutParams = LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 40)) })
        top.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(c, 12), 0, 0, 0); layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            routerTitle = Ui.text(c, "Kero Router", 20f, true, Color.WHITE); routerSub = Ui.text(c, "", 12f, color = 0xCCFFFFFF.toInt())
            addView(routerTitle); addView(routerSub) })
        top.addView(Button(this).apply { text = "⚙"; textSize = 20f; setTextColor(Color.WHITE); background = null; setOnClickListener { startActivity(Intent(c, SettingsActivity::class.java)) } })
        hero.addView(top)
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, Ui.dp(c, 12), 0, 0) }
        hero.addView(chips)
        monTv = Ui.text(this, "", 12f, color = 0xDDFFFFFF.toInt()).apply { setPadding(0, Ui.dp(c, 10), 0, 0) }
        hero.addView(monTv)
        usageTv = Ui.text(this, "", 12f, color = 0xDDFFFFFF.toInt()).apply { setPadding(0, Ui.dp(c, 4), 0, 0) }
        hero.addView(usageTv)
        val headWrap = FrameLayout(this).apply { setPadding(0, Ui.dp(c, 36), 0, Ui.dp(c, 10)); addView(hero) }
        list.addHeaderView(headWrap, null, false)

        val foot = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, Ui.dp(c, 6), 0, 0) }
        foot.addView(Ui.tonal(this, "🔄  تحديث القائمة") { refresh() })
        foot.addView(Ui.tonal(this, "ℹ️  معلومات الراوتر والشبكات") { startActivity(Intent(c, InfoActivity::class.java)) })
        runBtn = Ui.button(this, "") { toggleService() }
        foot.addView(runBtn)
        list.addFooterView(foot, null, false)

        setContentView(list)
        list.adapter = RowAdapter()
        list.setOnItemClickListener { _, _, i, _ -> val k = i - list.headerViewsCount; if (k in rows.indices) actions(rows[k]) }
        updateRunBtn()
        refresh()
    }

    private val ticker = object : Runnable { override fun run() { refresh(); window.decorView.postDelayed(this, 20000) } }
    override fun onResume() { super.onResume(); if (Lock.enabled(this) && !Lock.isUnlocked()) startActivity(Intent(this, LockActivity::class.java).putExtra("mode", "unlock")); window.decorView.postDelayed(ticker, 20000) }
    override fun onPause() { window.decorView.removeCallbacks(ticker); super.onPause() }

    private fun updateRunBtn() {
        val on = Session.prefs(this).getBoolean("running", false)
        runBtn.text = if (on) "⏸  إيقاف المراقبة التلقائية" else "▶  تشغيل المراقبة (الحدود والجلسات)"
        runBtn.background = Ui.rounded(if (on) Ui.bad else Ui.ok)
    }

    private fun toggleService() {
        if (Session.prefs(this).getBoolean("running", false)) { EnforcerService.stop(this); updateRunBtn(); Ui.toast(this, "المراقبة اتوقفت"); refresh() } else {
            EnforcerService.start(this)
            val pm = getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                try { startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName"))) } catch (_: Exception) { }
            }
        }
        window.decorView.postDelayed({ updateRunBtn() }, 400)
    }

    private fun refresh() {
        routerSub.text = "جاري التحديث..."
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
                    routerTitle.text = Profiles.list(this).firstOrNull { it.host == Session.prefs(this).getString("host", "") }?.name?.ifEmpty { null } ?: "Kero Router"
                    routerSub.text = (a?.displayName ?: "") + (if (a?.maturity.isNullOrEmpty()) "" else "  |  " + a?.maturity)
                    chips.removeAllViews()
                    chips.addView(Ui.chip(this, "${cl.count { it.online }} متصل", 0xFF7CF0B8.toInt()))
                    chips.addView(Ui.chip(this, if (running) "المراقبة شغالة" else "المراقبة متوقفة", if (running) 0xFF9CC3FF.toInt() else 0xFFFFD08A.toInt()).apply { (layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(-2, -2)).also { it.marginStart = Ui.dp(this@MainActivity, 8); layoutParams = it } })
                    monTv.text = if (!running) "المراقبة متوقفة: العداد مش شغال لحد ما تشغلها" else if (lt == 0L) "في انتظار أول فحص..." else "آخر فحص " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(lt))
                    val u = Usage.update(this)
                    usageTv.text = "📶 استهلاك الموبايل ده النهاردة: واي فاي ${Usage.fmt(u.wifi)}  |  داتا ${Usage.fmt(u.mobile)}"
                    list.adapter = RowAdapter()
                    updateRunBtn()
                }
            } catch (e: Exception) {
                runOnUiThread { routerSub.text = "خطأ: ${e.message}" }
            }
        }
    }

    inner class RowAdapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(i: Int) = rows[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, p: ViewGroup?): View {
            val r = rows[i]; val c = this@MainActivity
            val title = r.p.name.ifEmpty { r.client?.name?.ifEmpty { null } ?: "جهاز غير معروف" }
            val state = when {
                r.p.blocked -> "محظور" to Ui.bad
                r.client == null || !r.client.online -> "غير متصل" to Ui.grey
                else -> "متصل" to Ui.ok
            }
            val card = Ui.cardView(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            card.addView(Ui.avatar(c, title, state.second))
            val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(c, 12), 0, 0, 0); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            col.addView(Ui.text(c, title, 16f, true))
            col.addView(Ui.text(c, "${r.p.ip.ifEmpty { "-" }}  |  ${r.mac}", 11f, color = Ui.grey))
            val info = StringBuilder()
            val usedTxt = "${r.p.usedSec / 60} د ${r.p.usedSec % 60} ث"
            if (r.p.dailyLimitMin >= 0) info.append("الحد اليومي: ${r.p.dailyLimitMin} د، استخدم $usedTxt. ")
            else if (r.p.usedSec > 0) info.append("أونلاين النهاردة: $usedTxt. ")
            if (r.p.sessionEnd > System.currentTimeMillis()) info.append("جلسة مؤقتة باقي ${(r.p.sessionEnd - System.currentTimeMillis()) / 60000} د.")
            if (info.isNotEmpty()) col.addView(Ui.text(c, info.toString(), 12f, color = Ui.primary).apply { setPadding(0, Ui.dp(c, 3), 0, 0) })
            card.addView(col)
            card.addView(Ui.chip(c, state.first, state.second))
            return FrameLayout(c).apply { setPadding(0, Ui.dp(c, 5), 0, Ui.dp(c, 5)); addView(card) }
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
}
