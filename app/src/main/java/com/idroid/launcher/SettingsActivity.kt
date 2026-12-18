package com.idroid.launcher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** Экран «Настройки» в стиле iOS: список групп со скруглёнными карточками. */
class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private var page = "main"

    private val bg = Color.parseColor("#F2F2F7")
    private val blue = Color.parseColor("#007AFF")
    private val gray = Color.parseColor("#8E8E93")
    private val sep = Color.parseColor("#E5E5EA")

    private val cRed = Color.parseColor("#FF9500")
    private val cBlue = Color.parseColor("#007AFF")
    private val cGreen = Color.parseColor("#34C759")
    private val cRedAlert = Color.parseColor("#FF3B30")
    private val cPurple = Color.parseColor("#5856D6")
    private val cGray = Color.parseColor("#8E8E93")
    private val cTeal = Color.parseColor("#32ADE6")
    private val cDark = Color.parseColor("#3A3A3C")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true

        scroll = ScrollView(this)
        scroll.setBackgroundColor(bg)
        scroll.clipToPadding = false
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        scroll.addView(content, ViewGroup.LayoutParams(MATCH, WRAP))
        setContentView(scroll)

        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom + dp(16))
            insets
        }

        if (intent.getStringExtra("page") == "home") page = "home"
        render()
    }

    @Deprecated("custom back")
    override fun onBackPressed() {
        if (page != "main") {
            page = "main"
            render()
        } else {
            super.onBackPressed()
        }
    }

    private fun render() {
        content.removeAllViews()
        if (page == "home") renderHome() else renderMain()
    }

    // ---------------------------------------------------------------- pages

    private fun renderMain() {
        content.addView(title("Настройки"))

        // карточка устройства
        val name = Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + Build.MODEL
        val profile = LinearLayout(this)
        profile.orientation = LinearLayout.HORIZONTAL
        profile.gravity = Gravity.CENTER_VERTICAL
        profile.setPadding(dp(16), dp(14), dp(16), dp(14))
        val avatar = TextView(this)
        avatar.text = "\uD83D\uDCF1"
        avatar.textSize = 28f
        avatar.gravity = Gravity.CENTER
        avatar.background = roundRect(Color.parseColor("#D1D1D6"), dp(30))
        profile.addView(avatar, lp(dp(60), dp(60)))
        val tcol = LinearLayout(this)
        tcol.orientation = LinearLayout.VERTICAL
        val n = TextView(this)
        n.text = name
        n.textSize = 20f
        n.setTextColor(Color.BLACK)
        tcol.addView(n)
        val sub = TextView(this)
        sub.text = "Android ${Build.VERSION.RELEASE}"
        sub.textSize = 14f
        sub.setTextColor(gray)
        tcol.addView(sub)
        val tl = lp(0, WRAP, 1f)
        tl.marginStart = dp(14)
        profile.addView(tcol, tl)
        content.addView(section(listOf(profile)))

        content.addView(section(listOf(
            navRow("\u2708\uFE0F", cRed, "Авиарежим") { sys(Settings.ACTION_AIRPLANE_MODE_SETTINGS) },
            navRow("\uD83D\uDCF6", cBlue, "Wi-Fi") { sys(Settings.ACTION_WIFI_SETTINGS) },
            navRow("\uD83D\uDD37", cBlue, "Bluetooth") { sys(Settings.ACTION_BLUETOOTH_SETTINGS) },
            navRow("\uD83D\uDCE1", cGreen, "Сотовая связь") { sys(Settings.ACTION_DATA_ROAMING_SETTINGS) },
            navRow("\uD83D\uDD17", cGreen, "Режим модема") { sys(Settings.ACTION_WIRELESS_SETTINGS) }
        )))

        content.addView(section(listOf(
            navRow("\uD83D\uDD14", cRedAlert, "Уведомления") { sys("android.settings.NOTIFICATION_SETTINGS") },
            navRow("\uD83D\uDD0A", cRedAlert, "Звуки и вибрация") { sys(Settings.ACTION_SOUND_SETTINGS) },
            navRow("\uD83C\uDF19", cPurple, "Не беспокоить") { sys("android.settings.ZEN_MODE_SETTINGS") }
        )))

        content.addView(section(listOf(
            navRow("\u2600\uFE0F", cBlue, "Экран и яркость") { sys(Settings.ACTION_DISPLAY_SETTINGS) },
            navRow("\uD83C\uDFE0", cPurple, "Экран «Домой»") { page = "home"; render() },
            navRow("\uD83D\uDDBC\uFE0F", cTeal, "Обои") {
                try {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Обои"))
                } catch (e: Exception) { }
            },
            navRow("\u267F", cBlue, "Универсальный доступ") { sys(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
        )))

        content.addView(section(listOf(
            navRow("\uD83D\uDD0B", cGreen, "Аккумулятор") { sys(Settings.ACTION_BATTERY_SAVER_SETTINGS) },
            navRow("\u270B", cBlue, "Конфиденциальность") { sys("android.settings.PRIVACY_SETTINGS") },
            navRow("\uD83D\uDCCD", cBlue, "Геолокация") { sys(Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
            navRow("\uD83D\uDD12", cGray, "Безопасность") { sys(Settings.ACTION_SECURITY_SETTINGS) }
        )))

        content.addView(section(listOf(
            navRow("\uD83C\uDF10", cBlue, "Язык и регион") { sys(Settings.ACTION_LOCALE_SETTINGS) },
            navRow("\uD83D\uDD52", cDark, "Дата и время") { sys(Settings.ACTION_DATE_SETTINGS) },
            navRow("\uD83D\uDCBE", cGray, "Хранилище") { sys(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) },
            navRow("\uD83E\uDDE9", cPurple, "Приложения") { sys(Settings.ACTION_APPLICATION_SETTINGS) },
            navRow("\uD83D\uDC64", cBlue, "Аккаунты и синхронизация") { sys(Settings.ACTION_SYNC_SETTINGS) },
            navRow("\u2139\uFE0F", cGray, "Об устройстве") { sys(Settings.ACTION_DEVICE_INFO_SETTINGS) }
        )))
    }

    private fun renderHome() {
        val back = TextView(this)
        back.text = "\u2039 Настройки"
        back.textSize = 17f
        back.setTextColor(blue)
        back.setPadding(dp(16), dp(12), dp(16), dp(4))
        back.setOnClickListener { page = "main"; render() }
        content.addView(back)
        content.addView(title("Экран «Домой»"))

        val sizes = listOf(52, 58, 64)
        val sizeNames = listOf("Маленький", "Средний", "Большой")
        val idx = sizes.indexOf(prefs.iconDp).coerceAtLeast(1)

        content.addView(section(listOf(
            navRow("\uD83D\uDD32", cBlue, "Иконок в ряду", prefs.cols.toString()) {
                prefs.cols = if (prefs.cols == 4) 5 else 4
                render()
            },
            navRow("\uD83D\uDD0E", cBlue, "Размер иконок", sizeNames[idx]) {
                prefs.iconDp = sizes[(idx + 1) % sizes.size]
                render()
            },
            switchRow("\uD83C\uDFF7\uFE0F", cGreen, "Подписи под иконками", prefs.labels) { prefs.labels = it },
            switchRow("\u26AA", cTeal, "Круглые иконки", prefs.round) { prefs.round = it }
        )))

        content.addView(section(listOf(
            navRow("\u2B50", cRed, "Сделать iDroid главным экраном") {
                try {
                    startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                } catch (e: Exception) { sys(Settings.ACTION_SETTINGS) }
            }
        )))

        content.addView(section(listOf(
            navRow("\uD83D\uDD14", cRedAlert, "Доступ к уведомлениям (шторка)") {
                sys(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            }
        )))

        val hint = TextView(this)
        hint.text = "Верхняя панель слева или свайп вниз слева сверху: уведомления. " +
            "Справа сверху: пункт управления. Свайп вниз посередине экрана: поиск. " +
            "Последняя страница: библиотека приложений. Чтобы выйти из лаунчера, потяните вверх от нижнего края и нажмите «Домой»."
        hint.textSize = 13f
        hint.setTextColor(gray)
        hint.setPadding(dp(32), dp(8), dp(32), dp(8))
        content.addView(hint)
    }

    // ---------------------------------------------------------------- helpers

    private fun sys(action: String) {
        try {
            startActivity(Intent(action))
        } catch (e: Exception) {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (e2: Exception) { }
        }
    }

    private fun title(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 34f
        t.setTypeface(null, Typeface.BOLD)
        t.setTextColor(Color.BLACK)
        t.setPadding(dp(20), dp(12), dp(20), dp(8))
        return t
    }

    private fun section(rows: List<View>): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.background = roundRect(Color.WHITE, dp(12))
        box.clipPx(dp(12))
        rows.forEachIndexed { i, r ->
            box.addView(r, lp(MATCH, WRAP))
            if (i < rows.size - 1) {
                val d = View(this)
                d.setBackgroundColor(sep)
                val l = lp(MATCH, 1)
                l.marginStart = dp(58)
                box.addView(d, l)
            }
        }
        val l = lp(MATCH, WRAP)
        l.setMargins(dp(16), dp(10), dp(16), dp(10))
        box.layoutParams = l
        return box
    }

    private fun baseRow(emoji: String, color: Int, title: String): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(16), dp(11), dp(16), dp(11))
        r.isClickable = true
        val ta = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        r.foreground = ta.getDrawable(0)
        ta.recycle()

        val ic = TextView(this)
        ic.text = emoji
        ic.textSize = 16f
        ic.gravity = Gravity.CENTER
        ic.background = roundRect(color, dp(7))
        r.addView(ic, lp(dp(30), dp(30)))

        val t = TextView(this)
        t.text = title
        t.textSize = 17f
        t.setTextColor(Color.BLACK)
        val l = lp(0, WRAP, 1f)
        l.marginStart = dp(12)
        r.addView(t, l)
        return r
    }

    private fun navRow(emoji: String, color: Int, title: String, value: String? = null, onClick: () -> Unit): View {
        val r = baseRow(emoji, color, title)
        if (value != null) {
            val v = TextView(this)
            v.text = value
            v.textSize = 17f
            v.setTextColor(gray)
            r.addView(v, lp(WRAP, WRAP))
        }
        val chev = TextView(this)
        chev.text = "\u203A"
        chev.textSize = 24f
        chev.setTextColor(Color.parseColor("#C7C7CC"))
        val cl = lp(WRAP, WRAP)
        cl.marginStart = dp(8)
        r.addView(chev, cl)
        r.setOnClickListener { onClick() }
        return r
    }

    private fun switchRow(emoji: String, color: Int, title: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val r = baseRow(emoji, color, title)
        val sw = Switch(this)
        sw.isChecked = checked
        sw.setOnCheckedChangeListener { _, v -> onChange(v) }
        r.addView(sw, lp(WRAP, WRAP))
        r.setOnClickListener { sw.toggle() }
        return r
    }
}
