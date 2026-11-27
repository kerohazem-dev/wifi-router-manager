package com.kerohazem.routerguard

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.*
import com.kerohazem.routerguard.adapters.Adapters
import java.util.concurrent.Executors

class LoginActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.rtl(this)
        if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        val prefs = Session.prefs(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.bg)
            setPadding(Ui.dp(this@LoginActivity, 22), Ui.dp(this@LoginActivity, 40), Ui.dp(this@LoginActivity, 22), Ui.dp(this@LoginActivity, 22))
        }
        root.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@LoginActivity, 84), Ui.dp(this@LoginActivity, 84))
        })
        root.addView(Ui.text(this, "Kero Router", 30f, true, Ui.primary))
        root.addView(Ui.text(this, "ادخل بيانات لوحة تحكم الراوتر (اللي مكتوبة تحت الراوتر)", 14f, color = Ui.grey))

        val host = Ui.input(this, "عنوان الراوتر (مثلا 192.168.1.1)").apply { setText(prefs.getString("host", "192.168.1.1")) }
        val user = Ui.input(this, "اسم المستخدم").apply { setText(prefs.getString("user", "admin")) }
        val pass = Ui.input(this, "كلمة المرور", password = true).apply { setText(prefs.getString("pass", "")) }
        val spin = Spinner(this)
        val names = listOf("اكتشاف تلقائي") + Adapters.all.map { it.displayName }
        spin.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        val ids = listOf("auto") + Adapters.all.map { it.id }
        spin.setSelection(ids.indexOf(prefs.getString("adapter", "auto")).coerceAtLeast(0))
        val status = Ui.text(this, "", 14f, color = Ui.bad)

        root.addView(host); root.addView(user); root.addView(pass)
        root.addView(Ui.text(this, "موديل الراوتر", 14f, color = Ui.grey).apply { setPadding(0, Ui.dp(this@LoginActivity, 14), 0, 0) })
        root.addView(spin)
        root.addView(Ui.button(this, "دخول") {
            status.setTextColor(Ui.grey); status.text = "جاري الاتصال..."
            val h = host.text.toString().trim(); val u = user.text.toString().trim(); val p = pass.text.toString()
            val aid = ids[spin.selectedItemPosition]
            io.execute {
                try {
                    Session.connect(this, h, u, p, aid)
                    runOnUiThread { startActivity(Intent(this, MainActivity::class.java)); finish() }
                } catch (e: Exception) {
                    runOnUiThread { status.setTextColor(Ui.bad); status.text = e.message ?: "تعذر الاتصال بالراوتر. اتأكد إنك على واي فاي الراوتر." }
                }
            }
        })
        root.addView(status)
        root.addView(Ui.text(this, "البيانات بتتخزن على الموبايل ده بس وبتتبعت للراوتر بس.", 12f, color = Ui.grey).apply { setPadding(0, Ui.dp(this@LoginActivity, 18), 0, 0) })
        setContentView(ScrollView(this).apply { addView(root); setBackgroundColor(Ui.bg) })
    }
}
