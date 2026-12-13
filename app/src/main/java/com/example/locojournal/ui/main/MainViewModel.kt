package com.example.locojournal.ui.main

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.*
import com.example.locojournal.data.db.AppDatabase
import com.example.locojournal.data.model.ParkLocation
import com.example.locojournal.data.model.ParkingSession
import com.example.locojournal.data.model.WorkEntry
import com.example.locojournal.data.repository.JournalRepository
import com.example.locojournal.utils.TimeUtils
import com.example.locojournal.utils.ParkingReminder
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = JournalRepository(AppDatabase.getInstance(application))

    /**
     * Дата текущей смены. НЕ замораживается при создании экрана — уточняется через
     * repo.resolveWorkDate при запуске, возврате на экран и в каждом событийном нажатии
     * (см. syncWorkDate). Стартовое значение — по началу смены, до ответа БД.
     */
    var currentDate: String = TimeUtils.shiftDateString(System.currentTimeMillis())
        private set

    private val _workDate = MutableLiveData(currentDate)
    val workDate: LiveData<String> = _workDate

    private val _selectedDate = MutableLiveData(currentDate)
    val selectedDate: LiveData<String> = _selectedDate

    val isArchiveMode: LiveData<Boolean> = _selectedDate.map { it != currentDate }

    val entries: LiveData<List<WorkEntry>> = _selectedDate.switchMap { repo.getEntriesByDate(it) }

    private val _isParkingActive = MutableLiveData(false)
    val isParkingActive: LiveData<Boolean> = _isParkingActive

    private val _isDieselOff = MutableLiveData(false)
    val isDieselOff: LiveData<Boolean> = _isDieselOff

    private val _isLunch = MutableLiveData(false)
    val isLunch: LiveData<Boolean> = _isLunch

    private val _parkingElapsedMs = MutableLiveData(0L)
    val parkingElapsedMs: LiveData<Long> = _parkingElapsedMs

    private val _shiftFinished = MutableLiveData(false)
    val shiftFinished: LiveData<Boolean> = _shiftFinished

    private val _message = MutableLiveData<String>()
    val message: LiveData<String> = _message

    /**
     * Ненулевое значение = Activity должна показать диалог о состоянии дизеля
     * для первой стоянки, затем вызвать confirmFirstParking(). Второй элемент пары —
     * момент нажатия «Начало движения», замороженный ДО диалогов (см. changePark).
     */
    private val _awaitDieselForFirstPark = MutableLiveData<Pair<ParkLocation, Long>?>()
    val awaitDieselForFirstPark: LiveData<Pair<ParkLocation, Long>?> = _awaitDieselForFirstPark

    private val _archiveDates = MutableLiveData<List<String>>()
    val archiveDates: LiveData<List<String>> = _archiveDates

    private var activeParkingSession: ParkingSession? = null
    private var parkingStartMs: Long = 0L

    private val timerHandler = Handler(Looper.getMainLooper())

    init {
        // Если приложение было убито системой во время активной стоянки —
        // восстанавливаем сеанс из БД, чтобы не записать время всей стоянки как парковку
        viewModelScope.launch {
            syncWorkDate(System.currentTimeMillis())
            val openSession = AppDatabase.getInstance(application)
                .parkingSessionDao().getAnyOpenSession()
            if (openSession != null) {
                activeParkingSession = openSession
                parkingStartMs = openSession.startTime
                val reminder = ParkingReminder.state(application)
                    ?.takeIf { it.matches(openSession.id, openSession.startTime) }
                _isLunch.value = reminder?.isLunch ?: openSession.isLunch
                _isDieselOff.value = openSession.dieselOff
                ParkingReminder.restore(application, openSession)
                _isParkingActive.postValue(true)
                timerHandler.post(timerRunnable)
            }
        }
    }
    private val timerRunnable = object : Runnable {
        override fun run() {
            _parkingElapsedMs.value = System.currentTimeMillis() - parkingStartMs
            timerHandler.postDelayed(this, 1_000)
        }
    }

    // ---- Дата смены ----

    /** Возврат на экран (onResume) — дата могла смениться, пока приложение было в фоне. */
    fun refreshWorkDate() { viewModelScope.launch { syncWorkDate(System.currentTimeMillis()) } }

    private suspend fun syncWorkDate(now: Long) {
        val date = repo.resolveWorkDate(now)
        if (date == currentDate) return
        val wasOnCurrent = _selectedDate.value == currentDate
        currentDate = date
        _workDate.value = date
        // Смотрел текущую смену — переводим на новую; смотрел архив — остаёмся, но
        // переотдаём значение, чтобы isArchiveMode пересчитался с новой currentDate
        _selectedDate.value = if (wasOnCurrent) date else _selectedDate.value
    }

    // ---- Архив ----

    fun loadArchiveDates() { viewModelScope.launch { _archiveDates.value = repo.getShiftDates() } }
    fun selectArchiveDate(date: String) { _selectedDate.value = date }
    fun backToToday() { _selectedDate.value = currentDate }

    // ---- Смена места работы ----

    /**
     * now — момент нажатия кнопки (усечён до минуты), замороженный Activity ДО открытия диалога
     * выбора парка/пути. clickMs — тот же момент без усечения: им закрывается идущая стоянка.
     */
    fun changePark(park: ParkLocation, now: Long, clickMs: Long = now) {
        viewModelScope.launch {
            syncWorkDate(now)
            if (_isParkingActive.value == true) stopParkingInternal(clickMs)

            // Если записей за сегодня ещё нет — это первое нажатие за смену
            val isFirst = repo.getEntriesByDateSync(currentDate).isEmpty()
            if (isFirst) {
                _awaitDieselForFirstPark.postValue(park to now)   // Activity покажет диалог дизеля
            } else {
                repo.startNewLocation(currentDate, park, now)
            }
        }
    }

    /** Вызывается Activity после того как пользователь ответил на диалог дизеля (первая стоянка). */
    fun confirmFirstParking(park: ParkLocation, now: Long, dieselOff: Boolean, changeAt: Long? = null) {
        viewModelScope.launch {
            repo.startFirstLocation(currentDate, park, now, dieselOff, changeAt)
            _awaitDieselForFirstPark.postValue(null)
        }
    }

    /** Кнопка «Окончание <подпарк>» — сразу закрывает текущий подпарк, без диалога выбора. */
    fun endSubPark(now: Long, clickMs: Long = now) {
        viewModelScope.launch {
            syncWorkDate(now)
            if (_isParkingActive.value == true) stopParkingInternal(clickMs)
            val openSub = repo.getOpenSubEntry(currentDate) ?: return@launch
            repo.closeEntry(openSub, now)
        }
    }

    // ---- Стоянка ----

    fun setDieselOff(off: Boolean)  { _isDieselOff.value = off }
    fun setIsLunch(lunch: Boolean) {
        _isLunch.value = lunch
        activeParkingSession?.let { ParkingReminder.sync(getApplication(), it, lunch) }
    }

    /**
     * clickMs — точный момент нажатия (с секундами), НЕ усечённый. Стоянка хранит точные
     * начало/конец: её времена нигде не показываются, нужны только для длительности, а
     * секунды отбрасываются уже у самой длительности (JournalRepository.recalculateEntry).
     * Так таймер, сигнал 19-й минуты и порог 20 минут считают одно и то же. Если усекать
     * оба конца по отдельности, длительность по БД выходит до минуты больше, чем на таймере:
     * 10:00:50 → 10:20:10 = 19:20 на таймере, но 10:00 → 10:20 = 20 мин в отчёте.
     */
    fun toggleParking(clickMs: Long) {
        viewModelScope.launch {
            syncWorkDate(clickMs)
            if (_isParkingActive.value == true) {
                // Только кнопка «Окончание стоянки» даёт «Отменить»: остановка из-за смены парка /
                // конца смены — часть другого события, откатывать её отдельно нельзя
                lastStoppedByButton = stopParkingInternal(clickMs)
                _parkingStoppedByButton.value = lastStoppedByButton != null
            } else {
                startParkingInternal(clickMs)
            }
        }
    }

    // ---- «Отменить» после «Окончания стоянки» ----

    /** Стоянка, остановленная кнопкой, — её можно вернуть, пока не случилось другое событие. */
    private var lastStoppedByButton: ParkingSession? = null

    /** true — Fragment показывает «Стоянка завершена · Отменить»; после показа зовёт consumeParkingStopped(). */
    private val _parkingStoppedByButton = MutableLiveData(false)
    val parkingStoppedByButton: LiveData<Boolean> = _parkingStoppedByButton
    fun consumeParkingStopped() { _parkingStoppedByButton.value = false }

    fun undoStopParking() {
        viewModelScope.launch {
            val session = lastStoppedByButton ?: return@launch
            lastStoppedByButton = null
            if (_isParkingActive.value == true) return@launch
            // За 5 секунд могли сменить парк — тогда стоянка принадлежит уже закрытой записи
            if (repo.getActiveEntry(currentDate)?.id != session.workEntryId) {
                _message.value = "Отменить нельзя: место работы уже сменилось"
                return@launch
            }
            repo.reopenParking(session)
            activeParkingSession = session.copy(endTime = -1L)
            parkingStartMs = session.startTime
            ParkingReminder.sync(getApplication(), activeParkingSession!!,
                _isLunch.value ?: session.isLunch, suppressPast = true)
            _isParkingActive.value = true
            timerHandler.removeCallbacks(timerRunnable)
            timerHandler.post(timerRunnable)
        }
    }

    private suspend fun startParkingInternal(clickMs: Long) {
        val activeEntry = repo.getActiveEntry(currentDate)
        if (activeEntry == null) {
            _message.postValue("Сначала укажите место работы (Смена парка)")
            return
        }
        val sessionId = repo.startParking(activeEntry.id, clickMs,
            _isDieselOff.value ?: false, _isLunch.value ?: false)
        activeParkingSession = ParkingSession(id = sessionId, workEntryId = activeEntry.id,
            startTime = clickMs, dieselOff = _isDieselOff.value ?: false,
            isLunch   = _isLunch.value ?: false)
        // Таймер стартует от РЕАЛЬНОГО момента клика (БАГ-1Б) — того же, что записан в БД.
        parkingStartMs = clickMs
        ParkingReminder.sync(getApplication(), activeParkingSession!!)
        _isParkingActive.postValue(true)
        timerHandler.post(timerRunnable)
    }

    /** Возвращает остановленную стоянку (с флагами на момент остановки) — для «Отменить». */
    private suspend fun stopParkingInternal(clickMs: Long): ParkingSession? {
        lastStoppedByButton = null // любая новая остановка делает прежнюю «Отменить» неактуальной
        val stopped = activeParkingSession?.let { session ->
            // Берём актуальные значения чекбоксов на момент остановки —
            // пользователь мог выставить их уже после нажатия «Начало стоянки»
            val withCurrentFlags = session.copy(
                dieselOff = _isDieselOff.value ?: session.dieselOff,
                isLunch   = _isLunch.value     ?: session.isLunch
            )
            repo.stopParking(withCurrentFlags, clickMs)
            withCurrentFlags
        }
        activeParkingSession = null
        ParkingReminder.cancel(getApplication())
        timerHandler.removeCallbacks(timerRunnable)
        _isParkingActive.postValue(false)
        _parkingElapsedMs.postValue(0L)
        return stopped
    }

    // ---- Окончание смены ----

    /** now — момент нажатия «Окончание смены», замороженный ДО диалогов подтверждения/дизеля; clickMs — он же без усечения. */
    fun finishShift(now: Long, dieselOff: Boolean, changeAt: Long? = null, clickMs: Long = now) {
        viewModelScope.launch {
            syncWorkDate(now)
            if (_isParkingActive.value == true) stopParkingInternal(clickMs)
            repo.finishShift(currentDate, now, dieselOff, changeAt)
            _shiftFinished.postValue(true)
        }
    }

    // ---- Редактирование / удаление ----

    fun updateEntry(entry: WorkEntry) { viewModelScope.launch { repo.updateEntry(entry) } }
    fun deleteEntry(entry: WorkEntry) { viewModelScope.launch { repo.deleteEntry(entry) } }

    override fun onCleared() {
        super.onCleared()
        timerHandler.removeCallbacks(timerRunnable)
    }
}
