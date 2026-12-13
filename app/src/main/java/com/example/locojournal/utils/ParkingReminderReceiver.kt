package com.example.locojournal.utils

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.locojournal.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ParkingReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            var playing = false
            try {
                val session = AppDatabase.getInstance(context).parkingSessionDao().getAnyOpenSession()
                if (intent.action == ParkingReminder.ACTION_FIRE) {
                    playing = ParkingReminder.deliver(context, intent, session)
                } else {
                    ParkingReminder.restore(context, session)
                }
            } catch (e: Exception) {
                Log.e("ParkingReminder", "Не удалось обработать напоминание", e)
            } finally {
                // goAsync удерживает процесс на время короткого звука и восстановления громкости.
                if (playing) Handler(Looper.getMainLooper()).postDelayed({ pending.finish() }, 5_000)
                else pending.finish()
            }
        }
    }
}
