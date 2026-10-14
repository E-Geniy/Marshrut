package com.example.locojournal.ui.main

import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.example.locojournal.R
import com.example.locojournal.databinding.ActivityMainBinding
import com.example.locojournal.ui.calendar.CalendarFragment
import com.example.locojournal.ui.settings.SettingsFragment
import com.example.locojournal.ui.shift.ShiftFragment

/**
 * Хост нижней навигации (Маршрут/Календарь/Настройки). Фрагменты держатся в памяти
 * все разом (add + hide/show, не replace) — переключение вкладок не пересоздаёт
 * рабочий экран «Маршрут» и не сбрасывает его состояние/таймер.
 */
class MainActivity : AppCompatActivity() {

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

        // Фон «ячейки карбона» только в тёмной теме
        val isDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        if (isDark) {
            @Suppress("DEPRECATION")
            window.setBackgroundDrawable(CarbonFiberDrawable(this))
        }

        setupFragments(savedInstanceState)
        setupBottomNav()

        // Пока открыт экран смены (см. ShiftFragment) — прячем нижнюю навигацию, «полный экран» как просил todo.md
        supportFragmentManager.addOnBackStackChangedListener {
            b.bottomNav.visibility = if (supportFragmentManager.backStackEntryCount > 0) View.GONE else View.VISIBLE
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
