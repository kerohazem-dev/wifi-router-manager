package com.kerohazem.routerguard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

/** Single-screen app with 4 bottom tabs: Home, Devices, Network, Settings. */
class MainActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var content: FrameLayout
    private lateinit var nav: LinearLayout
    private var rows: List<Row> = emptyList()
    private var tab = lastTab
    private var routerName = "Kero Router"
    private var modelName = ""
    private var status = "جاري الاتصال..."
    private var statusOk = false
    private var lastTickTxt = ""
    private var usageTxt = ""
    private var scroller: ScrollView? = null

    companion object { var lastTab = 0 }

    data class Row(val mac: String, val client: Client?, val p: Policy)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.init(this)
        val c = this
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.bg) }
        content = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
        root.addView(content)
        nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = Ui.glass(c, 0, Ui.card)
            setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8))
        }
        val items = listOf("\uD83C\uDFE0" to "الرئيسية", "\uD83D\uDCF1" to "الأجهزة", "\uD83D\uDCF6" to "الشبكة", "\u2699\uFE0F" to "الإعدادات")
        items.forEachIndexed { i, (ic, lb) ->
            nav.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 6))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(Ui.dp(c, 3), 0, Ui.dp(c, 3), 0) }
                addView(Ui.text(c, ic, 20f).apply { gravity = Gravity.CENTER })
                addView(Ui.text(c, lb, 11f, true).apply { gravity = Gravity.CENTER })
                setOnClickListener { select(i) }
            })
        }
        root.addView(nav)
        setContentView(root)
        select(tab)
        refresh()
    }

    private fun styleNav() {
        for (i in 0 until nav.childCount) {
            val v = nav.getChildAt(i) as LinearLayout
            val on = i == tab
            v.background = if (on) Ui.gradient(this, 18, Ui.tint(Ui.primary, 70), Ui.tint(Ui.primary2, 70)) else null
            (v.getChildAt(1) as TextView).setTextColor(if (on) Ui.ink else Ui.grey)
        }
    }

    private fun select(i: Int) { if (i != tab) scroller = null; tab = i; lastTab = i; styleNav(); render() }

    private val ticker = object : Runnable { override fun run() { refresh(); window.decorView.postDelayed(this, 20000) } }
    override fun onResume() { super.onResume(); if (Lock.enabled(this) && !Lock.isUnlocked()) startActivity(Intent(this, LockActivity::class.java).putExtra("mode", "unlock")); window.decorView.postDelayed(ticker, 20000) }
    override fun onPause() { window.decorView.removeCallbacks(ticker); super.onPause() }
    override fun onActivityResult(r: Int, res: Int, d: Intent?) { super.onActivityResult(r, res, d); if (r == 7) recreate() }

    private fun running() = Session.prefs(this).getBoolean("running", false)

    private fun page(): LinearLayout {
        val c = this
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(c, 16), Ui.dp(c, 30), Ui.dp(c, 16), Ui.dp(c, 20)) }
        val sv = ScrollView(this).apply { setBackgroundColor(Ui.bg); isVerticalScrollBarEnabled = false; addView(col) }
        val keep = scroller?.scrollY ?: 0
        content.removeAllViews(); content.addView(sv); scroller = sv
        if (keep > 0 && tab <= 1) sv.post { sv.scrollTo(0, keep) }
        return col
    }

    private fun header(col: LinearLayout, title: String, sub: String, withLogo: Boolean) {
        val c = this
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (withLogo) r.addView(ImageView(this).apply { setImageResource(R.drawable.logo); layoutParams = LinearLayout.LayoutParams(Ui.dp(c, 46), Ui.dp(c, 46)).apply { marginEnd = Ui.dp(c, 12) } })
        r.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            addView(Ui.text(c, title, 22f, true)); if (sub.isNotEmpty()) addView(Ui.text(c, sub, 13f, color = Ui.grey)) })
        r.addView(Ui.text(this, "\uD83D\uDD04", 20f).apply { setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8)); background = Ui.glass(c, 14); setOnClickListener { refresh(); if (tab == 2) render() } })
        col.addView(r)
    }

    private fun section(col: LinearLayout, title: String, action: String? = null, onAction: (() -> Unit)? = null) {
        val c = this
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutParams = Ui.lp(top = 20, c = c); setPadding(Ui.dp(c, 4), 0, Ui.dp(c, 4), Ui.dp(c, 8)) }
        r.addView(Ui.text(c, title, 17f, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        if (action != null) r.addView(Ui.text(c, "$action ‹", 13f, true, Ui.primary).apply { setOnClickListener { onAction?.invoke() } })
        col.addView(r)
    }

    private fun render() {
        when (tab) { 0 -> renderHome(); 1 -> renderDevices(); 2 -> renderNetwork(); else -> renderSettings() }
    }

    // ---------------------------------------------------------------- Home
    private fun renderHome() {
        val c = this; val col = page()
        header(col, "Kero Router", if (routerName != "Kero Router") "أهلاً بيك، $routerName" else "أهلاً بيك", true)
        val on = running()
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF2A2680.toInt(), 0xFF1B2F8F.toInt(), 0xFF123E7A.toInt())).apply { cornerRadius = Ui.dp(c, 26).toFloat(); setStroke(Ui.dp(c, 1), Ui.stroke) }
            setPadding(Ui.dp(c, 20), Ui.dp(c, 18), Ui.dp(c, 20), Ui.dp(c, 18)); layoutParams = Ui.lp(top = 16, c = c)
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            addView(Ui.text(c, (if (statusOk) "\u25CF " else "\u25CB ") + (if (statusOk) "الشبكة شغالة" else "مش متصل بالراوتر"), 20f, true, if (statusOk) Ui.ok else Ui.warn))
            addView(Ui.text(c, if (modelName.isNotEmpty()) modelName else status, 13f, color = 0xCCFFFFFF.toInt()).apply { setPadding(0, Ui.dp(c, 4), 0, 0) })
            addView(Ui.text(c, lastTickTxt, 12f, color = 0x99FFFFFF.toInt()).apply { setPadding(0, Ui.dp(c, 4), 0, 0) }) })
        top.addView(FrameLayout(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x22FFFFFF); setStroke(Ui.dp(c, 4), if (statusOk) Ui.ok else Ui.grey) }
            layoutParams = LinearLayout.LayoutParams(Ui.dp(c, 68), Ui.dp(c, 68))
            addView(Ui.text(c, "\uD83D\uDCF6", 28f).apply { gravity = Gravity.CENTER; layoutParams = FrameLayout.LayoutParams(-1, -1) })
        })
        hero.addView(top)
        hero.addView(Ui.text(c, usageTxt, 12f, color = 0xBBFFFFFF.toInt()).apply { setPadding(0, Ui.dp(c, 12), 0, 0) })
        col.addView(hero)

        val online = rows.count { it.client?.online == true && !it.p.blocked }
        val blocked = rows.count { it.p.blocked }
        val tiles = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = Ui.lp(top = 12, c = c) }
        fun tile(ic: String, big: String, lbl: String, color: Int, click: (() -> Unit)? = null) = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = Ui.glass(c, 20)
            setPadding(Ui.dp(c, 6), Ui.dp(c, 14), Ui.dp(c, 6), Ui.dp(c, 14))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(Ui.dp(c, 4), 0, Ui.dp(c, 4), 0) }
            addView(Ui.text(c, ic, 20f).apply { gravity = Gravity.CENTER })
            addView(Ui.text(c, big, 20f, true, color).apply { gravity = Gravity.CENTER })
            addView(Ui.text(c, lbl, 12f, color = Ui.grey).apply { gravity = Gravity.CENTER })
            if (click != null) setOnClickListener { click() }
        }
        tiles.addView(tile("\uD83D\uDC65", "$online", "متصل", Ui.ok) { select(1) })
        tiles.addView(tile("\uD83D\uDEAB", "$blocked", "محظور", Ui.bad) { select(1) })
        tiles.addView(tile("\uD83D\uDEE1\uFE0F", if (on) "شغالة" else "متوقفة", "المراقبة", if (on) Ui.primary else Ui.warn) { toggleService() })
        col.addView(tiles)

        section(col, "المراقبة والحدود")
        val mon = Ui.cardView(this)
        mon.addView(Ui.text(c, "بتفصل أي جهاز لما وقته يخلص (حد يومي أو جلسة مؤقتة). لازم تفضل شغالة علشان الحدود تشتغل.", 13f, color = Ui.grey))
        mon.addView(Ui.button(c, if (on) "\u23F8  إيقاف المراقبة" else "\u25B6  تشغيل المراقبة", if (on) Ui.bad else Ui.primary) { toggleService() })
        col.addView(mon)

        section(col, "الأجهزة", if (rows.size > 4) "عرض الكل" else null) { select(1) }
        if (rows.isEmpty()) col.addView(Ui.text(c, "مفيش أجهزة لسه. اضغط تحديث.", 14f, color = Ui.grey))
        rows.take(4).forEach { col.addView(deviceCard(it)) }
    }

    // ------------------------------------------------------------- Devices
    private fun renderDevices() {
        val c = this; val col = page()
        header(col, "الأجهزة", "${rows.size} جهاز، دوس على أي جهاز للتحكم", false)
        if (rows.isEmpty()) col.addView(Ui.text(c, "مفيش أجهزة لسه. اضغط تحديث.", 14f, color = Ui.grey).apply { setPadding(0, Ui.dp(c, 20), 0, 0) })
        rows.forEach { col.addView(deviceCard(it)) }
    }

    private fun deviceCard(r: Row): View {
        val c = this
        val title = r.p.name.ifEmpty { r.client?.name?.ifEmpty { null } ?: "جهاز غير معروف" }
        val state = when {
            r.p.blocked -> "محظور" to Ui.bad
            r.client == null || !r.client.online -> "غير متصل" to Ui.grey
            else -> "متصل" to Ui.ok
        }
        val (emoji, tone) = Ui.deviceIcon(title)
        val card = Ui.cardView(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutParams = Ui.lp(top = 8, c = c) }
        card.addView(Ui.text(c, emoji, 22f).apply {
            gravity = Gravity.CENTER; background = Ui.rounded(Ui.tint(tone, 60), Ui.dp(c, 14).toFloat())
            layoutParams = LinearLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48))
        })
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 8), 0); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        col.addView(Ui.text(c, title, 16f, true))
        col.addView(Ui.text(c, r.p.ip.ifEmpty { "-" }, 12f, color = Ui.grey))
        val info = StringBuilder()
        val usedTxt = "${r.p.usedSec / 60} د ${r.p.usedSec % 60} ث"
        if (r.p.dailyLimitMin >= 0) info.append("الحد اليومي: ${r.p.dailyLimitMin} د، استخدم $usedTxt. ")
        else if (r.p.usedSec > 0) info.append("أونلاين النهاردة: $usedTxt. ")
        if (r.p.sessionEnd > System.currentTimeMillis()) info.append("جلسة مؤقتة باقي ${(r.p.sessionEnd - System.currentTimeMillis()) / 60000} د.")
        if (r.p.unblockAt > System.currentTimeMillis()) info.append("فك حظر تلقائي الساعة " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(r.p.unblockAt)) + ".")
        if (info.isNotEmpty()) col.addView(Ui.text(c, info.toString(), 12f, color = Ui.primary).apply { setPadding(0, Ui.dp(c, 3), 0, 0) })
        card.addView(col)
        card.addView(Ui.chip(c, state.first, state.second))
        card.setOnClickListener { actions(r) }
        return card
    }

    // ------------------------------------------------------------- Network
    private fun renderNetwork() {
        val c = this; val col = page()
        header(col, "الشبكة", "معلومات الراوتر وتعديل الواي فاي", false)
        col.addView(Ui.button(this, "تعديل اسم وباسورد الواي فاي") { startActivity(Intent(this, WifiEditActivity::class.java)) }.apply { layoutParams = Ui.lp(top = 12, c = c) })
        col.addView(Ui.text(c, "بيفتح صفحة الراوتر نفسها ويعدّل منها. محتاج واجهة الراوتر بالإنجليزي. جرّبه مرة وبلّغنا.", 12f, color = Ui.grey).apply { setPadding(Ui.dp(c, 4), Ui.dp(c, 6), 0, 0) })
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(Ui.text(c, "جاري القراءة...", 14f, color = Ui.grey).apply { setPadding(0, Ui.dp(c, 16), 0, 0) })
        col.addView(box)
        io.execute {
            try {
                val s = Session.withRouter(this) { h, a -> a.info(h) }
                runOnUiThread {
                    if (tab != 2) return@runOnUiThread
                    box.removeAllViews()
                    WifiEngine.prefetch(this)
                    if (s.isEmpty()) box.addView(Ui.text(c, "الراوتر ده مش بيعرض معلومات إضافية لسه.", 14f, color = Ui.grey))
                    s.forEach { sec ->
                        section(box, sec.title)
                        val card = Ui.cardView(c)
                        sec.lines.forEachIndexed { i, l -> card.addView(Ui.text(c, l, 14f).apply { if (i > 0) setPadding(0, Ui.dp(c, 8), 0, 0) }) }
                        box.addView(card)
                    }
                }
            } catch (e: Exception) { runOnUiThread { if (tab == 2) { box.removeAllViews(); box.addView(Ui.text(c, e.message ?: "فشل", 14f, color = Ui.bad)) } } }
        }
    }

    // ------------------------------------------------------------ Settings
    private fun renderSettings() {
        val c = this; val col = page()
        header(col, "الإعدادات", "الأمان والراوتر والأدوات", false)
        section(col, "الأمان")
        val sec = Ui.cardView(this)
        val on = Lock.enabled(this)
        sec.addView(Ui.text(this, if (on) "قفل التطبيق: شغال" else "قفل التطبيق: متوقف", 16f, true))
        sec.addView(Ui.text(this, "رقم سري (وبصمة لو الموبايل بيدعمها) قبل ما حد يفتح التطبيق.", 12f, color = Ui.grey))
        sec.addView(Ui.tonal(this, if (on) "تغيير الرقم السري" else "تفعيل الرقم السري") { startActivityForResult(Intent(this, LockActivity::class.java).putExtra("mode", "set"), 7) })
        if (on) {
            if (android.os.Build.VERSION.SDK_INT >= 28) sec.addView(Ui.tonal(this, if (Lock.bioOn(this)) "إيقاف البصمة" else "تفعيل البصمة") { Lock.setBio(this, !Lock.bioOn(this)); recreate() })
            sec.addView(Ui.tonal(this, "إلغاء القفل") { Lock.clear(this); recreate() })
        }
        col.addView(sec)

        section(col, "الراوتر")
        val rt = Ui.cardView(this)
        rt.addView(Ui.text(this, Session.adapter?.displayName ?: "غير متصل", 16f, true))
        if (!Session.adapter?.maturity.isNullOrEmpty()) rt.addView(Ui.text(this, Session.adapter?.maturity ?: "", 12f, color = Ui.grey))
        rt.addView(Ui.tonal(this, "تبديل الراوتر / راوتر تاني") { Session.logout(); startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)) })
        rt.addView(Ui.button(this, "إعادة تشغيل الراوتر", Ui.bad) {
            AlertDialog.Builder(this).setTitle("إعادة تشغيل الراوتر؟").setMessage("الإنترنت هيفصل دقيقة تقريبا.").setPositiveButton("أيوه") { _, _ ->
                io.execute { try { Session.withRouter(this) { h, a -> a.reboot(h) }; runOnUiThread { Ui.toast(this, "تم إرسال أمر إعادة التشغيل") } } catch (e: Exception) { runOnUiThread { Ui.toast(this, e.message ?: "فشل") } } }
            }.setNegativeButton("لأ", null).show()
        })
        col.addView(rt)

        section(col, "جدولة المراقبة (ساعات الحدود)")
        val sp = Session.prefs(this)
        val sc = Ui.cardView(this)
        val schOn = sp.getBoolean("sch_on", false)
        sc.addView(Ui.text(this, if (schOn) "الجدولة شغالة: الحدود اليومية بتشتغل في الفترة دي بس" else "الجدولة متوقفة: الحدود شغالة طول اليوم", 14f, true))
        sc.addView(Ui.text(this, "برا الفترة دي الحدود اليومية بتتوقف (مفيش حظر ولا عد وقت). الجلسات المؤقتة والفك التلقائي بيشتغلوا عادي.", 12f, color = Ui.grey))
        sc.addView(Ui.tonal(this, if (schOn) "إيقاف الجدولة" else "تفعيل الجدولة") { sp.edit().putBoolean("sch_on", !schOn).apply(); renderSettings() })
        fun timeBtn(label: String, key: String, def: Int) = Ui.tonal(this, label + ": " + Sched.hm(sp.getInt(key, def))) {
            val v = sp.getInt(key, def)
            android.app.TimePickerDialog(this, { _, h, mi -> sp.edit().putInt(key, h * 60 + mi).apply(); renderSettings() }, v / 60, v % 60, true).show()
        }
        sc.addView(timeBtn("تشغيل الحدود من", "sch_from", 8 * 60))
        sc.addView(timeBtn("إيقاف الحدود الساعة", "sch_to", 23 * 60))
        val days = listOf("السبت" to 7, "الأحد" to 1, "الاثنين" to 2, "الثلاثاء" to 3, "الأربعاء" to 4, "الخميس" to 5, "الجمعة" to 6)
        val mask = sp.getInt("sch_days", 127)
        val dayRow = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; layoutParams = Ui.lp(top = 10, c = c) }
        val dl = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        days.forEach { (nm, d) ->
            val on = (mask shr (d - 1)) and 1 == 1
            dl.addView(Ui.text(this, nm, 13f, true, if (on) Color.WHITE else Ui.grey).apply {
                gravity = Gravity.CENTER; background = if (on) Ui.gradient(c, 16, Ui.primary, Ui.primary2) else Ui.glass(c, 16, Ui.field)
                setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8))
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = Ui.dp(c, 6) }
                setOnClickListener { sp.edit().putInt("sch_days", mask xor (1 shl (d - 1))).apply(); renderSettings() }
            })
        }
        dayRow.addView(dl); sc.addView(dayRow)
        col.addView(sc)

        section(col, "أدوات متقدمة")
        val adv = Ui.cardView(this)
        adv.addView(Ui.text(this, "زرار التحليل بيقرا صفحات الراوتر (قراءة بس، مفيش أي تغيير) وبيجهزلك ملف خاص تبعته لنفسك أو للمطور. وضع التسجيل اختياري للمتقدمين.", 12f, color = Ui.grey))
        adv.addView(Ui.tonal(this, "وضع التسجيل") { startActivity(Intent(this, RecorderActivity::class.java)) })
        adv.addView(Ui.button(this, "تحليل الراوتر وإرسال الملف (قراءة فقط)") { exportDiag() })
        col.addView(adv)

        col.addView(Ui.text(this, "Kero Router v${packageManager.getPackageInfo(packageName, 0).versionName}  |  بدون إعلانات", 12f, color = Ui.grey).apply { setPadding(0, Ui.dp(c, 20), 0, 0); gravity = Gravity.CENTER })
    }

    private fun exportDiag() {
        io.execute {
            try {
                val txt = Session.diagnostics(this)
                val dir = File(cacheDir, "diag").also { it.mkdirs() }
                val f = File(dir, "kero-router-diagnostics.txt").also { it.writeText(txt) }
                val uri = android.net.Uri.parse("content://$packageName.diag/" + f.name)
                runOnUiThread {
                    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(Intent.createChooser(i, "مشاركة التشخيص (ملف)"))
                }
            } catch (e: Exception) { runOnUiThread { Ui.toast(this, e.message ?: "فشل") } }
        }
    }

    // ---------------------------------------------------------------- Data
    private fun toggleService() {
        if (running()) { EnforcerService.stop(this); Ui.toast(this, "المراقبة اتوقفت") } else {
            EnforcerService.start(this)
            val pm = getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                try { startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName"))) } catch (_: Exception) { }
            }
        }
        window.decorView.postDelayed({ if (tab <= 1) render() }, 500)
    }

    private fun refresh() {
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
                    rows = r; statusOk = true
                    val lt = Session.prefs(this).getLong("lastTick", 0L)
                    routerName = Profiles.list(this).firstOrNull { it.host == Session.prefs(this).getString("host", "") }?.name?.ifEmpty { null } ?: "Kero Router"
                    modelName = a?.displayName ?: ""
                    status = ""
                    lastTickTxt = if (!running()) "المراقبة متوقفة" else if (lt == 0L) "في انتظار أول فحص..." else "آخر فحص " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(lt))
                    val u = Usage.update(this)
                    usageTxt = "استهلاك الموبايل ده النهاردة: واي فاي ${Usage.fmt(u.wifi)}  |  داتا ${Usage.fmt(u.mobile)}"
                    if (tab <= 1) render()
                }
            } catch (e: Exception) {
                runOnUiThread { statusOk = false; status = "خطأ: ${e.message}"; modelName = ""; if (tab == 0) render() }
            }
        }
    }

    private fun actions(r: Row) {
        val items = arrayOf("تحديد وقت يومي", "جلسة مؤقتة (وقت محدد)", "فصل / حظر الآن", "فك الحظر", "فك الحظر تلقائياً الساعة...", "تسمية الجهاز", "إلغاء الحد والجلسة والفك التلقائي")
        AlertDialog.Builder(this).setTitle(r.p.name.ifEmpty { r.mac }).setItems(items) { _, w ->
            when (w) {
                0 -> askMinutes("الحد اليومي بالدقائق") { m -> Session.store(this).update(r.mac) { it.dailyLimitMin = m; it.sessionEnd = 0 }; autoStart(); refresh() }
                1 -> askMinutes("مدة الجلسة بالدقائق") { m ->
                    startSession(r, m)
                    AlertDialog.Builder(this).setTitle("فك الحظر تلقائياً بعد الجلسة؟").setMessage("تقدر تحدد ساعة يتفك فيها الحظر لوحده بعد ما الجلسة تخلص.")
                        .setPositiveButton("حدد الساعة") { _, _ -> pickUnblock(r, System.currentTimeMillis() + m * 60000L) }.setNegativeButton("لأ", null).show()
                }
                2 -> doRouter(r, true)
                3 -> doRouter(r, false)
                4 -> pickUnblock(r, maxOf(System.currentTimeMillis(), r.p.sessionEnd))
                5 -> askText("الاسم") { n -> Session.store(this).update(r.mac) { it.name = n }; refresh() }
                6 -> { Session.store(this).update(r.mac) { it.dailyLimitMin = -1; it.sessionEnd = 0; it.usedSec = 0; it.unblockAt = 0 }; refresh() }
            }
        }.show()
    }

    /** Next occurrence of the chosen time of day strictly after [after]. */
    private fun pickUnblock(r: Row, after: Long) {
        val now = java.util.Calendar.getInstance()
        android.app.TimePickerDialog(this, { _, h, mi ->
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = after; set(java.util.Calendar.HOUR_OF_DAY, h); set(java.util.Calendar.MINUTE, mi); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
            if (cal.timeInMillis <= after) cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
            Session.store(this).update(r.mac) { it.unblockAt = cal.timeInMillis }
            autoStart()
            Ui.toast(this, "هيتفك الحظر تلقائياً الساعة " + Sched.hm(h * 60 + mi) + " (لازم المراقبة تفضل شغالة)")
            refresh()
        }, now.get(java.util.Calendar.HOUR_OF_DAY), now.get(java.util.Calendar.MINUTE), true).show()
    }

    private fun autoStart() { if (!running()) { EnforcerService.start(this); window.decorView.postDelayed({ if (tab <= 1) render() }, 500) } }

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
