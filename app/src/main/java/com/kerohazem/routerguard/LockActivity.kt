package com.kerohazem.routerguard

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.*

/** PIN screen. mode "unlock" asks for the PIN; mode "set" creates one. */
class LockActivity : Activity() {
    private var entered = ""
    private var first: String? = null
    private lateinit var dots: TextView
    private lateinit var msg: TextView
    private lateinit var mode: String

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.init(this)
        mode = intent.getStringExtra("mode") ?: "unlock"
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setBackgroundColor(Ui.bg); setPadding(Ui.dp(context, 28), Ui.dp(context, 56), Ui.dp(context, 28), Ui.dp(context, 20)) }
        root.addView(ImageView(this).apply { setImageResource(R.drawable.logo); layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 72), Ui.dp(context, 72)) })
        root.addView(Ui.text(this, if (mode == "set") "اختار رقم سري للتطبيق" else "Kero Router", 22f, true).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 14), 0, 0) })
        msg = Ui.text(this, if (mode == "set") "٤ أرقام على الأقل" else "ادخل الرقم السري", 14f, color = Ui.grey).apply { gravity = Gravity.CENTER }
        root.addView(msg)
        dots = Ui.text(this, "", 30f, true, Ui.primary).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 18), 0, Ui.dp(context, 18)) }
        root.addView(dots)
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✓")
        for (r in 0 until 4) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = Ui.lp(top = 8, c = context); layoutDirection = android.view.View.LAYOUT_DIRECTION_LTR }
            for (k in keys.subList(r * 3, r * 3 + 3)) {
                row.addView(Button(this).apply {
                    text = k; textSize = 22f; isAllCaps = false; setTextColor(Ui.ink); stateListAnimator = null
                    background = Ui.rounded(if (k == "✓") Ui.primary else Ui.card, Ui.dp(context, 30).toFloat())
                    if (k == "✓") setTextColor(Ui.onPrimary)
                    layoutParams = LinearLayout.LayoutParams(0, Ui.dp(context, 62), 1f).apply { setMargins(Ui.dp(context, 6), 0, Ui.dp(context, 6), 0) }
                    setOnClickListener { press(k) }
                })
            }
            root.addView(row)
        }
        if (mode == "set") root.addView(Ui.tonal(this, "إلغاء") { setResult(RESULT_CANCELED); finish() })
        setContentView(root)
        draw()
        if (mode == "unlock" && Lock.bioOn(this) && android.os.Build.VERSION.SDK_INT >= 28) bio()
    }

    private fun draw() { dots.text = if (entered.isEmpty()) "• • • •".replace("•", "○") else entered.map { "●" }.joinToString(" ") }

    private fun press(k: String) {
        when (k) {
            "⌫" -> entered = entered.dropLast(1)
            "✓" -> submit()
            else -> { if (entered.length < 8) entered += k; if (mode == "unlock" && Lock.check(this, entered)) { done(); return } }
        }
        draw()
    }

    private fun submit() {
        if (entered.length < 4) { msg.text = "٤ أرقام على الأقل"; return }
        if (mode == "unlock") { if (Lock.check(this, entered)) done() else { msg.setTextColor(Ui.bad); msg.text = "الرقم غلط"; entered = ""; draw() } ; return }
        if (first == null) { first = entered; entered = ""; msg.text = "اكتبه تاني للتأكيد"; draw() }
        else if (first == entered) { Lock.set(this, entered); Lock.markUnlocked(); setResult(RESULT_OK); finish() }
        else { first = null; entered = ""; msg.setTextColor(Ui.bad); msg.text = "مش متطابق، ابدأ من الأول"; draw() }
    }

    private fun done() { Lock.markUnlocked(); setResult(RESULT_OK); if (intent.getBooleanExtra("launch", false)) startActivity(Intent(this, LoginActivity::class.java)); finish() }

    private fun bio() {
        try {
            val bp = android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle("Kero Router").setNegativeButton("الرقم السري", mainExecutor) { _, _ -> }.build()
            bp.authenticate(android.os.CancellationSignal(), mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) { done() }
            })
        } catch (_: Exception) { }
    }

    override fun onBackPressed() { if (mode == "set") super.onBackPressed() else moveTaskToBack(true) }
}
