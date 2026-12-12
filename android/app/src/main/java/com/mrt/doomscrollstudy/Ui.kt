package com.mrt.doomscrollstudy

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Small helpers so the app needs no layout XML or extra libraries. */
object Ui {
    const val BG = 0xFF0D3B45.toInt()
    const val PANEL = 0xFF134E5A.toInt()
    const val P2 = 0xFF1B6371.toInt()
    const val INK = 0xFFF4FBF9.toInt()
    const val MUTE = 0xFFA7D3CD.toInt()
    const val SEA = 0xFF7AD3C4.toInt()
    const val CORAL = 0xFFFF6B4A.toInt()
    const val SUN = 0xFFFFD166.toInt()
    const val RIGHT = 0xFF1D6E66.toInt()
    const val WRONG = 0xFF6A3A33.toInt()
    const val DEEP = 0xFF0F4652.toInt()

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun round(c: Context, fill: Int, radius: Int, stroke: Int = 0, strokeW: Int = 0) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(c, radius).toFloat()
        if (strokeW > 0) setStroke(dp(c, strokeW), stroke)
    }

    fun text(c: Context, s: CharSequence, size: Float = 16f, bold: Boolean = false, color: Int = INK) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(c, 4), 0, dp(c, 4))
    }

    fun button(c: Context, label: String, primary: Boolean = false, onClick: () -> Unit) = TextView(c).apply {
        text = label; textSize = 17f; setTextColor(if (primary) 0xFFFFFFFF.toInt() else INK)
        setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
        minHeight = dp(c, 50); setPadding(dp(c, 20), dp(c, 10), dp(c, 20), dp(c, 10))
        background = round(c, if (primary) CORAL else P2, 16)
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

    fun choice(c: Context, label: String, onClick: () -> Unit) = TextView(c).apply {
        text = label; textSize = 16f; setTextColor(INK)
        minHeight = dp(c, 52); setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12))
        background = round(c, DEEP, 14, P2, 2)
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

    fun card(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = round(c, PANEL, 18)
        setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
    }

    fun num(c: Context, v: Int) = EditText(c).apply {
        setText(v.toString()); inputType = InputType.TYPE_CLASS_NUMBER; setTextColor(INK)
        textSize = 16f; minWidth = dp(c, 64); gravity = Gravity.CENTER
    }

    fun lp(c: Context, top: Int = 10) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(c, top) }

    fun row(c: Context, vararg views: View) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        views.forEachIndexed { i, v ->
            addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { if (i > 0) leftMargin = dp(c, 8) })
        }
    }
}
