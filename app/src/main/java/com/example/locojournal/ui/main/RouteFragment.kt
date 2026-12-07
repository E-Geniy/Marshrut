package com.example.locojournal.ui.main

import android.Manifest
import android.animation.ValueAnimator
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.appcompat.app.AlertDialog
import com.example.locojournal.R
import com.example.locojournal.data.model.PARK_LIST
import com.example.locojournal.data.model.ParkLocation
import com.example.locojournal.data.model.WorkEntry
import com.example.locojournal.databinding.DialogDieselPeriodBinding
import com.example.locojournal.databinding.DialogEditEntryBinding
import com.example.locojournal.databinding.DialogSneSelectionBinding
import com.example.locojournal.databinding.FragmentRouteBinding
import com.example.locojournal.utils.MarkdownExporter
import com.example.locojournal.utils.ParkingAlarm
import com.example.locojournal.utils.TimeUtils
import com.example.locojournal.utils.sumHours
import com.example.locojournal.ui.shift.ShiftFillState
import com.example.locojournal.ui.shift.ShiftViewModel
import com.google.android.material.snackbar.Snackbar
import java.util.Calendar

class RouteFragment : Fragment() {

    private var _b: FragmentRouteBinding? = null
    private val b get() = _b!!

    private val vm: MainViewModel by viewModels()
    private val shiftVm: ShiftViewModel by viewModels()
    private lateinit var adapter: WorkEntryAdapter

    companion object { private const val REQ_WRITE = 1001 }

    private var parkingBeepDone = false

    /** Пульс алой панели на 19-й минуте (null — не пульсирует). */
    private var pulseAnimator: ValueAnimator? = null
    /** Предыдущее состояние стоянки — вспышка рамки только на переходе «нет → есть». */
    private var lastParkingActive: Boolean? = null
    /** Дата, за которую уже показан журнал, — чтобы отличить новую запись от загрузки/архива. */
    private var entriesShownFor: String? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            updateBatteryIndicator(level * 100 / scale)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _b = FragmentRouteBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerView()
        observeViewModel()
        setupClickListeners()
        setupShiftStatusIcon()
    }

    /**
     * Иконка «Данные смены» текущей смены — второй вход к тому же экрану, что и тап по дню в
     * календаре. Дата — та же, что у журнала (vm.workDate), а не календарное «сегодня»: иначе
     * после полуночи ночная смена получала вторую карточку на новую дату. Карточку здесь НЕ
     * создаём — её найдёт-или-создаст сам ShiftFragment, когда пользователь его откроет.
     */
    private fun setupShiftStatusIcon() {
        vm.workDate.observe(viewLifecycleOwner) { shiftVm.setDate(it) }

        shiftVm.fillState.observe(viewLifecycleOwner) { state ->
            b.ivShiftStatus.setImageResource(
                when (state) {
                    ShiftFillState.COMPLETE -> R.drawable.ic_shift_complete
                    ShiftFillState.PARTIAL  -> R.drawable.ic_shift_partial
                    else                    -> R.drawable.ic_shift_empty
                }
            )
        }
        b.ivShiftStatus.setOnClickListener {
            (requireActivity() as MainActivity).openShift(vm.currentDate)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        pulseAnimator?.cancel()
        pulseAnimator = null
        lastParkingActive = null
        entriesShownFor = null
        _b = null
    }

    override fun onResume() {
        super.onResume()
        vm.refreshWorkDate()
        requireContext().registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    override fun onPause() {
        super.onPause()
        requireContext().unregisterReceiver(batteryReceiver)
    }

    private fun setupRecyclerView() {
        adapter = WorkEntryAdapter(
            onEdit   = { showEditDialog(it) },
            onDelete = { entry ->
                AlertDialog.Builder(requireContext())
                    .setTitle("Удалить запись?")
                    .setMessage("«${entry.location}» будет удалена безвозвратно.")
                    .setPositiveButton("Удалить") { _, _ -> vm.deleteEntry(entry) }
                    .setNegativeButton("Отмена", null).show()
            }
        )
        b.rvEntries.adapter = adapter
    }

    private fun observeViewModel() {
        vm.entries.observe(viewLifecycleOwner) {
            val grew = it.size > adapter.itemCount
            // Анимируем только запись, добавленную сейчас нажатием, — не первую загрузку экрана
            // и не переход в архив (там список тоже «растёт», но это не новое событие)
            val date = vm.selectedDate.value
            val isNewEvent = grew && entriesShownFor == date
            entriesShownFor = date
            adapter.submitEntries(it.toList()) {
                // Новая запись — прокручиваем таблицу к ней (UI_REDESIGN.md, 2.4)
                if (grew && it.isNotEmpty()) b.rvEntries.scrollToPosition(it.size - 1)
                if (isNewEvent) b.rvEntries.post {
                    (b.rvEntries.findViewHolderForAdapterPosition(it.size - 1) as? WorkEntryAdapter.VH)
                        ?.playEnterAnimation()
                }
            }
            b.tvEmpty.visibility = if (it.isEmpty()) View.VISIBLE else View.GONE
            // Пересчитываем итоги при каждом обновлении записей если смена уже завершена
            if (vm.shiftFinished.value == true) updateSummary()

            // Текст кнопки зависит от того, где сейчас находится машинист
            val openSub = it.firstOrNull { e -> e.isSubPark && e.endTime == -1L }
            b.btnChangePark.text = when {
                it.isEmpty()  -> "Начало движения"
                openSub != null -> if (openSub.location.startsWith("СНЭ")) "Окончание СНЭ"
                                    else if (openSub.location.startsWith("Путь 10")) "Окончание пути"
                                    else "Окончание ${openSub.location}"
                else          -> "Смена парка"
            }
        }
        vm.selectedDate.observe(viewLifecycleOwner) {
            b.tvDate.text = it
            b.tvWeekday.text = weekdayOf(it)
        }

        vm.isArchiveMode.observe(viewLifecycleOwner) { archive ->
            b.layoutControls.visibility = if (archive) View.GONE  else View.VISIBLE
            b.btnBackToToday.visibility = if (archive) View.VISIBLE else View.GONE
            b.btnFinishShift.visibility = if (archive) View.GONE  else View.VISIBLE
        }

        vm.isParkingActive.observe(viewLifecycleOwner) { active ->
            b.btnParking.text = if (active) "Окончание стоянки" else "Начало стоянки"
            b.btnParking.setIconResource(if (active) R.drawable.ic_stop else R.drawable.ic_play)
            b.btnParking.isActivated = active
            // Новая стоянка — сигнал снова «взведён»; возвращённая «Отменить» после 19-й минуты — нет
            if (active) parkingBeepDone = vm.resumedPastBeep
            // Рамка таймера вспыхивает зелёным именно в момент нажатия «Начало стоянки»,
            // а не при каждом открытии экрана с уже идущей стоянкой
            if (active && lastParkingActive == false) flashTimerBorder()
            lastParkingActive = active

            // Чип статуса таймера: «Идёт отсчёт» с зелёной точкой / серый «Нет стоянки»
            b.tvTimerStatus.text = if (active) "● Идёт отсчёт" else "Нет стоянки"
            b.tvTimerStatus.setBackgroundResource(if (active) R.drawable.bg_chip_active else R.drawable.bg_chip_idle)
            b.tvTimerStatus.setTextColor(ContextCompat.getColor(requireContext(),
                if (active) R.color.ui_success else R.color.ui_on_surface_muted))
            updateTimerSlot()
        }

        vm.parkingElapsedMs.observe(viewLifecycleOwner) { ms ->
            val minutes = ms / 60_000
            val seconds = (ms % 60_000) / 1_000
            b.tvTimer.text = String.format("%02d:%02d", minutes, seconds)

            // Покраснение и однократный бип только на 19-й минуте; при обеде — не срабатывают
            val isLunch = vm.isLunch.value ?: false
            val warning = minutes == 19L && !isLunch
            setWarningPulse(warning)
            // На алом фоне приглушённые подписи и зелёный чип не читаются — на минуту делаем их белыми
            val white = ContextCompat.getColor(requireContext(), android.R.color.white)
            b.tvTimerLabel.setTextColor(if (warning) white
                else ContextCompat.getColor(requireContext(), R.color.ui_on_surface_muted))
            if (vm.isParkingActive.value == true) {
                b.tvTimerStatus.setTextColor(if (warning) white
                    else ContextCompat.getColor(requireContext(), R.color.ui_success))
                // Секундная стрелка: белая на алом, оранжевая в обед (как обеденные стоянки в таблице)
                b.secondsTrace.setProgress((ms % 60_000) / 60_000f, when {
                    warning -> white
                    isLunch -> ContextCompat.getColor(requireContext(), R.color.lunch)
                    else    -> ContextCompat.getColor(requireContext(), R.color.ui_accent_bright)
                })
            } else {
                b.secondsTrace.reset()
            }
            if (minutes >= 19L && !isLunch && !parkingBeepDone) {
                parkingBeepDone = true
                ParkingAlarm.play(requireContext())
            }
        }

        // «Окончание стоянки» кнопкой — 5 секунд на «Отменить» (случайное нажатие в тряске)
        vm.parkingStoppedByButton.observe(viewLifecycleOwner) { stopped ->
            if (!stopped) return@observe
            vm.consumeParkingStopped()
            Snackbar.make(b.root, "Стоянка завершена", 5_000)
                .setAction("Отменить") { vm.undoStopParking() }
                .setActionTextColor(ContextCompat.getColor(requireContext(), R.color.ui_accent_bright))
                .show()
        }

        vm.shiftFinished.observe(viewLifecycleOwner) { finished ->
            if (finished) updateSummary()
            updateTimerSlot()
        }

        vm.message.observe(viewLifecycleOwner) { msg ->
            if (!msg.isNullOrEmpty()) Snackbar.make(b.root, msg, Snackbar.LENGTH_SHORT).show()
        }

        // Диалог дизеля для первой стоянки. now — момент нажатия «Начало движения», уже заморожен в changePark().
        vm.awaitDieselForFirstPark.observe(viewLifecycleOwner) { pending ->
            if (pending != null) {
                val (park, now) = pending
                val shiftStart = TimeUtils.shiftStartTimeMsk(now)
                showDieselPeriodDialog("Дизель с начала смены", shiftStart, now) { dieselOff, changeAt ->
                    vm.confirmFirstParking(park, now, dieselOff, changeAt)
                }
            }
        }
    }

    private fun setupClickListeners() {
        b.btnChangePark.setOnClickListener {
            // Время события — СРАЗУ по нажатию, до любых диалогов (иначе пока идёт выбор парка/пути
            // натикает лишняя минута). Секунды отбрасываются.
            val clickMs = System.currentTimeMillis()
            val now = TimeUtils.truncateToMinute(clickMs)
            val openSub = (vm.entries.value ?: emptyList()).firstOrNull { it.isSubPark && it.endTime == -1L }
            if (openSub != null) {
                // «Окончание <подпарк>» — сразу возвращаемся в родителя, без диалога выбора
                vm.endSubPark(now, clickMs)
            } else {
                pickLocation(visibleParks()) { vm.changePark(it, now, clickMs) }
            }
        }

        b.btnParking.setOnClickListener {
            // Точный момент нажатия, БЕЗ усечения секунд: и якорь таймера (БАГ-1Б), и время
            // стоянки в БД — чтобы порог 20 мин совпадал с тем, что показывает таймер.
            vm.toggleParking(System.currentTimeMillis())
        }

        b.cbDieselOff.setOnCheckedChangeListener { _, c -> vm.setDieselOff(c) }
        b.cbLunch.setOnCheckedChangeListener     { _, c -> vm.setIsLunch(c) }

        b.btnFinishShift.setOnClickListener {
            // Время — по самому первому нажатию «Окончание смены», до диалога подтверждения И до диалога дизеля.
            val clickMs = System.currentTimeMillis()
            val now = TimeUtils.truncateToMinute(clickMs)
            AlertDialog.Builder(requireContext())
                .setTitle("Завершить смену?")
                .setPositiveButton("Завершить") { _, _ ->
                    val shiftEnd = TimeUtils.shiftEndTimeMsk(now)
                    showDieselPeriodDialog("Дизель до конца смены", now, shiftEnd) { dieselOff, changeAt ->
                        vm.finishShift(now, dieselOff, changeAt, clickMs)
                    }
                }
                .setNegativeButton("Отмена", null).show()
        }

        b.btnExport.setOnClickListener {
            val entries = vm.entries.value ?: emptyList()
            if (entries.isEmpty()) {
                Snackbar.make(b.root, "Нет данных для экспорта", Snackbar.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_WRITE)
            } else {
                performExport()
            }
        }

        b.btnArchive.setOnClickListener {
            vm.loadArchiveDates()
            vm.archiveDates.observe(viewLifecycleOwner) { showArchiveDialog(it) }
        }

        b.btnBackToToday.setOnClickListener { vm.backToToday() }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_WRITE) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
                performExport()
            else
                Snackbar.make(b.root, "Нет разрешения на запись файлов", Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun performExport() {
        val entries = vm.entries.value ?: emptyList()
        val date    = vm.selectedDate.value ?: vm.currentDate
        val result  = MarkdownExporter.export(requireContext(), date, entries)
        Snackbar.make(b.root,
            if (result != null) "Сохранено: $result" else "Ошибка при сохранении",
            Snackbar.LENGTH_LONG).show()
    }

    // ---- Вспомогательные диалоги ----

    /**
     * Диалог состояния дизеля за граничный период смены [periodStart, periodEnd]
     * (от начала смены до первого движения, либо от последней кнопки до конца смены).
     * onAnswer(dieselOff, changeAt) — dieselOff соответствует состоянию у границы periodEnd,
     * changeAt (если не null) — момент смены состояния внутри периода.
     */
    private fun showDieselPeriodDialog(
        title: String, periodStart: Long, periodEnd: Long,
        onAnswer: (dieselOff: Boolean, changeAt: Long?) -> Unit
    ) {
        val db = DialogDieselPeriodBinding.inflate(layoutInflater)
        db.tvPeriod.text = "${TimeUtils.formatTime(periodStart)} — ${TimeUtils.formatTime(periodEnd)}"
        var changeAtMs = (periodStart + periodEnd) / 2

        fun changeTimeVisible() =
            db.rgDiesel.checkedRadioButtonId == R.id.rbOffThenOn ||
            db.rgDiesel.checkedRadioButtonId == R.id.rbOnThenOff

        fun refreshChangeButton() {
            db.btnChangeTime.visibility = if (changeTimeVisible()) View.VISIBLE else View.GONE
            db.btnChangeTime.text = "Время смены состояния: ${TimeUtils.formatTime(changeAtMs)}"
        }
        refreshChangeButton()
        db.rgDiesel.setOnCheckedChangeListener { _, _ -> refreshChangeButton() }

        db.btnChangeTime.setOnClickListener {
            val cal = Calendar.getInstance(TimeUtils.MSK).apply { timeInMillis = changeAtMs }
            TimePickerDialog(requireContext(), { _, h, m ->
                val picked = Calendar.getInstance(TimeUtils.MSK).apply {
                    timeInMillis = periodStart
                    set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m)
                    set(Calendar.SECOND, 0);      set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                changeAtMs = picked.coerceIn(periodStart, periodEnd)
                refreshChangeButton()
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show()
        }

        AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setView(db.root)
            .setCancelable(false)
            .setPositiveButton("Ок") { _, _ ->
                val dieselOff = when (db.rgDiesel.checkedRadioButtonId) {
                    R.id.rbOff, R.id.rbOnThenOff -> true
                    else                          -> false // rbOn, rbOffThenOn
                }
                onAnswer(dieselOff, if (changeTimeVisible()) changeAtMs else null)
            }
            .show()
    }

    /** Подпарки видны только когда их родитель — текущий открытый основной парк. */
    private fun visibleParks(): List<ParkLocation> {
        val openMainName = (vm.entries.value ?: emptyList())
            .firstOrNull { !it.isSubPark && it.endTime == -1L }?.location
        return PARK_LIST.filter { loc -> !loc.isSubPark || loc.parentName == openMainName }
    }

    /** Выбор места работы; при необходимости — диалог пути и/или функции. */
    private fun pickLocation(items: List<ParkLocation>, onPicked: (ParkLocation) -> Unit) {
        showParkPickerDialog(items) { park ->
            if (!park.requiresFunction) {
                onPicked(park)
            } else {
                showSneDialog(park) { composedName -> onPicked(park.copy(name = composedName)) }
            }
        }
    }

    private fun showParkPickerDialog(items: List<ParkLocation>, onPick: (ParkLocation) -> Unit) {
        val parkAdapter = object : ArrayAdapter<ParkLocation>(requireContext(), android.R.layout.simple_list_item_1, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent) as TextView
                val park = getItem(position)!!
                if (park.isSubPark) {
                    view.text = "    ↳ ${park.name}"
                    view.setTypeface(null, android.graphics.Typeface.ITALIC)
                    view.setTextColor(ContextCompat.getColor(context, R.color.subpark_text))
                } else {
                    view.text = park.name
                    view.setTypeface(null, android.graphics.Typeface.NORMAL)
                }
                return view
            }
        }
        AlertDialog.Builder(requireContext())
            .setTitle("Выберите место работы")
            .setAdapter(parkAdapter) { _, which -> onPick(items[which]) }
            .setNegativeButton("Отмена", null).show()
    }

    /** Диалог выбора пути(ей) и функции (Вывод/Подача) для СНЭ. */
    private fun showSneDialog(park: ParkLocation, onConfirm: (String) -> Unit) {
        val db = DialogSneSelectionBinding.inflate(layoutInflater)
        db.tvPathLabel.visibility = if (park.paths.isEmpty()) View.GONE else View.VISIBLE
        db.layoutPaths.visibility = if (park.paths.isEmpty()) View.GONE else View.VISIBLE
        val boxes = park.paths.map { path ->
            CheckBox(requireContext()).apply {
                text = "Путь $path"
                textSize = 16f
                minHeight = (48 * resources.displayMetrics.density).toInt()
                db.layoutPaths.addView(this)
            }
        }
        boxes.firstOrNull()?.isChecked = true

        // Какие пути нельзя отмечать вместе: на Северной (allowMultiPath = false) — никакие;
        // в Парке C путь 103 — только отдельно от 106/107 (ParkLocation.soloPaths)
        boxes.forEachIndexed { i, box ->
            box.setOnCheckedChangeListener { _, checked ->
                if (!checked) return@setOnCheckedChangeListener
                val solo = !park.allowMultiPath || park.paths[i] in park.soloPaths
                boxes.forEachIndexed { j, other ->
                    if (j != i && (solo || park.paths[j] in park.soloPaths)) other.isChecked = false
                }
            }
        }

        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(if (park.paths.isEmpty()) "Функция — ${park.name}" else "Выбор пути — ${park.name}")
            .setView(db.root)
            .setPositiveButton("Ок", null)
            .setNegativeButton("Отмена", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val selectedPaths = park.paths.filterIndexed { i, _ -> boxes[i].isChecked }
                if (park.paths.isNotEmpty() && selectedPaths.isEmpty()) {
                    Snackbar.make(b.root, "Выберите хотя бы один путь", Snackbar.LENGTH_SHORT).show()
                } else {
                    val func = when (db.rgFunction.checkedRadioButtonId) {
                        R.id.rbPodacha -> "Подача"
                        R.id.rbBoth    -> "Вывод и Подача"
                        else            -> "Вывод"
                    }
                    val paths = selectedPaths.joinToString(", ")
                    // СНЭ: «СНЭ-4 п.13 (Вывод)»; пути Парка C: «Путь 106, 107 (Вывод)» (см. ParkLocation.pathLabel)
                    val place = when {
                        selectedPaths.isEmpty() -> park.name
                        park.pathLabel != null -> "${park.pathLabel} $paths"
                        else -> "${park.name} п.$paths"
                    }
                    onConfirm("$place ($func)")
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun showArchiveDialog(dates: List<String>) {
        if (dates.isEmpty()) { Snackbar.make(b.root, "Архив пуст", Snackbar.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(requireContext())
            .setTitle("Архив смен")
            .setItems(dates.toTypedArray()) { _, which -> vm.selectArchiveDate(dates[which]) }
            .setNegativeButton("Отмена", null).show()
        vm.archiveDates.removeObservers(viewLifecycleOwner)
    }

    // ---- Редактор записи ----

    private fun showEditDialog(original: WorkEntry) {
        val db = DialogEditEntryBinding.inflate(layoutInflater)
        var edited = original.copy()

        fun refresh() {
            db.btnEditLocation.text  = edited.location
            db.btnEditStartTime.text = TimeUtils.formatTime(edited.startTime)
            db.btnEditEndTime.text   = if (edited.endTime == -1L) "не завершено"
                                       else TimeUtils.formatTime(edited.endTime)
        }
        refresh()

        db.btnEditLocation.setOnClickListener {
            pickLocation(PARK_LIST) { park ->
                edited = edited.copy(location = park.name, isSubPark = park.isSubPark,
                                     parentEntryId = if (park.isSubPark) original.parentEntryId else null)
                refresh()
            }
        }

        fun timePicker(currentMs: Long, onPicked: (Long) -> Unit) {
            val cal = Calendar.getInstance(TimeUtils.MSK).apply { timeInMillis = currentMs }
            TimePickerDialog(requireContext(), { _, h, m ->
                val newCal = Calendar.getInstance(TimeUtils.MSK).apply {
                    timeInMillis = currentMs
                    set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m)
                    set(Calendar.SECOND, 0);      set(Calendar.MILLISECOND, 0)
                }
                onPicked(newCal.timeInMillis)
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show()
        }

        db.btnEditStartTime.setOnClickListener {
            timePicker(edited.startTime) { edited = edited.copy(startTime = it); refresh() }
        }
        db.btnEditEndTime.setOnClickListener {
            if (edited.endTime == -1L) return@setOnClickListener
            timePicker(edited.endTime) { edited = edited.copy(endTime = it); refresh() }
        }

        AlertDialog.Builder(requireContext())
            .setTitle("Редактировать запись")
            .setView(db.root)
            .setPositiveButton("Сохранить") { _, _ -> vm.updateEntry(edited) }
            .setNegativeButton("Отмена", null).show()
    }

    // ---- Итоги смены ----

    private fun updateSummary() {
        val entries = vm.entries.value ?: return
        val totalOff  = entries.sumOf { it.idleTimesOff.sumHours() }
        val totalOn   = entries.sumOf { it.idleTimesOn.sumHours() }
        val totalIdle = totalOff + totalOn
        val cleanWork = 12.0 - totalIdle
        b.tvSummaryTotal.text   = "12.0"
        b.tvSummaryIdle.text    = String.format("%.1f", totalIdle)
        b.tvSummaryIdleOff.text = String.format("%.1f", totalOff)
        b.tvSummaryIdleOn.text  = String.format("%.1f", totalOn)
        b.tvSummaryClean.text   = String.format("%.1f", cleanWork)
    }

    // ---- Анимации таймера ----

    /**
     * 19-я минута: алая панель мерно «дышит» раз в секунду (алый ↔ тёмно-алый) — мигание глаз
     * ловит лучше ровного цвета. Вне предупреждения — обычный фон панели.
     */
    private fun setWarningPulse(on: Boolean) {
        if (on == (pulseAnimator != null)) return
        pulseAnimator?.cancel()
        pulseAnimator = null
        if (!on) {
            b.cardTimer.setCardBackgroundColor(ContextCompat.getColor(requireContext(), R.color.timer_normal))
            return
        }
        pulseAnimator = ValueAnimator.ofArgb(
            ContextCompat.getColor(requireContext(), R.color.timer_warning),
            ContextCompat.getColor(requireContext(), R.color.timer_warning_dim)
        ).apply {
            duration = 500
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { _b?.cardTimer?.setCardBackgroundColor(it.animatedValue as Int) }
            start()
        }
    }

    /** «Начало стоянки»: рамка таймера на мгновение загорается зелёным — подтверждение без взгляда на цифры. */
    private fun flashTimerBorder() {
        val dp = resources.displayMetrics.density
        val from = ContextCompat.getColor(requireContext(), R.color.ui_success)
        val to = ContextCompat.getColor(requireContext(), R.color.ui_outline)
        ValueAnimator.ofArgb(from, to).apply {
            duration = 900
            addUpdateListener {
                val card = _b?.cardTimer ?: return@addUpdateListener
                card.strokeColor = it.animatedValue as Int
                card.strokeWidth = ((1 + 2 * (1 - it.animatedFraction)) * dp).toInt()
            }
            start()
        }
    }

    /**
     * Место таймера: после «Окончания смены» там показываются итоги смены — экран без прокрутки,
     * отдельного места под них нет, а таймер после конца смены не нужен. Если снова начата
     * стоянка — возвращается таймер.
     */
    private fun updateTimerSlot() {
        val showSummary = vm.shiftFinished.value == true && vm.isParkingActive.value != true
        b.layoutSummary.visibility = if (showSummary) View.VISIBLE else View.GONE
        b.cardTimer.visibility = if (showSummary) View.INVISIBLE else View.VISIBLE
    }

    /** Двухбуквенный день недели: «14.10.2026» → «Ср». */
    private fun weekdayOf(date: String): String = runCatching {
        java.time.LocalDate.parse(date, java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))
            .dayOfWeek.let { arrayOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")[it.value - 1] }
    }.getOrDefault("")

    // ---- Батарея ----

    /** Цвет по уровню (UI_REDESIGN.md, 2.2): > 40% зелёный, 20–40% жёлтый, < 20% красный. */
    private fun updateBatteryIndicator(percent: Int) {
        b.batteryBar.progress = percent
        b.batteryBar.setIndicatorColor(ContextCompat.getColor(requireContext(), when {
            percent > 40  -> R.color.battery_high
            percent >= 20 -> R.color.battery_mid
            else          -> R.color.battery_low
        }))
    }
}
