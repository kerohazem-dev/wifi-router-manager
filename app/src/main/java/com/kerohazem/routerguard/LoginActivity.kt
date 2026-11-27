package com.kerohazem.routerguard

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import com.kerohazem.routerguard.adapters.Adapters
import java.util.concurrent.Executors

class LoginActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.init(this)
        if (Lock.enabled(this) && !Lock.isUnlocked()) {
            startActivity(Intent(this, LockActivity::class.java).putExtra("mode", "unlock").putExtra("launch", true)); finish(); return
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        val prefs = Session.prefs(this)
        val c = this

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.bg) }

        // Hero header
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF0B1B4D.toInt(), 0xFF1F4FD8.toInt(), 0xFF00A8E8.toInt())).apply {
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, Ui.dp(c, 36).toFloat(), Ui.dp(c, 36).toFloat(), Ui.dp(c, 36).toFloat(), Ui.dp(c, 36).toFloat())
            }
            setPadding(Ui.dp(c, 24), Ui.dp(c, 64), Ui.dp(c, 24), Ui.dp(c, 56))
        }
        hero.addView(ImageView(this).apply { setImageResource(R.drawable.logo); layoutParams = LinearLayout.LayoutParams(Ui.dp(c, 92), Ui.dp(c, 92)) })
        hero.addView(Ui.text(this, "Kero Router", 30f, true, 0xFFFFFFFF.toInt()).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(c, 12), 0, 0) })
        hero.addView(Ui.text(this, "تحكم كامل في الراوتر من موبايلك", 14f, color = 0xCCFFFFFF.toInt()).apply { gravity = Gravity.CENTER })
        root.addView(hero)

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(c, 18), Ui.dp(c, 18), Ui.dp(c, 18), Ui.dp(c, 24)) }

        val host = Ui.input(this, "عنوان الراوتر (مثلا 192.168.1.1)").apply { setText(prefs.getString("host", "192.168.1.1")) }
        val user = Ui.input(this, "اسم المستخدم").apply { setText(prefs.getString("user", "admin")) }
        val pass = Ui.input(this, "كلمة المرور", password = true).apply { setText(prefs.getString("pass", "")) }
        val spin = Spinner(this)
        val names = listOf("اكتشاف تلقائي") + Adapters.all.map { it.displayName }
        spin.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        val ids = listOf("auto") + Adapters.all.map { it.id }
        spin.setSelection(ids.indexOf(prefs.getString("adapter", "auto")).coerceAtLeast(0))
        val status = Ui.text(this, "", 14f, color = Ui.bad).apply { setPadding(0, Ui.dp(c, 8), 0, 0) }

        // Saved routers
        val saved = Profiles.list(this)
        if (saved.isNotEmpty()) {
            body.addView(Ui.label(this, "الراوترات المحفوظة"))
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            saved.forEach { p ->
                row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = Ui.rounded(Ui.card, Ui.dp(c, 16).toFloat()); setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10))
                    layoutParams = Ui.lp(top = 6, c = c)
                    addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                        addView(Ui.text(c, p.name.ifEmpty { p.host }, 15f, true)); addView(Ui.text(c, "${p.host}  |  ${p.user}", 12f, color = Ui.grey)) })
                    addView(Button(c).apply { text = "حذف"; isAllCaps = false; setTextColor(Ui.bad); background = null; setOnClickListener { Profiles.remove(c, p.host); recreate() } })
                    setOnClickListener { host.setText(p.host); user.setText(p.user); pass.setText(p.pass); spin.setSelection(ids.indexOf(p.adapter).coerceAtLeast(0)) }
                })
            }
            body.addView(row)
        }

        val form = Ui.cardView(this).apply { layoutParams = Ui.lp(top = 14, c = c) }
        form.addView(Ui.text(this, "تسجيل الدخول للراوتر", 17f, true))
        form.addView(Ui.text(this, "بيانات لوحة التحكم (مكتوبة تحت الراوتر عادة)", 12f, color = Ui.grey))
        form.addView(host); form.addView(user); form.addView(pass)
        form.addView(Ui.label(this, "موديل الراوتر"))
        form.addView(spin)
        val name = Ui.input(this, "اسم للراوتر (اختياري، علشان تحفظه)")
        form.addView(name)
        form.addView(Ui.button(this, "دخول") {
            status.setTextColor(Ui.grey); status.text = "جاري الاتصال..."
            val h = host.text.toString().trim(); val u = user.text.toString().trim(); val p = pass.text.toString()
            val aid = ids[spin.selectedItemPosition]; val nm = name.text.toString().trim()
            io.execute {
                try {
                    Session.connect(this, h, u, p, aid)
                    if (nm.isNotEmpty() || Profiles.list(this).any { it.host == h }) Profiles.upsert(this, RouterProfile(nm.ifEmpty { Profiles.list(this).firstOrNull { it.host == h }?.name ?: h }, h, u, p, Session.adapter?.id ?: aid))
                    runOnUiThread { startActivity(Intent(this, MainActivity::class.java)); finish() }
                } catch (e: Exception) {
                    runOnUiThread { status.setTextColor(Ui.bad); status.text = e.message ?: "تعذر الاتصال بالراوتر. اتأكد إنك على واي فاي الراوتر." }
                }
            }
        })
        form.addView(status)
        body.addView(form)
        body.addView(Ui.text(this, "🔒 البيانات بتتخزن على الموبايل ده بس وبتتبعت للراوتر بس. مفيش إعلانات.", 12f, color = Ui.grey).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(c, 18), 0, 0) })
        root.addView(body)
        setContentView(ScrollView(this).apply { addView(root); setBackgroundColor(Ui.bg); isFillViewport = true })
    }
}
