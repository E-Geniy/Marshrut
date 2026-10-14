package com.example.locojournal.utils

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import kotlin.math.PI
import kotlin.math.sin

/**
 * Сигнал 19-й минуты стоянки. Должен пробивать шум кабины тепловоза (БАГ-3), поэтому:
 * - звук: либо выбранный пользователем (свой wav/mp3 или мелодия будильника из телефона),
 *   либо встроенный прерывистый «бип-бип-бип» на высоких частотах с гармониками — резче
 *   ровной синусоиды 1200 Гц, которая тонула в низкочастотном гуле двигателя;
 * - канал ALARM, на время сигнала громкость этого канала поднимается до максимума и потом
 *   возвращается обратно — иначе всё упирается в положение слайдера «Будильник»;
 * - одновременно вибрация (в шуме вибро надёжнее звука).
 * Работает только пока приложение на экране — как и раньше (см. DEVLOG 20.08.2026).
 */
object ParkingAlarm {

    private const val PREFS = "parking_alarm"
    private const val KEY_SOUND_URI = "sound_uri"
    private const val KEY_SOUND_TITLE = "sound_title"

    /** Свой звук обрезается: мелодии будильника бывают по минуте, а нужен короткий сигнал. */
    private const val CUSTOM_MAX_MS = 4_000L

    private val VIBRATION_PATTERN = longArrayOf(0, 400, 150, 400, 150, 400, 150, 800)

    private val ALARM_ATTRS: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val handler = Handler(Looper.getMainLooper())

    // ---- Выбранный звук ----

    fun customSoundUri(context: Context): Uri? =
        prefs(context).getString(KEY_SOUND_URI, null)?.let(Uri::parse)

    /** Название выбранного звука для Настроек; null — встроенный сигнал. */
    fun customSoundTitle(context: Context): String? =
        if (customSoundUri(context) == null) null else prefs(context).getString(KEY_SOUND_TITLE, "Свой звук")

    fun setCustomSound(context: Context, uri: Uri?, title: String?) {
        prefs(context).edit().apply {
            if (uri == null) remove(KEY_SOUND_URI).remove(KEY_SOUND_TITLE)
            else putString(KEY_SOUND_URI, uri.toString()).putString(KEY_SOUND_TITLE, title)
        }.apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---- Проигрывание ----

    /** Громкость ALARM до подъёма; не null — сигнал ещё звучит, восстановление запланировано. */
    private var savedAlarmVolume: Int? = null
    private var restoreVolume: Runnable? = null

    fun play(context: Context) {
        val app = context.applicationContext
        raiseAlarmVolume(app)
        vibrate(app)

        val custom = customSoundUri(app)
        val durationMs = if (custom != null && playCustom(app, custom)) CUSTOM_MAX_MS else playBuiltIn()

        // Громкость возвращаем чуть позже конца звука, чтобы не обрезать хвост
        restoreVolume?.let(handler::removeCallbacks)
        restoreVolume = Runnable {
            val am = app.getSystemService(AudioManager::class.java)
            savedAlarmVolume?.let { prev -> runCatching { am?.setStreamVolume(AudioManager.STREAM_ALARM, prev, 0) } }
            savedAlarmVolume = null
            restoreVolume = null
        }.also { handler.postDelayed(it, durationMs + 300) }
    }

    /** Поднимает громкость канала ALARM до максимума, запомнив исходную (только при первом подъёме). */
    private fun raiseAlarmVolume(context: Context) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        if (savedAlarmVolume == null) savedAlarmVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
        // В режиме «Не беспокоить» система может запретить менять громкость — тогда просто играем как есть
        runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) }
    }

    private fun vibrate(context: Context) {
        val vibrator = context.getSystemService(Vibrator::class.java) ?: return
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createWaveform(VIBRATION_PATTERN, -1), ALARM_ATTRS)
    }

    /** false — файл недоступен (удалён, нет доступа); тогда играем встроенный сигнал. */
    private fun playCustom(context: Context, uri: Uri): Boolean {
        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(ALARM_ATTRS)
            player.setDataSource(context, uri)
            player.setOnCompletionListener { it.release() }
            player.prepare()
            player.start()
            handler.postDelayed({
                runCatching { if (player.isPlaying) player.stop(); player.release() }
            }, CUSTOM_MAX_MS)
            true
        } catch (e: Exception) {
            player.release()
            false
        }
    }

    /**
     * Встроенный сигнал: 2 серии по 3 коротких гудка, гудки чередуют 2000/2600 Гц.
     * Волна — синус с нечётными гармониками (почти «меандр»): на той же пиковой амплитуде
     * звучит заметно громче и резче чистого синуса. Возвращает длительность в мс.
     */
    private fun playBuiltIn(): Long {
        val sampleRate = 44100
        val beepMs = 160
        val gapMs = 90
        val seriesGapMs = 350
        val freqs = doubleArrayOf(2000.0, 2600.0, 2000.0)

        val samples = ArrayList<Short>()
        fun silence(ms: Int) = repeat(sampleRate * ms / 1000) { samples.add(0) }
        fun beep(freq: Double) {
            val n = sampleRate * beepMs / 1000
            val fade = sampleRate / 200 // 5 мс — без щелчков на краях
            for (i in 0 until n) {
                val t = i.toDouble() / sampleRate
                val w = 2 * PI * freq * t
                // Нечётные гармоники с весами 1, 1/3, 1/5 — нормировка, чтобы не клиппить
                var v = (sin(w) + sin(3 * w) / 3 + sin(5 * w) / 5) / 1.15
                if (i < fade) v *= i.toDouble() / fade
                else if (i > n - fade) v *= (n - i).toDouble() / fade
                samples.add((v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort())
            }
        }

        repeat(2) { series ->
            freqs.forEachIndexed { idx, f ->
                beep(f)
                if (idx < freqs.size - 1) silence(gapMs)
            }
            if (series == 0) silence(seriesGapMs)
        }

        val buffer = samples.toShortArray()
        val track = AudioTrack.Builder()
            .setAudioAttributes(ALARM_ATTRS)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(buffer.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(buffer, 0, buffer.size)
        track.setVolume(1.0f)
        track.setNotificationMarkerPosition(buffer.size)
        track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
            override fun onMarkerReached(t: AudioTrack) { t.release() }
            override fun onPeriodicNotification(t: AudioTrack) {}
        })
        track.play()
        return buffer.size * 1000L / sampleRate
    }
}
