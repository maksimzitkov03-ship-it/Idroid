package com.idroid.launcher

import android.app.Activity
import android.app.ActivityOptions
import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.viewpager.widget.PagerAdapter
import androidx.viewpager.widget.ViewPager

class PageAdapter(private val pages: List<View>) : PagerAdapter() {
    override fun getCount(): Int = pages.size
    override fun isViewFromObject(view: View, obj: Any): Boolean = view === obj
    override fun instantiateItem(container: ViewGroup, position: Int): Any {
        container.addView(pages[position])
        return pages[position]
    }
    override fun destroyItem(container: ViewGroup, position: Int, obj: Any) {
        container.removeView(obj as View)
    }
}

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var root: FrameLayout
    private lateinit var home: FrameLayout
    private lateinit var detector: GestureDetector

    private var apps: List<AppItem> = emptyList()
    private var dockApps: List<AppItem> = emptyList()
    private var sig = ""
    private var dirty = true
    private var loading = false
    private var resumed = false
    private var overlay: View? = null
    private var pager: ViewPager? = null
    private var topInset = 0
    private var bottomInset = 0
    private var torchOn = false

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            dirty = true
            if (resumed) refresh()
        }
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 28) {
            val wlp = window.attributes
            wlp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = wlp
        }
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false

        root = FrameLayout(this)
        home = FrameLayout(this)
        root.addView(home, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)
        hideBars()

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())
            val cut = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val top = maxOf(bars.top, cut.top)
            val changed = top != topInset
            topInset = top
            bottomInset = 0
            home.setPadding(maxOf(bars.left, cut.left), 0, maxOf(bars.right, cut.right), 0)
            if (changed && apps.isNotEmpty()) build()
            insets
        }

        detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null || overlay != null) return false
                val dy = e2.y - e1.y
                val dx = e2.x - e1.x
                if (dy > dp(100) && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                    if (onLibraryPage()) return false
                    if (e1.y < root.height * 0.25f) {
                        if (e1.x > root.width * 0.6f) showControlCenter() else showNotifications()
                    } else {
                        showSearch()
                    }
                    return true
                }
                return false
            }
        })

        val f = IntentFilter()
        f.addAction(Intent.ACTION_PACKAGE_ADDED)
        f.addAction(Intent.ACTION_PACKAGE_REMOVED)
        f.addAction(Intent.ACTION_PACKAGE_CHANGED)
        f.addDataScheme("package")
        ContextCompat.registerReceiver(this, pkgReceiver, f, ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (dirty || prefs.signature() != sig) refresh()
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onDestroy() {
        try { unregisterReceiver(pkgReceiver) } catch (e: Exception) { }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        closeOverlay()
        pager?.currentItem = 0
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        detector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    @Deprecated("launcher stays open")
    override fun onBackPressed() {
        if (overlay != null) {
            closeOverlay()
        } else {
            pager?.currentItem = 0
        }
    }

    private fun onLibraryPage(): Boolean {
        val p = pager ?: return false
        val a = p.adapter ?: return false
        return p.currentItem == a.count - 1
    }

    // ---------------------------------------------------------------- data

    private fun refresh() {
        if (loading) return
        loading = true
        dirty = false
        sig = prefs.signature()
        Thread {
            val r = try { loadApps() } catch (e: Exception) { null }
            runOnUiThread {
                loading = false
                if (r != null) {
                    apps = r.first
                    dockApps = r.second
                    build()
                }
                if (dirty) refresh()
            }
        }.start()
    }

    private fun loadApps(): Pair<List<AppItem>, List<AppItem>> {
        val pm = packageManager
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val all = pm.queryIntentActivities(q, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { ri ->
                val i = Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName(ri.activityInfo.packageName, ri.activityInfo.name))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                AppItem(ri.loadLabel(pm).toString(), ri.activityInfo.packageName, ri.loadIcon(pm), i)
            }
            .sortedBy { it.label.lowercase() }

        val dockIntents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        )
        val dock = dockIntents.mapNotNull { di ->
            val pkg = pm.resolveActivity(di, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            all.firstOrNull { it.pkg == pkg }
        }.distinctBy { it.pkg }
        return Pair(all, dock)
    }

    private fun settingsItem(): AppItem =
        AppItem("Настройки", packageName, gearIcon(), Intent(this, SettingsActivity::class.java), true)

    private fun gearIcon(): Drawable {
        val s = 192
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.parseColor("#8E8E93"))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.WHITE
        p.textSize = 130f
        p.textAlign = Paint.Align.CENTER
        val y = s / 2f - (p.descent() + p.ascent()) / 2f
        c.drawText("\u2699", s / 2f, y, p)
        return BitmapDrawable(resources, bmp)
    }

    // ---------------------------------------------------------------- home screen

    private fun build() {
        home.removeAllViews()

        val cols = prefs.cols
        val iconPx = dp(prefs.iconDp)
        val dm = resources.displayMetrics
        val dockH = iconPx + dp(36)
        val avail = dm.heightPixels - topInset - bottomInset - dockH - dp(40)
        val cellH = iconPx + dp(if (prefs.labels) 30 else 14)
        val rows = (avail / cellH).coerceIn(3, 8)

        val dockPk = dockApps.map { it.pkg }.toSet()
        val gridApps = listOf(settingsItem()) + apps.filter { it.pkg !in dockPk }
        val cap0 = cols * (rows - 2)
        val capN = cols * rows

        val pages = mutableListOf<View>()
        pages.add(gridPage(gridApps.take(cap0), rows, true))
        var rest = gridApps.drop(cap0)
        while (rest.isNotEmpty()) {
            pages.add(gridPage(rest.take(capN), rows, false))
            rest = rest.drop(capN)
        }
        pages.add(libraryPage())

        val vp = ViewPager(this)
        vp.adapter = PageAdapter(pages)
        pager = vp

        val dots = LinearLayout(this)
        dots.gravity = Gravity.CENTER
        for (i in 0 until pages.size) {
            val d = View(this)
            val l = lp(dp(8), dp(8))
            l.setMargins(dp(4), 0, dp(4), 0)
            dots.addView(d, l)
        }
        fun updateDots(sel: Int) {
            for (i in 0 until dots.childCount) {
                dots.getChildAt(i).background =
                    roundRect(if (i == sel) Color.WHITE else 0x66FFFFFF, dp(4))
            }
        }
        updateDots(0)
        vp.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
            override fun onPageSelected(position: Int) {
                updateDots(position)
            }
        })

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(
            StatusBarView(this, { showNotifications() }, { showControlCenter() }),
            lp(MATCH, maxOf(topInset, dp(36)))
        )
        col.addView(vp, lp(MATCH, 0, 1f))
        val dl = lp(MATCH, WRAP)
        dl.bottomMargin = dp(10)
        col.addView(dots, dl)

        if (dockApps.isNotEmpty()) {
            val dock = LinearLayout(this)
            dock.orientation = LinearLayout.HORIZONTAL
            dock.gravity = Gravity.CENTER
            dock.background = roundRect(0x4DFFFFFF, dp(30))
            dock.setPadding(dp(10), dp(12), dp(10), dp(12))
            dockApps.take(4).forEach { dock.addView(cell(it, false), lp(0, WRAP, 1f)) }
            val kl = lp(MATCH, WRAP)
            kl.setMargins(dp(12), 0, dp(12), dp(16))
            col.addView(dock, kl)
        }

        home.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun gridPage(items: List<AppItem>, rows: Int, withWidget: Boolean): View {
        val cols = prefs.cols
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(8), dp(8), dp(8), 0)
        if (withWidget) {
            val wl = lp(MATCH, 0, 2f)
            wl.setMargins(dp(8), dp(8), dp(8), dp(8))
            col.addView(widget(), wl)
        }
        val r = if (withWidget) rows - 2 else rows
        var idx = 0
        for (rowIndex in 0 until r) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (c in 0 until cols) {
                val item = items.getOrNull(idx)
                idx++
                row.addView(if (item != null) cell(item, prefs.labels) else View(this), lp(0, MATCH, 1f))
            }
            col.addView(row, lp(MATCH, 0, 1f))
        }
        return col
    }

    private fun widget(): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER
        card.background = roundRect(0x33FFFFFF, dp(24))

        val time = TextClock(this)
        time.format24Hour = "HH:mm"
        time.format12Hour = "HH:mm"
        time.textSize = 54f
        time.setTextColor(Color.WHITE)
        time.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        time.setShadowLayer(6f, 0f, 2f, 0x66000000)
        card.addView(time, lp(WRAP, WRAP))

        val date = TextClock(this)
        date.format24Hour = "EEEE, d MMMM"
        date.format12Hour = "EEEE, d MMMM"
        date.textSize = 16f
        date.setTextColor(Color.WHITE)
        date.setShadowLayer(4f, 0f, 1f, 0x66000000)
        card.addView(date, lp(WRAP, WRAP))
        return card
    }

    private fun libraryPage(): View {
        val cols = prefs.cols
        val sv = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(8), dp(12), dp(8), dp(24))

        val title = TextView(this)
        title.text = "Библиотека приложений"
        title.textSize = 24f
        title.setTypeface(null, Typeface.BOLD)
        title.setTextColor(Color.WHITE)
        title.setShadowLayer(6f, 0f, 2f, 0x66000000)
        title.setPadding(dp(8), 0, dp(8), dp(12))
        col.addView(title, lp(MATCH, WRAP))

        val search = TextView(this)
        search.text = "\uD83D\uDD0D  Поиск"
        search.textSize = 16f
        search.setTextColor(Color.WHITE)
        search.background = roundRect(0x33FFFFFF, dp(14))
        search.setPadding(dp(14), dp(12), dp(14), dp(12))
        search.setOnClickListener { showSearch() }
        val sl = lp(MATCH, WRAP)
        sl.setMargins(dp(8), 0, dp(8), dp(16))
        col.addView(search, sl)

        for (chunk in apps.chunked(cols)) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (i in 0 until cols) {
                val item = chunk.getOrNull(i)
                row.addView(if (item != null) cell(item, true) else View(this), lp(0, WRAP, 1f))
            }
            val rl = lp(MATCH, WRAP)
            rl.bottomMargin = dp(12)
            col.addView(row, rl)
        }
        sv.addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        return sv
    }

    // ---------------------------------------------------------------- icons

    private fun styledIcon(item: AppItem, sizePx: Int): ImageView {
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.FIT_XY
        val d: Drawable = item.icon.constantState?.newDrawable(resources)?.mutate() ?: item.icon
        if (d is AdaptiveIconDrawable) {
            val layers = listOfNotNull(d.background, d.foreground).toTypedArray()
            val ld = LayerDrawable(layers)
            val inset = -(sizePx * 0.25f).toInt()
            for (k in layers.indices) ld.setLayerInset(k, inset, inset, inset, inset)
            iv.setImageDrawable(ld)
        } else if (item.isSettings) {
            iv.setImageDrawable(d)
        } else {
            iv.setImageDrawable(d)
            iv.background = roundRect(Color.WHITE, 0)
            val pad = dp(6)
            iv.setPadding(pad, pad, pad, pad)
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
        }
        iv.clipRatio(if (prefs.round) 0.5f else 0.225f)
        iv.elevation = dp(2).toFloat()
        return iv
    }

    private fun cell(item: AppItem, labels: Boolean): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        val size = dp(prefs.iconDp)
        box.addView(styledIcon(item, size), lp(size, size))
        if (labels) {
            val tv = TextView(this)
            tv.text = item.label
            tv.textSize = 11f
            tv.setTextColor(Color.WHITE)
            tv.maxLines = 1
            tv.ellipsize = TextUtils.TruncateAt.END
            tv.gravity = Gravity.CENTER
            tv.setShadowLayer(4f, 0f, 1f, 0x99000000.toInt())
            val l = lp(MATCH, WRAP)
            l.topMargin = dp(4)
            box.addView(tv, l)
        }
        box.isClickable = true
        box.setOnClickListener { launch(item, box) }
        if (!item.isSettings) {
            box.setOnLongClickListener {
                showItemMenu(box, item)
                true
            }
        }
        return box
    }

    private fun launch(item: AppItem, from: View? = null) {
        try {
            val opts = if (from != null && from.width > 0) {
                ActivityOptions.makeScaleUpAnimation(from, 0, 0, from.width, from.height)
            } else null
            startActivity(item.intent, opts?.toBundle())
        } catch (e: Exception) {
            Toast.makeText(this, "Не удалось открыть", Toast.LENGTH_SHORT).show()
        }
        closeOverlay()
    }

    private fun showItemMenu(anchor: View, item: AppItem) {
        val pm = PopupMenu(this, anchor)
        pm.menu.add(0, 1, 0, "Сведения о приложении")
        pm.menu.add(0, 2, 1, "Удалить приложение")
        pm.setOnMenuItemClickListener { m ->
            try {
                if (m.itemId == 1) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${item.pkg}")))
                } else {
                    startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${item.pkg}")))
                }
            } catch (e: Exception) { }
            true
        }
        pm.show()
    }

    // ---------------------------------------------------------------- overlays

    private fun closeOverlay() {
        overlay?.let { root.removeView(it) }
        overlay = null
        NotifService.listener = null
        setBlur(false)
        try {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(root.windowToken, 0)
        } catch (e: Exception) { }
    }


    // ---------------------------------------------------------------- bars, blur, notifications

    private fun hideBars() {
        val ic = WindowCompat.getInsetsController(window, window.decorView)
        ic.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ic.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun setBlur(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                window.setBackgroundBlurRadius(if (on) 90 else 0)
            } catch (e: Exception) { }
        }
    }

    private fun showNotifications() {
        if (overlay != null) return
        setBlur(true)
        val v = FrameLayout(this)
        v.setBackgroundColor(0x80000000.toInt())
        v.setOnClickListener { closeOverlay() }

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), topInset + dp(24), dp(16), dp(16))

        val time = TextClock(this)
        time.format24Hour = "HH:mm"
        time.format12Hour = "HH:mm"
        time.textSize = 64f
        time.gravity = Gravity.CENTER
        time.setTextColor(Color.WHITE)
        time.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        col.addView(time, lp(MATCH, WRAP))

        val date = TextClock(this)
        date.format24Hour = "EEEE, d MMMM"
        date.format12Hour = "EEEE, d MMMM"
        date.textSize = 18f
        date.gravity = Gravity.CENTER
        date.setTextColor(Color.WHITE)
        col.addView(date, lp(MATCH, WRAP))

        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        val sv = ScrollView(this)
        sv.addView(list, ViewGroup.LayoutParams(MATCH, WRAP))
        val sl = lp(MATCH, 0, 1f)
        sl.topMargin = dp(20)
        col.addView(sv, sl)

        v.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        overlay = v
        fillNotifications(list)
        NotifService.listener = {
            runOnUiThread { if (overlay === v) fillNotifications(list) }
        }
    }

    private fun fillNotifications(list: LinearLayout) {
        list.removeAllViews()
        val svc = NotifService.instance
        if (svc == null) {
            val b = TextView(this)
            b.text = "Чтобы здесь были уведомления, нужно разрешить доступ.\nНажмите, чтобы открыть настройки."
            b.textSize = 15f
            b.setTextColor(Color.WHITE)
            b.gravity = Gravity.CENTER
            b.background = roundRect(0x55222222, dp(20))
            b.setPadding(dp(16), dp(18), dp(16), dp(18))
            b.setOnClickListener {
                closeOverlay()
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (e: Exception) { }
            }
            list.addView(b, lp(MATCH, WRAP))
            return
        }
        val items = try { svc.activeNotifications.toList() } catch (e: Exception) { emptyList() }
        val shown = items
            .filter { (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 && it.packageName != packageName }
            .sortedByDescending { it.postTime }
        if (shown.isEmpty()) {
            val t = TextView(this)
            t.text = "Нет уведомлений"
            t.textSize = 16f
            t.setTextColor(0xB3FFFFFF.toInt())
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(40), 0, 0)
            list.addView(t, lp(MATCH, WRAP))
            return
        }
        for (sbn in shown) {
            val l = lp(MATCH, WRAP)
            l.bottomMargin = dp(8)
            list.addView(notifCard(sbn), l)
        }
        val clear = TextView(this)
        clear.text = "Очистить всё"
        clear.textSize = 15f
        clear.setTextColor(Color.WHITE)
        clear.gravity = Gravity.CENTER
        clear.background = roundRect(0x55222222, dp(20))
        clear.setPadding(dp(16), dp(12), dp(16), dp(12))
        clear.setOnClickListener {
            try { svc.cancelAllNotifications() } catch (e: Exception) { }
        }
        val cl = lp(MATCH, WRAP)
        cl.topMargin = dp(8)
        list.addView(clear, cl)
    }

    private fun notifCard(sbn: StatusBarNotification): View {
        val n = sbn.notification
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val pm = packageManager
        val appName = try {
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: Exception) { sbn.packageName }
        val icon: Drawable = try {
            pm.getApplicationIcon(sbn.packageName)
        } catch (e: Exception) { ColorDrawable(Color.GRAY) }

        val card = LinearLayout(this)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.background = roundRect(0x55222222, dp(20))
        card.setPadding(dp(14), dp(12), dp(14), dp(12))
        val s = dp(40)
        card.addView(styledIcon(AppItem(appName, sbn.packageName, icon, Intent()), s), lp(s, s))

        val tcol = LinearLayout(this)
        tcol.orientation = LinearLayout.VERTICAL
        val a = TextView(this)
        a.text = appName.uppercase()
        a.textSize = 11f
        a.setTextColor(0xB3FFFFFF.toInt())
        a.maxLines = 1
        tcol.addView(a)
        val t1 = TextView(this)
        t1.text = title
        t1.textSize = 15f
        t1.setTypeface(null, Typeface.BOLD)
        t1.setTextColor(Color.WHITE)
        t1.maxLines = 1
        t1.ellipsize = TextUtils.TruncateAt.END
        tcol.addView(t1)
        val t2 = TextView(this)
        t2.text = text
        t2.textSize = 14f
        t2.setTextColor(0xE6FFFFFF.toInt())
        t2.maxLines = 2
        t2.ellipsize = TextUtils.TruncateAt.END
        tcol.addView(t2)
        val tl = lp(0, WRAP, 1f)
        tl.marginStart = dp(12)
        card.addView(tcol, tl)

        card.setOnClickListener {
            try { n.contentIntent?.send() } catch (e: Exception) { }
            closeOverlay()
        }
        card.setOnLongClickListener {
            NotifService.instance?.cancelNotification(sbn.key)
            true
        }
        return card
    }

    private fun showSearch() {
        if (overlay != null) return
        val v = FrameLayout(this)
        setBlur(true)
        v.setBackgroundColor(0x99000000.toInt())
        v.isClickable = true

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), topInset + dp(16), dp(16), dp(16))

        val et = EditText(this)
        et.hint = "Поиск"
        et.setHintTextColor(0x99FFFFFF.toInt())
        et.setTextColor(Color.WHITE)
        et.background = roundRect(0x33FFFFFF, dp(14))
        et.setPadding(dp(14), dp(12), dp(14), dp(12))
        et.isSingleLine = true
        col.addView(et, lp(MATCH, WRAP))

        val results = LinearLayout(this)
        results.orientation = LinearLayout.VERTICAL
        val sv = ScrollView(this)
        sv.addView(results, ViewGroup.LayoutParams(MATCH, WRAP))
        val sl = lp(MATCH, 0, 1f)
        sl.topMargin = dp(12)
        col.addView(sv, sl)

        val searchable = listOf(settingsItem()) + apps
        et.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim() ?: ""
                results.removeAllViews()
                if (q.isNotEmpty()) {
                    searchable.filter { it.label.contains(q, ignoreCase = true) }
                        .take(12)
                        .forEach { results.addView(resultRow(it)) }
                }
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        v.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        overlay = v
        et.requestFocus()
        et.postDelayed({
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
        }, 150)
    }

    private fun resultRow(item: AppItem): View {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(0, dp(8), 0, dp(8))
        val s = dp(44)
        r.addView(styledIcon(item, s), lp(s, s))
        val t = TextView(this)
        t.text = item.label
        t.textSize = 17f
        t.setTextColor(Color.WHITE)
        val l = lp(WRAP, WRAP)
        l.marginStart = dp(14)
        r.addView(t, l)
        r.setOnClickListener { launch(item, r) }
        return r
    }

    // ---------------------------------------------------------------- control center

    private fun openSys(action: String) {
        closeOverlay()
        try {
            startActivity(Intent(action))
        } catch (e: Exception) {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (e2: Exception) { }
        }
    }

    private fun openIntent(i: Intent) {
        closeOverlay()
        try {
            startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(this, "Не удалось открыть", Toast.LENGTH_SHORT).show()
        }
    }

    private fun ccBtn(emoji: String, label: String, on: Boolean, action: (TextView) -> Unit): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        val c = TextView(this)
        c.text = emoji
        c.textSize = 24f
        c.gravity = Gravity.CENTER
        c.background = roundRect(if (on) Color.WHITE else 0x55FFFFFF, dp(32))
        box.addView(c, lp(dp(64), dp(64)))
        val t = TextView(this)
        t.text = label
        t.textSize = 11f
        t.setTextColor(Color.WHITE)
        t.gravity = Gravity.CENTER
        val l = lp(WRAP, WRAP)
        l.topMargin = dp(6)
        box.addView(t, l)
        box.setOnClickListener { action(c) }
        return box
    }

    private fun toggleTorch(c: TextView) {
        try {
            val cm = getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
            c.background = roundRect(if (torchOn) Color.WHITE else 0x55FFFFFF, dp(32))
        } catch (e: Exception) {
            Toast.makeText(this, "Фонарик недоступен", Toast.LENGTH_SHORT).show()
        }
    }

    private fun sliderCard(emoji: String, progress: Int, onStart: () -> Unit, onChange: (Int) -> Unit): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.background = roundRect(0x33FFFFFF, dp(24))
        card.setPadding(dp(18), dp(14), dp(18), dp(14))
        val e = TextView(this)
        e.text = emoji
        e.textSize = 22f
        card.addView(e, lp(WRAP, WRAP))
        val sb = SeekBar(this)
        sb.max = 100
        sb.progress = progress
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) onChange(p)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) { onStart() }
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        val sl = lp(0, WRAP, 1f)
        sl.marginStart = dp(12)
        card.addView(sb, sl)
        return card
    }

    private fun showControlCenter() {
        if (overlay != null) return
        val v = FrameLayout(this)
        setBlur(true)
        v.setBackgroundColor(0x80000000.toInt())
        v.setOnClickListener { closeOverlay() }

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), topInset + dp(24), dp(16), dp(16))

        fun card(): LinearLayout {
            val c = LinearLayout(this)
            c.orientation = LinearLayout.HORIZONTAL
            c.background = roundRect(0x33FFFFFF, dp(24))
            c.setPadding(dp(8), dp(16), dp(8), dp(16))
            return c
        }
        fun gap(): LinearLayout.LayoutParams {
            val l = lp(MATCH, WRAP)
            l.bottomMargin = dp(12)
            return l
        }

        val conn = card()
        val connBtns = listOf(
            ccBtn("\uD83D\uDCF6", "Wi-Fi", false) {
                closeOverlay()
                try {
                    startActivity(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                } catch (e: Exception) { openSys(Settings.ACTION_WIFI_SETTINGS) }
            },
            ccBtn("\uD83D\uDD37", "Bluetooth", false) { openSys(Settings.ACTION_BLUETOOTH_SETTINGS) },
            ccBtn("\uD83D\uDCE1", "Сеть", false) { openSys(Settings.ACTION_DATA_ROAMING_SETTINGS) },
            ccBtn("\u2708\uFE0F", "Авиарежим", false) { openSys(Settings.ACTION_AIRPLANE_MODE_SETTINGS) }
        )
        connBtns.forEach { conn.addView(it, lp(0, WRAP, 1f)) }
        col.addView(conn, gap())

        val tools = card()
        val toolBtns = listOf(
            ccBtn("\uD83D\uDD26", "Фонарик", torchOn) { toggleTorch(it) },
            ccBtn("\uD83D\uDCF7", "Камера", false) { openIntent(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) },
            ccBtn("\uD83E\uDDEE", "Калькулятор", false) {
                openIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
            },
            ccBtn("\u23F1\uFE0F", "Таймер", false) { openIntent(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
        )
        toolBtns.forEach { tools.addView(it, lp(0, WRAP, 1f)) }
        col.addView(tools, gap())

        val cur = try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) * 100 / 255
        } catch (e: Exception) { 50 }
        col.addView(
            sliderCard("\u2600\uFE0F", cur,
                {
                    if (!Settings.System.canWrite(this)) {
                        closeOverlay()
                        try {
                            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
                        } catch (e: Exception) { }
                    }
                },
                { p ->
                    if (Settings.System.canWrite(this)) {
                        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS,
                            (p * 255 / 100).coerceAtLeast(5))
                    }
                }),
            gap()
        )

        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / maxVol
        col.addView(
            sliderCard("\uD83D\uDD0A", curVol, {}, { p ->
                am.setStreamVolume(AudioManager.STREAM_MUSIC, p * maxVol / 100, 0)
            }),
            gap()
        )

        v.addView(col, FrameLayout.LayoutParams(MATCH, WRAP))
        root.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        overlay = v
    }
}
