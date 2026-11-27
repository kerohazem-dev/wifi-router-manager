package com.kerohazem.routerguard

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*

/** Small Material 3 style toolkit built from plain views (cards, chips, tonal/filled buttons, light and dark palette). */
object Ui {
    var dark = false
    val primary get() = if (dark) Color.parseColor("#8FB0FF") else Color.parseColor("#1F4FD8")
    val onPrimary get() = if (dark) Color.parseColor("#0B1B4D") else Color.WHITE
    val bg get() = if (dark) Color.parseColor("#0F1420") else Color.parseColor("#F3F5FA")
    val card get() = if (dark) Color.parseColor("#1A2133") else Color.WHITE
    val field get() = if (dark) Color.parseColor("#232C42") else Color.parseColor("#EAEEF8")
    val tonal get() = if (dark) Color.parseColor("#26324F") else Color.parseColor("#DDE6FF")
    val ink get() = if (dark) Color.parseColor("#EEF1FA") else Color.parseColor("#111827")
    val ok get() = if (dark) Color.parseColor("#5DD39E") else Color.parseColor("#168A4E")
    val bad get() = if (dark) Color.parseColor("#FF8A8A") else Color.parseColor("#C93A3A")
    val grey get() = if (dark) Color.parseColor("#9AA4BC") else Color.parseColor("#667085")
    val warn get() = if (dark) Color.parseColor("#FFC66B") else Color.parseColor("#B26A00")

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
    fun rounded(color: Int, r: Float = 28f) = GradientDrawable().apply { setColor(color); cornerRadius = r }
    fun tint(color: Int, a: Int) = Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))

    fun init(a: Activity) {
        dark = (a.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        a.window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        a.window.statusBarColor = bg
        a.window.navigationBarColor = bg
        var f = a.window.decorView.systemUiVisibility
        if (!dark) { f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR; if (android.os.Build.VERSION.SDK_INT >= 26) f = f or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR }
        a.window.decorView.systemUiVisibility = f
    }
    fun rtl(a: Activity) = init(a)

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, top: Int = 0, c: Context? = null) =
        LinearLayout.LayoutParams(w, h).apply { if (c != null) topMargin = dp(c, top) }

    fun text(c: Context, s: String, size: Float = 15f, bold: Boolean = false, color: Int = ink) =
        TextView(c).apply {
            text = s; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.START
        }

    fun title(c: Context, s: String) = text(c, s, 22f, true)
    fun label(c: Context, s: String) = text(c, s, 13f, true, grey).apply { setPadding(dp(c, 4), dp(c, 14), 0, dp(c, 4)) }

    /** Filled button. */
    fun button(c: Context, s: String, color: Int = primary, onClick: () -> Unit) = Button(c).apply {
        text = s; isAllCaps = false; textSize = 15f; setTypeface(typeface, Typeface.BOLD)
        val onC = if (color == primary) onPrimary else Color.WHITE
        setTextColor(onC)
        background = rounded(color, dp(c, 26).toFloat())
        stateListAnimator = null
        setOnClickListener { onClick() }
        layoutParams = lp(h = dp(c, 52), top = 10, c = c)
    }

    /** Tonal (soft) button. */
    fun tonal(c: Context, s: String, onClick: () -> Unit) = Button(c).apply {
        text = s; isAllCaps = false; textSize = 14f; setTypeface(typeface, Typeface.BOLD)
        setTextColor(primary); background = rounded(tonal, dp(c, 22).toFloat()); stateListAnimator = null
        setOnClickListener { onClick() }
        layoutParams = lp(h = dp(c, 46), top = 8, c = c)
    }

    fun chip(c: Context, s: String, color: Int) = TextView(c).apply {
        text = s; textSize = 12f; setTypeface(typeface, Typeface.BOLD); setTextColor(color)
        background = rounded(tint(color, 36), dp(c, 12).toFloat())
        setPadding(dp(c, 10), dp(c, 3), dp(c, 10), dp(c, 3))
    }

    fun cardView(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(card, dp(c, 20).toFloat())
        setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
        elevation = if (dark) 0f else dp(c, 2).toFloat()
    }

    fun input(c: Context, hint: String, password: Boolean = false, number: Boolean = false) = EditText(c).apply {
        this.hint = hint; setHintTextColor(grey); setTextColor(ink)
        setSingleLine()
        inputType = when {
            password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            number -> InputType.TYPE_CLASS_NUMBER
            else -> InputType.TYPE_CLASS_TEXT
        }
        background = rounded(field, dp(c, 16).toFloat())
        setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
        layoutParams = lp(top = 10, c = c)
    }

    fun avatar(c: Context, name: String, color: Int): View = TextView(c).apply {
        text = (name.trim().firstOrNull { it.isLetterOrDigit() } ?: '?').uppercaseChar().toString()
        textSize = 18f; setTypeface(typeface, Typeface.BOLD); setTextColor(color); gravity = Gravity.CENTER
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(tint(color, 40)) }
        layoutParams = LinearLayout.LayoutParams(dp(c, 44), dp(c, 44))
    }

    fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_LONG).show()
}
