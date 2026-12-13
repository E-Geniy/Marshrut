package com.example.locojournal.utils

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.locojournal.R
import com.example.locojournal.data.model.ParkingSession
import com.example.locojournal.ui.main.MainActivity

object ParkingReminder {
    private const val PREFS = "parking_reminder"
    private const val CHANNEL = "parking_reminder_v1"
    private const val NOTIFICATION_ID = 1900
    const val ACTION_FIRE = "com.example.locojournal.PARKING_REMINDER"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun state(context: Context): ParkingReminderState? {
        val p = prefs(context)
        if (!p.contains("id")) return null
        return ParkingReminderState(p.getLong("id", 0), p.getLong("start", 0),
            p.getBoolean("lunch", false), p.getBoolean("delivered", false))
    }

    private fun save(context: Context, state: ParkingReminderState) {
        // Сохраняем до передачи управления AlarmManager: процесс может завершиться сразу после клика.
        prefs(context).edit().putLong("id", state.sessionId).putLong("start", state.startTime)
            .putBoolean("lunch", state.isLunch).putBoolean("delivered", state.delivered).commit()
    }

    fun canScheduleExactly(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun notificationsEnabled(context: Context): Boolean {
        createChannel(context)
        return NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            context.getSystemService(NotificationManager::class.java)
                .getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE
    }

    fun sync(context: Context, session: ParkingSession, lunch: Boolean = session.isLunch,
             suppressPast: Boolean = false) {
        val next = ParkingReminderState.forSession(state(context), session.id, session.startTime,
            lunch, System.currentTimeMillis(), suppressPast)
        save(context, next)
        schedule(context, next)
    }

    /** Повторное планирование после перезагрузки, обновления APK или выдачи разрешения. */
    fun restore(context: Context, session: ParkingSession?) {
        if (session == null) {
            cancel(context)
            return
        }
        val previous = state(context)?.takeIf { it.matches(session.id, session.startTime) }
        sync(context, session, previous?.isLunch ?: session.isLunch)
    }

    private fun pending(context: Context, state: ParkingReminderState? = null): PendingIntent =
        PendingIntent.getBroadcast(context, NOTIFICATION_ID,
            Intent(context, ParkingReminderReceiver::class.java).setAction(ACTION_FIRE).apply {
                state?.let { putExtra("id", it.sessionId); putExtra("start", it.startTime) }
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun schedule(context: Context, state: ParkingReminderState) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val pending = pending(context, state)
        manager.cancel(pending)
        if (!state.needsAlarm) {
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
            return
        }
        val trigger = maxOf(state.triggerAt, System.currentTimeMillis())
        try {
            if (canScheduleExactly(context)) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
                return
            }
        } catch (_: SecurityException) {
            // Разрешение могло быть отозвано между проверкой и системным вызовом.
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context))
        prefs(context).edit().clear().commit()
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    /** Проверяем и БД, и сохранённое состояние: отменённый/старый сигнал звучать не должен. */
    fun deliver(context: Context, intent: Intent, session: ParkingSession?): Boolean {
        val current = state(context) ?: return false
        if (session == null || !current.matches(session.id, session.startTime) ||
            !current.shouldDeliver(intent.getLongExtra("id", -1), intent.getLongExtra("start", -1),
                System.currentTimeMillis())) return false
        save(context, current.copy(delivered = true))
        // Запрет уведомлений не должен мешать звуковому напоминанию.
        try { showNotification(context) } catch (_: SecurityException) { }
        ParkingAlarm.play(context)
        return true
    }

    private fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, "Пора передвинуться", NotificationManager.IMPORTANCE_HIGH)
        channel.description = "Напоминание на 19-й минуте стоянки"
        // Звук и вибрацию воспроизводит ParkingAlarm — выбранная мелодия, один раз.
        channel.setSound(null, null)
        channel.enableVibration(false)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun showNotification(context: Context) {
        createChannel(context)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(context, NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stopwatch)
            .setContentTitle("Пора передвинуться")
            .setContentText("Прошло 19 минут стоянки")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open).setAutoCancel(true).build()
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }
}
