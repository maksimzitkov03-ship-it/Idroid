package com.idroid.launcher

import android.content.Context
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Drawable
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.LinearLayout

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

fun roundRect(color: Int, radiusPx: Int): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusPx.toFloat()
    }

fun View.clipRatio(ratio: Float) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, view.width * ratio)
        }
    }
    clipToOutline = true
}

fun View.clipPx(radiusPx: Int) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radiusPx.toFloat())
        }
    }
    clipToOutline = true
}

data class AppItem(
    val label: String,
    val pkg: String,
    val icon: Drawable,
    val intent: Intent,
    val isSettings: Boolean = false
)

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("idroid", Context.MODE_PRIVATE)

    var cols: Int
        get() = p.getInt("cols", 4)
        set(v) { p.edit().putInt("cols", v).apply() }

    var iconDp: Int
        get() = p.getInt("iconDp", 58)
        set(v) { p.edit().putInt("iconDp", v).apply() }

    var labels: Boolean
        get() = p.getBoolean("labels", true)
        set(v) { p.edit().putBoolean("labels", v).apply() }

    var round: Boolean
        get() = p.getBoolean("round", false)
        set(v) { p.edit().putBoolean("round", v).apply() }

    fun signature(): String = "$cols-$iconDp-$labels-$round"
}
