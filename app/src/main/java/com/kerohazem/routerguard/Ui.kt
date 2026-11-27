package com.kerohazem.routerguard

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*

object Ui {
    val primary = Color.parseColor("#1F4FD8")
    val bg = Color.parseColor("#F3F5FA")
    val ok = Color.parseColor("#1E9E5A")
    val bad = Color.parseColor("#D64545")
    val grey = Color.parseColor("#6B7280")

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun rounded(color: Int, r: Float = 28f) = GradientDrawable().apply { setColor(color); cornerRadius = r }

    fun rtl(a: Activity) { a.window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL }

    fun text(c: Context, s: String, size: Float = 15f, bold: Boolean = false, color: Int = Color.parseColor("#111827")) =
        TextView(c).apply {
            text = s; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.START
        }

    fun button(c: Context, s: String, color: Int = primary, onClick: () -> Unit) = Button(c).apply {
        text = s; setTextColor(Color.WHITE); isAllCaps = false; textSize = 15f
        background = rounded(color)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 50)).apply { topMargin = dp(c, 10) }
    }

    fun input(c: Context, hint: String, password: Boolean = false, number: Boolean = false) = EditText(c).apply {
        this.hint = hint
        setSingleLine()
        inputType = when {
            password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            number -> InputType.TYPE_CLASS_NUMBER
            else -> InputType.TYPE_CLASS_TEXT
        }
        background = rounded(Color.WHITE, 20f)
        setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(c, 10) }
    }

    fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_LONG).show()
}
