package com.mediaswitch.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.widget.TextView

class Palette(
    val name: String,
    val bg: Int,
    val surface: Int,
    val surface2: Int,
    val text: Int,
    val sub: Int,
    val accent: Int,
    val danger: Int
)

private fun pc(s: String): Int = Color.parseColor(s)

val PALETTES: List<Palette> = listOf(
    Palette("Полночь", pc("#0F1226"), pc("#1B1F3B"), pc("#2A3058"), pc("#F2F3FA"), pc("#9AA0C8"), pc("#FF9F1C"), pc("#FF5A5F")),
    Palette("AMOLED", pc("#000000"), pc("#0E0E10"), pc("#1C1C21"), pc("#FFFFFF"), pc("#8E8E99"), pc("#00E5FF"), pc("#FF5252")),
    Palette("Светлая", pc("#F3F4F8"), pc("#FFFFFF"), pc("#E1E4EE"), pc("#14172B"), pc("#5B6078"), pc("#2962FF"), pc("#D32F2F")),
    Palette("Лес", pc("#0B1A12"), pc("#13281C"), pc("#1F3D2B"), pc("#E8F5EC"), pc("#8FB59D"), pc("#9CCC3B"), pc("#FF6B5A")),
    Palette("Закат", pc("#1A0F24"), pc("#2A1838"), pc("#3E2556"), pc("#FBEFFF"), pc("#B79BCB"), pc("#FF5C93"), pc("#FF7A59")),
    Palette("Графит", pc("#1B1D20"), pc("#26292E"), pc("#34383F"), pc("#ECEFF4"), pc("#9BA3AF"), pc("#26C6B0"), pc("#FF6E6E"))
)

class Ui(val c: Context, val p: Palette, val acc: Int, val scale: Float, val rad: Int) {

    val onAcc: Int
        get() {
            val r = Color.red(acc)
            val g = Color.green(acc)
            val b = Color.blue(acc)
            return if (0.299 * r + 0.587 * g + 0.114 * b > 150.0) Color.BLACK else Color.WHITE
        }

    fun dp(v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun shape(fill: Int, stroke: Int = 0, sw: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(fill)
        g.cornerRadius = dp(rad).toFloat()
        if (sw > 0) g.setStroke(sw, stroke)
        return g
    }

    fun focusBg(fill: Int): StateListDrawable {
        val ring = if (fill == acc) p.text else acc
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_focused), shape(fill, ring, dp(3)))
        s.addState(intArrayOf(android.R.attr.state_pressed), shape(p.surface2, ring, dp(2)))
        s.addState(intArrayOf(), shape(fill))
        return s
    }

    fun text(t: String, size: Float, color: Int, bold: Boolean): TextView {
        val v = TextView(c)
        v.text = t
        v.textSize = size * scale
        v.setTextColor(color)
        if (bold) v.setTypeface(v.typeface, Typeface.BOLD)
        return v
    }

    fun btn(t: String, primary: Boolean, click: () -> Unit): TextView {
        val v = text(t, 15f, if (primary) onAcc else p.text, true)
        v.gravity = Gravity.CENTER
        v.setPadding(dp(14), dp(10), dp(14), dp(10))
        v.isFocusable = true
        v.isClickable = true
        v.background = focusBg(if (primary) acc else p.surface2)
        v.setOnClickListener { click() }
        return v
    }
}
