package com.kerohazem.routerguard

import android.app.Activity
import android.os.Bundle
import android.widget.*
import java.util.concurrent.Executors

/** Read-only router facts: model, firmware, Wi-Fi networks with usage, radios. */
class InfoActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var box: LinearLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.init(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 18), Ui.dp(context, 44), Ui.dp(context, 18), Ui.dp(context, 24)) }
        root.addView(Ui.title(this, "معلومات الراوتر"))
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(box)
        root.addView(Ui.tonal(this, "تحديث") { load() })
        setContentView(ScrollView(this).apply { addView(root); setBackgroundColor(Ui.bg) })
        load()
    }

    override fun onResume() { super.onResume(); if (Lock.enabled(this) && !Lock.isUnlocked()) startActivity(android.content.Intent(this, LockActivity::class.java).putExtra("mode", "unlock")) }

    private fun load() {
        box.removeAllViews(); box.addView(Ui.text(this, "جاري القراءة...", 14f, color = Ui.grey))
        io.execute {
            try {
                val s = Session.withRouter(this) { h, a -> a.info(h) }
                runOnUiThread {
                    box.removeAllViews()
                    if (s.isEmpty()) box.addView(Ui.text(this, "الراوتر ده مش بيعرض معلومات إضافية لسه.", 14f, color = Ui.grey))
                    s.forEach { sec ->
                        box.addView(Ui.label(this, sec.title))
                        val card = Ui.cardView(this)
                        sec.lines.forEachIndexed { i, l -> card.addView(Ui.text(this, l, 14f).apply { if (i > 0) setPadding(0, Ui.dp(context, 8), 0, 0) }) }
                        box.addView(card)
                    }
                }
            } catch (e: Exception) { runOnUiThread { box.removeAllViews(); box.addView(Ui.text(this, e.message ?: "فشل", 14f, color = Ui.bad)) } }
        }
    }
}
