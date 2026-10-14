package com.example.locojournal.ui.shift

import android.app.TimePickerDialog
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.example.locojournal.R
import com.example.locojournal.data.model.Route
import com.example.locojournal.data.model.fuelConsumptionKg
import com.example.locojournal.data.model.fuelConsumptionLiters
import com.example.locojournal.data.model.Shift
import com.example.locojournal.databinding.DialogEditRouteBinding
import com.example.locojournal.databinding.FragmentShiftBinding
import com.example.locojournal.databinding.ItemRouteRowBinding
import com.example.locojournal.utils.CycleCalculator
import com.example.locojournal.utils.TimeUtils
import com.example.locojournal.utils.parseColorSafe
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Экран одной смены — fragment поверх той же MainActivity (не отдельная Activity!),
 * иначе экран «Маршрут» уйдёт в STOPPED и таймер/бип на 19-й минуте перестанут работать
 * пока форма открыта (см. todo.md). Два входа: тап по дню в календаре и иконка на «Маршруте» —
 * ведут сюда же (findOrCreate по дате).
 */
class ShiftFragment : Fragment() {

    private var _b: FragmentShiftBinding? = null
    private val b get() = _b!!

    private val vm: ShiftViewModel by viewModels()
    private lateinit var date: String
    private var currentShift: Shift? = null
    private var currentPrimaryRoute: Route? = null

    /** Поля с уже подключённым слушателем автосохранения — чтобы не переподписываться при каждом обновлении LiveData. */
    private val attachedListenerViewIds = mutableSetOf<Int>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _b = FragmentShiftBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        date = requireArguments().getString(ARG_DATE)!!
        b.tvTitle.text = "Смена — $date"

        b.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        b.btnAddRoute.setOnClickListener { showEditRouteDialog(null) }

        b.btnReceptionTime.setOnClickListener {
            pickTime(currentShift?.receptionEndTime) { t ->
                vm.updateShift((currentShift ?: Shift(date = date)).copy(receptionEndTime = t))
            }
        }
        b.btnHandoverTime.setOnClickListener {
            pickTime(currentShift?.handoverEndTime) { picked ->
                // Ночная смена переходит через полночь: TimePickerDialog всегда ставит время на
                // дату самой смены, поэтому «сдача 05:00» после «приёмка 18:18» осела бы РАНЬШЕ
                // приёмки в рамках одних суток. Если выбранное время суток не позже приёмки —
                // значит сдача фактически на следующий календарный день, сдвигаем на +24 часа (БАГ-2).
                val reception = currentShift?.receptionEndTime
                val t = if (reception != null && picked <= reception) picked + ONE_DAY_MS else picked
                vm.updateShift((currentShift ?: Shift(date = date)).copy(handoverEndTime = t))
            }
        }

        vm.setDate(date)
        vm.ensureShift(date)

        vm.dayType.observe(viewLifecycleOwner) { type ->
            b.tvDayType.text = if (type != null) "${type.letter} — ${type.fullName}" else ""
            (b.dayTypeDot.background.mutate() as GradientDrawable).setColor(parseColorSafe(type?.colorHex ?: "#9E9E9E"))
        }
        vm.shift.observe(viewLifecycleOwner) { shift ->
            currentShift = shift
            renderShift(shift)
        }
        vm.routes.observe(viewLifecycleOwner) { routes ->
            routes.firstOrNull()?.let { bindPrimaryRoute(it) }
            renderExtraRoutes(routes.drop(1))
        }
        vm.composerSuggestions.observe(viewLifecycleOwner) { suggestions ->
            b.etComposer.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, suggestions))
        }
        vm.locomotiveSeriesSuggestions.observe(viewLifecycleOwner) { suggestions ->
            b.etLocomotiveSeries.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, suggestions))
        }
        vm.locomotiveNumberSuggestions.observe(viewLifecycleOwner) { suggestions ->
            b.etLocomotiveNumber.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, suggestions))
        }
        vm.kpdSuggestions.observe(viewLifecycleOwner) { suggestions ->
            b.etKpd.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, suggestions))
        }
        vm.mpmeSuggestions.observe(viewLifecycleOwner) { suggestions ->
            b.etMpme.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, suggestions))
        }
        vm.report.observe(viewLifecycleOwner) { renderReport(it) }
    }

    private fun renderReport(report: ShiftReport) {
        b.tvReportIdleOff.text = TimeUtils.formatHours(report.idleOffHours)
        b.tvReportIdleOn.text  = TimeUtils.formatHours(report.idleOnHours)
        b.tvReportFuelLiters.text = report.fuelConsumptionLiters?.let { fmt(it) } ?: "—"
        b.tvReportFuelKg.text     = report.fuelConsumptionKg?.let { fmt(it) } ?: "—"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }

    /**
     * Подставляет значение (если оно реально отличается — не сбивая курсор) и подключает
     * автосохранение по потере фокуса ОДИН раз. onCommit каждый раз читает актуальные currentShift/
     * currentPrimaryRoute (а не то, что было захвачено в момент первой подписки) — иначе повторный
     * бинд после чужого изменения отката бы уже сохранённые соседние поля к их старому состоянию.
     */
    private fun bindAutoSaveField(editText: EditText, value: String, onCommit: (String) -> Unit) {
        if (editText.text?.toString() != value) editText.setText(value)
        if (editText.id !in attachedListenerViewIds) {
            attachedListenerViewIds.add(editText.id)
            editText.setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) onCommit(editText.text?.toString()?.trim().orEmpty())
            }
        }
    }

    private fun renderShift(shift: Shift?) {
        b.btnReceptionTime.text = "Приёмка: ${shift?.receptionEndTime?.let { TimeUtils.formatTime(it) } ?: "--:--"}"
        b.btnHandoverTime.text  = "Сдача: ${shift?.handoverEndTime?.let { TimeUtils.formatTime(it) } ?: "--:--"}"

        val reception = shift?.receptionEndTime
        val handover  = shift?.handoverEndTime
        // Здесь — факт (сдача − приёмка), внутренний расчёт смены. Фиксированный час обеда сюда
        // НЕ применяется — в месячном учёте (см. CalendarViewModel) каждая завершённая смена
        // считается плоско за 11 часов, а не как сумма таких внутренних фактов.
        b.tvHours.text = if (reception != null && handover != null && handover > reception) {
            "Отработано: ${fmt(TimeUtils.msToHoursRounded(handover - reception))} ч"
        } else "Отработано: —"

        bindAutoSaveField(b.etComposer, shift?.composer ?: "") { text ->
            vm.updateShift((currentShift ?: Shift(date = date)).copy(composer = text.ifEmpty { null }))
        }
    }

    private fun bindPrimaryRoute(route: Route) {
        currentPrimaryRoute = route

        bindAutoSaveField(b.etLocomotiveSeries, route.locomotiveSeries ?: "") { text ->
            vm.updateRoute((currentPrimaryRoute ?: route).copy(locomotiveSeries = text.ifEmpty { null }))
        }
        bindAutoSaveField(b.etLocomotiveNumber, route.locomotiveNumber ?: "") { text ->
            vm.updateRoute((currentPrimaryRoute ?: route).copy(locomotiveNumber = text.ifEmpty { null }))
        }
        bindAutoSaveField(b.etKpd, route.kpd ?: "") { text ->
            vm.updateRoute((currentPrimaryRoute ?: route).copy(kpd = text.ifEmpty { null }))
        }
        bindAutoSaveField(b.etMpme, route.mpme ?: "") { text ->
            vm.updateRoute((currentPrimaryRoute ?: route).copy(mpme = text.ifEmpty { null }))
        }
        bindAutoSaveField(b.etReceivedLiters, route.fuelReceivedLiters?.let { fmt(it) } ?: "") { text ->
            vm.updateRoute((currentPrimaryRoute ?: route).copy(fuelReceivedLiters = text.toDoubleOrNullRu()))
        }
        bindAutoSaveField(b.etReceivedKg, route.fuelReceivedKg?.let { fmt(it) } ?: "") { text ->
            vm.updateRoute((currentPrimaryRoute ?: route).copy(fuelReceivedKg = text.toDoubleOrNullRu()))
        }
        bindAutoSaveField(b.etServicedLiters, route.fuelServicedLiters?.let { fmt(it) } ?: "") { text ->
            vm.updateRoute((currentPrimaryRoute ?: route).copy(fuelServicedLiters = text.toDoubleOrNullRu()))
        }
        bindAutoSaveField(b.etServicedKg, route.fuelServicedKg?.let { fmt(it) } ?: "") { text ->
            vm.updateRoute((currentPrimaryRoute ?: route).copy(fuelServicedKg = text.toDoubleOrNullRu()))
        }
        bindAutoSaveField(b.etHandedLiters, route.fuelHandedLiters?.let { fmt(it) } ?: "") { text ->
            vm.updateRoute((currentPrimaryRoute ?: route).copy(fuelHandedLiters = text.toDoubleOrNullRu()))
        }
        bindAutoSaveField(b.etHandedKg, route.fuelHandedKg?.let { fmt(it) } ?: "") { text ->
            vm.updateRoute((currentPrimaryRoute ?: route).copy(fuelHandedKg = text.toDoubleOrNullRu()))
        }

        b.tvConsumption.text = consumptionLabel(route)
    }

    /** Заметная строка «Расход: X л[, Y кг]», в том же стиле, что и «Отработано: X ч». */
    private fun consumptionLabel(route: Route): String {
        val litersText = route.fuelConsumptionLiters?.let { "${fmt(it)} л" }
        val kgText = route.fuelConsumptionKg?.let { "${fmt(it)} кг" }
        val value = listOfNotNull(litersText, kgText).joinToString(", ").ifEmpty { "—" }
        return "Расход: $value"
    }

    private fun pickTime(current: Long?, onPicked: (Long) -> Unit) {
        val zone = ZoneId.of("Europe/Moscow")
        val localDate = LocalDate.parse(date, CycleCalculator.DATE_FMT)
        val base = current?.let { Instant.ofEpochMilli(it).atZone(zone) } ?: localDate.atStartOfDay(zone)
        TimePickerDialog(requireContext(), { _, h, m ->
            val picked = localDate.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
            onPicked(picked)
        }, base.hour, base.minute, true).show()
    }

    private fun renderExtraRoutes(routes: List<Route>) {
        b.layoutExtraRoutes.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())
        routes.forEach { route ->
            val row = inflater.inflate(R.layout.item_route_row, b.layoutExtraRoutes, false)
            val binding = ItemRouteRowBinding.bind(row)
            binding.tvLocomotive.text = "Локомотив: ${locomotiveLabel(route)}"
            binding.tvFuel.text = fuelSummary(route)
            row.setOnClickListener { showEditRouteDialog(route) }
            row.setOnLongClickListener {
                AlertDialog.Builder(requireContext())
                    .setTitle("Удалить маршрут?")
                    .setPositiveButton("Удалить") { _, _ -> vm.deleteRoute(route) }
                    .setNegativeButton("Отмена", null).show()
                true
            }
            b.layoutExtraRoutes.addView(row)
        }
    }

    private fun locomotiveLabel(route: Route): String {
        val series = route.locomotiveSeries?.takeUnless { it.isBlank() }
        val number = route.locomotiveNumber?.takeUnless { it.isBlank() }
        return listOfNotNull(series, number).joinToString(" ").ifEmpty { "—" }
    }

    private fun fuelSummary(route: Route): String {
        val parts = mutableListOf<String>()

        val recvL = route.fuelReceivedLiters
        val servL = route.fuelServicedLiters
        val handL = route.fuelHandedLiters
        if (recvL != null || servL != null || handL != null) {
            val bits = mutableListOf("принято ${recvL?.let { fmt(it) } ?: "—"}")
            servL?.let { bits.add("экипировано ${fmt(it)}") }
            bits.add("сдано ${handL?.let { fmt(it) } ?: "—"}")
            val consumption = route.fuelConsumptionLiters?.let { " — расход ${fmt(it)}" } ?: ""
            parts.add("л: ${bits.joinToString(", ")}$consumption")
        }

        val recvKg = route.fuelReceivedKg
        val servKg = route.fuelServicedKg
        val handKg = route.fuelHandedKg
        if (recvKg != null || servKg != null || handKg != null) {
            val bits = mutableListOf("принято ${recvKg?.let { fmt(it) } ?: "—"}")
            servKg?.let { bits.add("экипировано ${fmt(it)}") }
            bits.add("сдано ${handKg?.let { fmt(it) } ?: "—"}")
            val consumption = route.fuelConsumptionKg?.let { " — расход ${fmt(it)}" } ?: ""
            parts.add("кг: ${bits.joinToString(", ")}$consumption")
        }

        return if (parts.isEmpty()) "Топливо не заполнено" else parts.joinToString("; ")
    }

    private fun showEditRouteDialog(route: Route?) {
        val db = DialogEditRouteBinding.inflate(layoutInflater)
        db.etLocomotiveSeries.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, vm.locomotiveSeriesSuggestions.value ?: emptyList()))
        db.etLocomotiveNumber.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, vm.locomotiveNumberSuggestions.value ?: emptyList()))
        db.etKpd.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, vm.kpdSuggestions.value ?: emptyList()))
        db.etMpme.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, vm.mpmeSuggestions.value ?: emptyList()))

        db.etLocomotiveSeries.setText(route?.locomotiveSeries ?: "")
        db.etLocomotiveNumber.setText(route?.locomotiveNumber ?: "")
        db.etKpd.setText(route?.kpd ?: "")
        db.etMpme.setText(route?.mpme ?: "")
        db.etReceivedLiters.setText(route?.fuelReceivedLiters?.let { fmt(it) } ?: "")
        db.etReceivedKg.setText(route?.fuelReceivedKg?.let { fmt(it) } ?: "")
        db.etServicedLiters.setText(route?.fuelServicedLiters?.let { fmt(it) } ?: "")
        db.etServicedKg.setText(route?.fuelServicedKg?.let { fmt(it) } ?: "")
        db.etHandedLiters.setText(route?.fuelHandedLiters?.let { fmt(it) } ?: "")
        db.etHandedKg.setText(route?.fuelHandedKg?.let { fmt(it) } ?: "")

        AlertDialog.Builder(requireContext())
            .setTitle(if (route == null) "Новый маршрут" else "Маршрут")
            .setView(db.root)
            .setPositiveButton("Сохранить") { _, _ ->
                val edited = (route ?: Route(shiftDate = date)).copy(
                    locomotiveSeries = db.etLocomotiveSeries.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() },
                    locomotiveNumber = db.etLocomotiveNumber.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() },
                    kpd = db.etKpd.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() },
                    mpme = db.etMpme.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() },
                    fuelReceivedLiters = db.etReceivedLiters.text?.toString().toDoubleOrNullRu(),
                    fuelReceivedKg = db.etReceivedKg.text?.toString().toDoubleOrNullRu(),
                    fuelServicedLiters = db.etServicedLiters.text?.toString().toDoubleOrNullRu(),
                    fuelServicedKg = db.etServicedKg.text?.toString().toDoubleOrNullRu(),
                    fuelHandedLiters = db.etHandedLiters.text?.toString().toDoubleOrNullRu(),
                    fuelHandedKg = db.etHandedKg.text?.toString().toDoubleOrNullRu()
                )
                if (route == null) vm.insertRoute(edited) else vm.updateRoute(edited)
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)

    private fun String?.toDoubleOrNullRu(): Double? =
        this?.trim()?.replace(',', '.')?.takeUnless { it.isEmpty() }?.toDoubleOrNull()

    companion object {
        private const val ARG_DATE = "date"
        private const val ONE_DAY_MS = 24 * 60 * 60 * 1000L

        fun newInstance(date: String) = ShiftFragment().apply {
            arguments = bundleOf(ARG_DATE to date)
        }
    }
}
