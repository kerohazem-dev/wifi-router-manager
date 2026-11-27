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
    val dark = true
    val primary = Color.parseColor("#8E80FF")
    val primary2 = Color.parseColor("#4F7BFF")
    val onPrimary = Color.WHITE
    val bg = Color.parseColor("#0B0C18")
    val card = Color.parseColor("#151833")
    val stroke = Color.parseColor("#2C3160")
    val field = Color.parseColor("#10132B")
    val tonal = Color.parseColor("#232852")
    val ink = Color.parseColor("#F0F1FF")
    val ok = Color.parseColor("#3CD296")
    val bad = Color.parseColor("#FF6174")
    val grey = Color.parseColor("#9A9EC4")
    val warn = Color.parseColor("#FFC66B")

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
    fun rounded(color: Int, r: Float = 28f) = GradientDrawable().apply { setColor(color); cornerRadius = r }
    fun glass(c: Context, r: Int = 22, fill: Int = card) = GradientDrawable().apply { setColor(fill); cornerRadius = dp(c, r).toFloat(); setStroke(dp(c, 1), stroke) }
    fun gradient(c: Context, r: Int, vararg cols: Int) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, cols).apply { cornerRadius = dp(c, r).toFloat() }
    fun tint(color: Int, a: Int) = Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))

    fun init(a: Activity) {
        a.window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        a.window.statusBarColor = bg
        a.window.navigationBarColor = bg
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
        background = if (color == primary) gradient(c, 26, primary, primary2) else rounded(color, dp(c, 26).toFloat())
        stateListAnimator = null
        setOnClickListener { onClick() }
        layoutParams = lp(h = dp(c, 52), top = 10, c = c)
    }

    /** Tonal (soft) button. */
    fun tonal(c: Context, s: String, onClick: () -> Unit) = Button(c).apply {
        text = s; isAllCaps = false; textSize = 14f; setTypeface(typeface, Typeface.BOLD)
        setTextColor(primary); background = glass(c, 22, tonal); stateListAnimator = null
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
        background = glass(c, 22)
        setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
    }

    fun input(c: Context, hint: String, password: Boolean = false, number: Boolean = false) = EditText(c).apply {
        this.hint = hint; setHintTextColor(grey); setTextColor(ink)
        setSingleLine()
        inputType = when {
            password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            number -> InputType.TYPE_CLASS_NUMBER
            else -> InputType.TYPE_CLASS_TEXT
        }
        background = glass(c, 16, field)
        setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
        layoutParams = lp(top = 10, c = c)
    }

    fun avatar(c: Context, name: String, color: Int): View = TextView(c).apply {
        text = (name.trim().firstOrNull { it.isLetterOrDigit() } ?: '?').uppercaseChar().toString()
        textSize = 18f; setTypeface(typeface, Typeface.BOLD); setTextColor(color); gravity = Gravity.CENTER
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(tint(color, 40)) }
        layoutParams = LinearLayout.LayoutParams(dp(c, 44), dp(c, 44))
    }

    /** Pick a device-type emoji from the name (best effort). */
    fun deviceIcon(name: String): Pair<String, Int> {
        val n = name.lowercase()
        return when {
            Regex("tv|bravia|roku|firestick|chromecast|تلفزيون").containsMatchIn(n) -> "\uD83D\uDCFA" to Color.parseColor("#FF9F5A")
            Regex("laptop|desktop|pc|macbook|book|windows|dell|hp-|lenovo|لابتوب|كمبيوتر").containsMatchIn(n) -> "\uD83D\uDCBB" to Color.parseColor("#8E80FF")
            Regex("ipad|tab|تابلت").containsMatchIn(n) -> "\uD83D\uDCDF" to Color.parseColor("#2FD0C8")
            Regex("iphone|galaxy|redmi|xiaomi|oppo|vivo|huawei|android|phone|pixel|realme|samsung-sm|sm-|موبايل").containsMatchIn(n) -> "\uD83D\uDCF1" to Color.parseColor("#4F8BFF")
            Regex("ps4|ps5|xbox|playstation|nintendo").containsMatchIn(n) -> "\uD83C\uDFAE" to Color.parseColor("#E36BFF")
            else -> "\uD83C\uDF10" to Color.parseColor("#9A9EC4")
        }
    }

    fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_LONG).show()
}
