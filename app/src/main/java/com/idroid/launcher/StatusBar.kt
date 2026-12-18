package com.idroid.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.core.content.ContextCompat

class SignalView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        p.color = Color.WHITE
        val w = width.toFloat()
        val h = height.toFloat()
        val bw = w / 6.25f
        for (i in 0 until 4) {
            val bh = h * (0.35f + 0.65f * i / 3f)
            val x = i * bw * 1.75f
            canvas.drawRoundRect(x, h - bh, x + bw, h, bw / 3f, bw / 3f, p)
        }
    }
}

class WifiView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h * 0.95f
        p.color = Color.WHITE
        p.style = Paint.Style.STROKE
        p.strokeWidth = h * 0.16f
        p.strokeCap = Paint.Cap.ROUND
        for (r in floatArrayOf(h * 0.3f, h * 0.62f, h * 0.9f)) {
            canvas.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), 225f, 90f, false, p)
        }
        p.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy - h * 0.02f, h * 0.1f, p)
    }
}

class BatteryView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    var level: Int = 100
        set(v) {
            field = v
            invalidate()
        }
    var charging: Boolean = false
        set(v) {
            field = v
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val tip = w * 0.08f
        val body = RectF(1f, 1f, w - tip - 2f, h - 1f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = 0x80FFFFFF.toInt()
        canvas.drawRoundRect(body, h * 0.3f, h * 0.3f, p)
        p.style = Paint.Style.FILL
        canvas.drawRoundRect(w - tip - 1f, h * 0.35f, w - 1f, h * 0.65f, 2f, 2f, p)
        val inner = RectF(
            body.left + 3f, body.top + 3f,
            body.left + 3f + (body.width() - 6f) * level.coerceIn(0, 100) / 100f,
            body.bottom - 3f
        )
        p.color = when {
            charging -> Color.parseColor("#34C759")
            level <= 20 -> Color.parseColor("#FF3B30")
            else -> Color.WHITE
        }
        canvas.drawRoundRect(inner, h * 0.2f, h * 0.2f, p)
    }
}

/** Верхняя панель в стиле iPhone: время слева, сигнал / Wi-Fi / батарея справа. */
class StatusBarView(ctx: Context, onLeft: () -> Unit, onRight: () -> Unit) : LinearLayout(ctx) {

    private val wifi = WifiView(ctx)
    private val signal = SignalView(ctx)
    private val battery = BatteryView(ctx)
    private val pct = TextView(ctx)
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val battReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i != null) applyBattery(i)
        }
    }

    private val netCb = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            post { updateNet() }
        }
        override fun onLost(network: Network) {
            post { updateNet() }
        }
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL

        val left = LinearLayout(ctx)
        left.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        left.setPadding(ctx.dp(28), 0, 0, 0)
        val time = TextClock(ctx)
        time.format24Hour = "HH:mm"
        time.format12Hour = "HH:mm"
        time.textSize = 16f
        time.setTextColor(Color.WHITE)
        time.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        left.addView(time, LayoutParams(WRAP, WRAP))
        left.setOnClickListener { onLeft() }
        addView(left, LayoutParams(0, MATCH, 1f))

        // место под вырез камеры
        addView(View(ctx), LayoutParams(ctx.dp(110), MATCH))

        val right = LinearLayout(ctx)
        right.gravity = Gravity.CENTER_VERTICAL or Gravity.END
        right.setPadding(0, 0, ctx.dp(24), 0)

        fun add(v: View, w: Int, h: Int, gap: Int) {
            val l = LayoutParams(ctx.dp(w), ctx.dp(h))
            l.marginStart = ctx.dp(gap)
            right.addView(v, l)
        }
        add(signal, 18, 11, 0)
        add(wifi, 16, 12, 6)
        pct.textSize = 13f
        pct.setTextColor(Color.WHITE)
        pct.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val pl = LayoutParams(WRAP, WRAP)
        pl.marginStart = ctx.dp(8)
        right.addView(pct, pl)
        add(battery, 26, 12, 3)
        right.setOnClickListener { onRight() }
        addView(right, LayoutParams(0, MATCH, 1f))
    }

    private fun applyBattery(i: Intent) {
        val lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val pc = lvl * 100 / scale
        pct.text = pc.toString()
        battery.level = pc
        battery.charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun updateNet() {
        var w = false
        var c = false
        try {
            for (n in cm.allNetworks) {
                val cap = cm.getNetworkCapabilities(n) ?: continue
                if (cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) w = true
                if (cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) c = true
            }
        } catch (e: Exception) { }
        wifi.visibility = if (w) View.VISIBLE else View.GONE
        signal.visibility = if (c) View.VISIBLE else View.GONE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        try {
            val sticky = ContextCompat.registerReceiver(
                context, battReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            if (sticky != null) applyBattery(sticky)
        } catch (e: Exception) { }
        try { cm.registerDefaultNetworkCallback(netCb) } catch (e: Exception) { }
        updateNet()
    }

    override fun onDetachedFromWindow() {
        try { context.unregisterReceiver(battReceiver) } catch (e: Exception) { }
        try { cm.unregisterNetworkCallback(netCb) } catch (e: Exception) { }
        super.onDetachedFromWindow()
    }
}
