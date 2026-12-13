package com.example.locojournal.ui.main

import android.os.Bundle
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.example.locojournal.R
import com.example.locojournal.databinding.ActivityMainBinding
import com.example.locojournal.ui.calendar.CalendarFragment
import com.example.locojournal.ui.settings.SettingsFragment
import com.example.locojournal.ui.shift.ShiftFragment
import com.example.locojournal.utils.UiPrefs
import com.example.locojournal.utils.ParkingReminder

/**
 * Хост нижней навигации (Маршрут/Календарь/Настройки). Фрагменты держатся в памяти
 * все разом (add + hide/show, не replace) — переключение вкладок не пересоздаёт
 * рабочий экран «Маршрут» и не сбрасывает его состояние/таймер.
 */
class MainActivity : AppCompatActivity() {

    private val requestNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        requestExactParkingAlarm()
    }

    fun requestParkingNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !getSharedPreferences("reminder_setup", MODE_PRIVATE).getBoolean("notifications_requested", false)) {
            getSharedPreferences("reminder_setup", MODE_PRIVATE).edit()
                .putBoolean("notifications_requested", true).apply()
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!ParkingReminder.notificationsEnabled(this)) {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        } else {
            requestExactParkingAlarm()
        }
    }

    fun requestExactParkingAlarm() {
        if (Build.VERSION.SDK_INT >= 31 && !ParkingReminder.canScheduleExactly(this)) {
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }
    }

    private lateinit var b: ActivityMainBinding

    private lateinit var routeFragment: Fragment
    private lateinit var calendarFragment: Fragment
    private lateinit var settingsFragment: Fragment
    private lateinit var activeFragment: Fragment

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setupEdgeToEdge()
        setupFragments(savedInstanceState)
        setupBottomNav()

        // Пока открыт экран смены (см. ShiftFragment) — прячем нижнюю навигацию, «полный экран» как просил todo.md
        supportFragmentManager.addOnBackStackChangedListener {
            b.bottomNav.visibility = if (supportFragmentManager.backStackEntryCount > 0) View.GONE else View.VISIBLE
            ViewCompat.requestApplyInsets(b.root) // нижний отступ контейнера зависит от видимости навигации
            updateMaze()
        }
        updateMaze()
        val setup = getSharedPreferences("reminder_setup", MODE_PRIVATE)
        if (!setup.getBoolean("explained", false)) {
            setup.edit().putBoolean("explained", true).apply()
            AlertDialog.Builder(this)
                .setTitle("Сигнал в фоне")
                .setMessage("На 19-й минуте стоянки приложение подаст звук и покажет уведомление, даже когда открыто другое приложение. Разрешите уведомления и точные сигналы. Эти разрешения также доступны в Настройках приложения.")
                .setPositiveButton("Настроить") { _, _ -> requestParkingNotifications() }
                .setNegativeButton("Позже", null).show()
        }
    }

    /**
     * Фон-лабиринт — только на «Календаре» и «Настройках»: на рабочем экране «Маршрут» движение
     * на фоне отвлекало бы от таймера и тратило батарею весь день (экран там не гаснет).
     * На экране смены тоже нет — это форма для заполнения. Выключатель — в Настройках.
     */
    fun updateMaze() {
        val calmTab = activeFragment === calendarFragment || activeFragment === settingsFragment
        val show = calmTab && supportFragmentManager.backStackEntryCount == 0 && UiPrefs.isMazeEnabled(this)
        b.mazeBackground.visibility = if (show) View.VISIBLE else View.GONE
    }

    /**
     * Фоновая картинка уходит под прозрачные статус-бар и системную навигацию (UI_REDESIGN.md, раздел 1),
     * а содержимое отступает от них по инсетам. Нижнюю системную панель обходит сама BottomNavigationView;
     * когда она спрятана (экран смены) — отступ снизу берёт контейнер, заодно и от клавиатуры.
     */
    private fun setupEdgeToEdge() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val navVisible = b.bottomNav.visibility == View.VISIBLE
            b.fragmentContainer.setPadding(
                bars.left, bars.top, bars.right,
                if (navVisible) 0 else maxOf(bars.bottom, ime.bottom)
            )
            insets // не поглощаем — BottomNavigationView сама отступит от системной панели
        }
    }

    /**
     * Открывает/создаёт смену за дату поверх текущей вкладки — тем же fragment-механизмом,
     * что и переключение вкладок, так что «Маршрут» и его таймер остаются активны в фоне.
     */
    fun openShift(date: String) {
        supportFragmentManager.beginTransaction()
            .hide(activeFragment)
            .add(R.id.fragmentContainer, ShiftFragment.newInstance(date), TAG_SHIFT)
            .addToBackStack(TAG_SHIFT)
            .commit()
    }

    private fun setupFragments(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) {
            routeFragment = RouteFragment()
            calendarFragment = CalendarFragment()
            settingsFragment = SettingsFragment()
            supportFragmentManager.beginTransaction()
                .add(R.id.fragmentContainer, settingsFragment, TAG_SETTINGS).hide(settingsFragment)
                .add(R.id.fragmentContainer, calendarFragment, TAG_CALENDAR).hide(calendarFragment)
                .add(R.id.fragmentContainer, routeFragment, TAG_ROUTE)
                .commit()
            activeFragment = routeFragment
        } else {
            routeFragment = supportFragmentManager.findFragmentByTag(TAG_ROUTE)!!
            calendarFragment = supportFragmentManager.findFragmentByTag(TAG_CALENDAR)!!
            settingsFragment = supportFragmentManager.findFragmentByTag(TAG_SETTINGS)!!
            activeFragment = listOf(routeFragment, calendarFragment, settingsFragment)
                .firstOrNull { !it.isHidden } ?: routeFragment
        }
    }

    private fun setupBottomNav() {
        b.bottomNav.selectedItemId = when (activeFragment) {
            calendarFragment -> R.id.nav_calendar
            settingsFragment -> R.id.nav_settings
            else             -> R.id.nav_route
        }

        b.bottomNav.setOnItemSelectedListener { item ->
            val target = when (item.itemId) {
                R.id.nav_route    -> routeFragment
                R.id.nav_calendar -> calendarFragment
                R.id.nav_settings -> settingsFragment
                else              -> return@setOnItemSelectedListener false
            }
            if (target !== activeFragment) {
                supportFragmentManager.beginTransaction()
                    .hide(activeFragment)
                    .show(target)
                    .commit()
                activeFragment = target
                updateMaze()
            }
            true
        }
    }

    companion object {
        private const val TAG_ROUTE = "route"
        private const val TAG_CALENDAR = "calendar"
        private const val TAG_SETTINGS = "settings"
        private const val TAG_SHIFT = "shift"
    }
}
