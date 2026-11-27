package com.kerohazem.routerguard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

class SettingsActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.init(this)
        build()
    }

    override fun onResume() { super.onResume(); if (Lock.enabled(this) && !Lock.isUnlocked()) startActivity(Intent(this, LockActivity::class.java).putExtra("mode", "unlock")) }

    private fun build() {
        val c = this
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(c, 18), Ui.dp(c, 44), Ui.dp(c, 18), Ui.dp(c, 24)) }
        root.addView(Ui.title(this, "الإعدادات والأدوات"))

        root.addView(Ui.label(this, "الأمان"))
        val sec = Ui.cardView(this)
        val on = Lock.enabled(this)
        sec.addView(Ui.text(this, if (on) "قفل التطبيق: شغال" else "قفل التطبيق: متوقف", 16f, true))
        sec.addView(Ui.text(this, "رقم سري (وبصمة لو الموبايل بيدعمها) قبل ما حد يفتح التطبيق.", 12f, color = Ui.grey))
        sec.addView(Ui.tonal(this, if (on) "تغيير الرقم السري" else "تفعيل الرقم السري") { startActivityForResult(Intent(this, LockActivity::class.java).putExtra("mode", "set"), 7) })
        if (on) {
            if (android.os.Build.VERSION.SDK_INT >= 28) sec.addView(Ui.tonal(this, if (Lock.bioOn(this)) "إيقاف البصمة" else "تفعيل البصمة") { Lock.setBio(this, !Lock.bioOn(this)); recreate() })
            sec.addView(Ui.tonal(this, "إلغاء القفل") { Lock.clear(this); recreate() })
        }
        root.addView(sec)

        root.addView(Ui.label(this, "الراوتر"))
        val rt = Ui.cardView(this)
        rt.addView(Ui.text(this, Session.adapter?.displayName ?: "غير متصل", 16f, true))
        rt.addView(Ui.text(this, Session.adapter?.maturity ?: "", 12f, color = Ui.grey))
        rt.addView(Ui.tonal(this, "تبديل الراوتر / راوتر تاني") { Session.logout(); startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)) })
        rt.addView(Ui.button(this, "إعادة تشغيل الراوتر", Ui.bad) {
            AlertDialog.Builder(this).setTitle("إعادة تشغيل الراوتر؟").setMessage("الإنترنت هيفصل دقيقة تقريبا.").setPositiveButton("أيوه") { _, _ ->
                io.execute { try { Session.withRouter(this) { h, a -> a.reboot(h) }; runOnUiThread { Ui.toast(this, "تم إرسال أمر إعادة التشغيل") } } catch (e: Exception) { runOnUiThread { Ui.toast(this, e.message ?: "فشل") } } }
            }.setNegativeButton("لأ", null).show()
        })
        root.addView(rt)

        root.addView(Ui.label(this, "أدوات متقدمة"))
        val adv = Ui.cardView(this)
        adv.addView(Ui.text(this, "زرار التحليل بيقرا صفحات الواي فاي و DNS والخط من الراوتر (قراءة بس، مفيش أي تغيير) وبيجهزلك ملف تبعته علشان نضيف الميزات لراوترك. مفيش خطوات تانية. وضع التسجيل اختياري للمتقدمين.", 12f, color = Ui.grey))
        adv.addView(Ui.tonal(this, "وضع التسجيل") { startActivity(Intent(this, RecorderActivity::class.java)) })
        adv.addView(Ui.button(this, "تحليل الراوتر وإرسال الملف (قراءة فقط)") { exportDiag() })
        root.addView(adv)

        root.addView(Ui.text(this, "Kero Router v${packageManager.getPackageInfo(packageName, 0).versionName}  |  بدون إعلانات", 12f, color = Ui.grey).apply { setPadding(0, Ui.dp(c, 20), 0, 0); gravity = android.view.Gravity.CENTER })
        setContentView(ScrollView(this).apply { addView(root); setBackgroundColor(Ui.bg) })
    }

    override fun onActivityResult(r: Int, res: Int, d: Intent?) { super.onActivityResult(r, res, d); if (r == 7) recreate() }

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
}
