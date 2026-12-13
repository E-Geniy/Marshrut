package com.example.locojournal.ui.settings

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.GridLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.example.locojournal.R
import com.example.locojournal.data.db.AppDatabase
import com.example.locojournal.data.repository.DiagnosticsRepository
import com.example.locojournal.data.repository.JournalRepository
import kotlinx.coroutines.launch
import com.example.locojournal.data.model.DayType
import com.example.locojournal.data.model.DefaultCalendarData
import com.example.locojournal.data.model.ShiftFieldRequirements
import com.example.locojournal.databinding.DialogEditDayTypeBinding
import com.example.locojournal.databinding.FragmentSettingsBinding
import com.example.locojournal.databinding.ItemDayTypeChoiceBinding
import com.example.locojournal.utils.CycleCalculator
import com.example.locojournal.utils.ParkingAlarm
import com.example.locojournal.utils.ParkingReminder
import com.example.locojournal.utils.UiPrefs
import com.example.locojournal.ui.main.MainActivity
import com.example.locojournal.utils.parseColorSafe
import com.google.android.material.chip.Chip
import java.time.LocalDate

class SettingsFragment : Fragment() {

    private var _b: FragmentSettingsBinding? = null
    private val b get() = _b!!

    private val vm: SettingsViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _b = FragmentSettingsBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        b.btnAnchorDate.setOnClickListener { showAnchorDatePicker() }
        b.btnAddCycleDay.setOnClickListener { showAddCycleDayDialog() }

        vm.settings.observe(viewLifecycleOwner) { settings ->
            settings ?: return@observe
            b.btnAnchorDate.text = settings.anchorDate
            renderCycleChips(cycleLetters(settings.cycleLetters), vm.dayTypes.value ?: emptyList())
        }
        vm.dayTypes.observe(viewLifecycleOwner) { types ->
            renderTypesList(types)
            vm.settings.value?.let { renderCycleChips(cycleLetters(it.cycleLetters), types) }
        }

        setupRequirementSwitch(b.swRequireComposer) { it.copy(requireComposer = !it.requireComposer) }
        setupRequirementSwitch(b.swRequireReception) { it.copy(requireReceptionTime = !it.requireReceptionTime) }
        setupRequirementSwitch(b.swRequireHandover) { it.copy(requireHandoverTime = !it.requireHandoverTime) }
        setupRequirementSwitch(b.swRequireFuel) { it.copy(requireFuelHandedLiters = !it.requireFuelHandedLiters) }

        setupParkingAlarm()
        b.btnFindSplitShifts.setOnClickListener { showSplitShifts() }

        b.swMaze.isChecked = UiPrefs.isMazeEnabled(requireContext())
        b.swMaze.setOnCheckedChangeListener { _, on ->
            UiPrefs.setMazeEnabled(requireContext(), on)
            (requireActivity() as MainActivity).updateMaze()
        }

        val versionName = requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName
        b.tvVersion.text = "v$versionName"

        vm.shiftRequirements.observe(viewLifecycleOwner) { req ->
            req ?: return@observe
            b.swRequireComposer.isChecked = req.requireComposer
            b.swRequireReception.isChecked = req.requireReceptionTime
            b.swRequireHandover.isChecked = req.requireHandoverTime
            b.swRequireFuel.isChecked = req.requireFuelHandedLiters
        }
    }

    // ---- Проверка данных ----

    private fun showSplitShifts() {
        val db = AppDatabase.getInstance(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            val workDate = JournalRepository(db).resolveWorkDate(System.currentTimeMillis())
            val found = DiagnosticsRepository(db).findSplitShifts(workDate)
            if (!isAdded) return@launch
            AlertDialog.Builder(requireContext())
                .setTitle(if (found.isEmpty()) "Раздвоенных смен нет" else "Найдено: ${found.size}")
                .setMessage(
                    if (found.isEmpty()) "Ночные смены, разорванные в полночь, не найдены."
                    else found.joinToString("\n\n") { "• $it" }
                )
                .setPositiveButton("OK", null)
                .show()
        }
    }

    // ---- Сигнал 19-й минуты стоянки ----

    /** Свой файл: доступ к нему держим постоянно (takePersistable), иначе после перезапуска он пропадёт. */
    private val pickAlarmFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        val ctx = requireContext()
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        ParkingAlarm.setCustomSound(ctx, uri, name ?: "Свой файл")
        renderAlarmSound()
    }

    private val pickAlarmRingtone = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        @Suppress("DEPRECATION")
        val uri = res.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            ?: return@registerForActivityResult
        val ctx = requireContext()
        val title = RingtoneManager.getRingtone(ctx, uri)?.getTitle(ctx) ?: "Мелодия будильника"
        ParkingAlarm.setCustomSound(ctx, uri, title)
        renderAlarmSound()
    }

    private fun setupParkingAlarm() {
        renderAlarmSound()
        b.btnAlarmNotifications.setOnClickListener { (requireActivity() as MainActivity).requestParkingNotifications() }
        b.btnAlarmExact.setOnClickListener { (requireActivity() as MainActivity).requestExactParkingAlarm() }
        b.btnAlarmTest.setOnClickListener { ParkingAlarm.play(requireContext()) }
        b.btnAlarmFile.setOnClickListener { pickAlarmFile.launch(arrayOf("audio/*")) }
        b.btnAlarmRingtone.setOnClickListener {
            pickAlarmRingtone.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_NOTIFICATION)
                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Сигнал 19-й минуты")
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, ParkingAlarm.customSoundUri(requireContext()))
            })
        }
        b.btnAlarmDefault.setOnClickListener {
            ParkingAlarm.setCustomSound(requireContext(), null, null)
            renderAlarmSound()
        }
    }

    private fun renderAlarmSound() {
        val title = ParkingAlarm.customSoundTitle(requireContext())
        b.tvAlarmSound.text = "Звук: ${title ?: "встроенный (бип-бип-бип)"}"
        b.btnAlarmDefault.visibility = if (title == null) View.GONE else View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        val ctx = requireContext()
        val notifications = if (ParkingReminder.notificationsEnabled(ctx)) "разрешены" else "выключены"
        val exact = if (ParkingReminder.canScheduleExactly(ctx)) "разрешён" else "не разрешён — сигнал может запоздать"
        b.tvAlarmPermissions.text = "Уведомления: $notifications\nТочный сигнал: $exact"
    }

    /** Переключатель сам решает новое значение через toggle(текущие) — не завязан на порядок isChecked/observe. */
    private fun setupRequirementSwitch(
        switch: com.google.android.material.materialswitch.MaterialSwitch,
        toggle: (ShiftFieldRequirements) -> ShiftFieldRequirements
    ) {
        switch.setOnClickListener {
            val current = vm.shiftRequirements.value ?: ShiftFieldRequirements()
            vm.saveShiftRequirements(toggle(current))
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }

    private fun cycleLetters(raw: String): List<String> =
        raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    // ---- Цикл смен ----

    private fun showAnchorDatePicker() {
        val current = vm.settings.value ?: return
        val date = LocalDate.parse(current.anchorDate, CycleCalculator.DATE_FMT)
        DatePickerDialog(requireContext(), { _, y, m, d ->
            val picked = LocalDate.of(y, m + 1, d)
            vm.saveAnchorDate(picked.format(CycleCalculator.DATE_FMT))
        }, date.year, date.monthValue - 1, date.dayOfMonth).show()
    }

    private fun renderCycleChips(letters: List<String>, types: List<DayType>) {
        b.chipGroupCycle.removeAllViews()
        val dp = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(requireContext(), R.color.ui_on_surface)
        val surface = ContextCompat.getColor(requireContext(), R.color.ui_surface)
        letters.forEachIndexed { index, letter ->
            val type = types.firstOrNull { it.letter == letter }
            // Как ячейки календаря: заливка — цвет типа ~25% поверх surface, рамка — полный цвет
            val typeColor = parseColorSafe(type?.colorHex ?: "#9E9E9E")
            val chip = Chip(requireContext()).apply {
                text = letter
                textSize = 16f
                setTextColor(onSurface)
                chipMinHeight = 44 * dp
                chipBackgroundColor = ColorStateList.valueOf(
                    ColorUtils.compositeColors(ColorUtils.setAlphaComponent(typeColor, 64), surface))
                chipStrokeColor = ColorStateList.valueOf(typeColor)
                chipStrokeWidth = 1.5f * dp
                isCloseIconVisible = true
                closeIconTint = ColorStateList.valueOf(onSurface)
                // Крестик: поля 6 + иконка 20 + поля 14 = зона нажатия 40dp (раздел 4).
                // Поля вокруг буквы ужаты, чтобы 4 дня цикла влезали в одну строку на 360dp.
                chipStartPadding = 4 * dp
                textStartPadding = 6 * dp
                textEndPadding = 0f
                closeIconSize = 20 * dp
                closeIconStartPadding = 6 * dp
                closeIconEndPadding = 14 * dp
                closeIconContentDescription = "Убрать $letter из цикла"
                setOnCloseIconClickListener {
                    val updated = letters.toMutableList().also { it.removeAt(index) }
                    vm.saveCycle(updated)
                }
            }
            b.chipGroupCycle.addView(chip)
        }
    }

    private fun showAddCycleDayDialog() {
        val cycleTypes = (vm.dayTypes.value ?: emptyList()).filter { it.isCycleType }
        if (cycleTypes.isEmpty()) return
        val typeAdapter = dayTypeArrayAdapter(cycleTypes)
        AlertDialog.Builder(requireContext())
            .setTitle("Добавить день в цикл")
            .setAdapter(typeAdapter) { _, which ->
                val current = vm.settings.value?.let { cycleLetters(it.cycleLetters) } ?: emptyList()
                vm.saveCycle(current + cycleTypes[which].letter)
            }
            .setNegativeButton("Отмена", null).show()
    }

    // ---- Справочник типов дня ----

    private fun renderTypesList(types: List<DayType>) {
        b.layoutTypes.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())
        types.forEach { type ->
            val row = inflater.inflate(R.layout.item_day_type_choice, b.layoutTypes, false)
            val binding = ItemDayTypeChoiceBinding.bind(row)
            tintDot(binding.colorDot, type.colorHex)
            binding.tvLabel.text = "${type.letter} — ${type.fullName}"
            row.setOnClickListener { showEditTypeDialog(type) }
            b.layoutTypes.addView(row)
        }
    }

    private fun showEditTypeDialog(type: DayType) {
        val db = DialogEditDayTypeBinding.inflate(layoutInflater)
        db.etFullName.setText(type.fullName)

        var selectedColor = type.colorHex
        val swatches = mutableListOf<Pair<String, View>>()
        val strokeColor = themeColor(android.R.attr.textColorPrimary)
        val strokeWidth = (3 * resources.displayMetrics.density).toInt()
        val swatchSize = (36 * resources.displayMetrics.density).toInt()
        val swatchMargin = (6 * resources.displayMetrics.density).toInt()

        fun refreshSelection() {
            swatches.forEach { (hex, view) ->
                val bg = view.background.mutate() as GradientDrawable
                bg.setStroke(if (hex == selectedColor) strokeWidth else 0, strokeColor)
            }
        }

        DefaultCalendarData.COLOR_PALETTE.forEach { hex ->
            val swatch = View(requireContext()).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    width = swatchSize; height = swatchSize
                    setMargins(swatchMargin, swatchMargin, swatchMargin, swatchMargin)
                }
                background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_color_dot)!!.mutate()
                (background as GradientDrawable).setColor(parseColorSafe(hex))
                setOnClickListener { selectedColor = hex; refreshSelection() }
            }
            db.gridColors.addView(swatch)
            swatches.add(hex to swatch)
        }
        refreshSelection()

        AlertDialog.Builder(requireContext())
            .setTitle("${type.letter} — тип дня")
            .setView(db.root)
            .setPositiveButton("Сохранить") { _, _ ->
                val name = db.etFullName.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: type.fullName
                vm.saveType(type.copy(fullName = name, colorHex = selectedColor))
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    // ---- Вспомогательное ----

    private fun dayTypeArrayAdapter(types: List<DayType>) =
        object : ArrayAdapter<DayType>(requireContext(), R.layout.item_day_type_choice, types) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_day_type_choice, parent, false)
                val binding = ItemDayTypeChoiceBinding.bind(view)
                val type = getItem(position)!!
                tintDot(binding.colorDot, type.colorHex)
                binding.tvLabel.text = "${type.letter} — ${type.fullName}"
                return view
            }
        }

    private fun tintDot(dot: View, colorHex: String) {
        (dot.background.mutate() as GradientDrawable).setColor(parseColorSafe(colorHex))
    }

    private fun themeColor(attr: Int): Int {
        val tv = TypedValue()
        requireContext().theme.resolveAttribute(attr, tv, true)
        return tv.data
    }
}
