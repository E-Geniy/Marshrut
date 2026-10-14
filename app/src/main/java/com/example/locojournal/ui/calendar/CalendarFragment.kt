package com.example.locojournal.ui.calendar

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.example.locojournal.R
import com.example.locojournal.data.model.DayType
import com.example.locojournal.databinding.FragmentCalendarBinding
import com.example.locojournal.databinding.ItemDayTypeChoiceBinding
import com.example.locojournal.ui.main.MainActivity
import com.example.locojournal.utils.parseColorSafe
import com.google.android.material.snackbar.Snackbar

class CalendarFragment : Fragment() {

    private var _b: FragmentCalendarBinding? = null
    private val b get() = _b!!

    private val vm: CalendarViewModel by viewModels()
    private lateinit var adapter: CalendarDayAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _b = FragmentCalendarBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = CalendarDayAdapter(
            onDayClick = { cell -> handleDayTap(cell) },
            onDayLongClick = { cell -> showDayTypeDialog(cell) }
        )
        b.rvDays.adapter = adapter

        b.btnPrevMonth.setOnClickListener { vm.prevMonth() }
        b.btnNextMonth.setOnClickListener { vm.nextMonth() }

        vm.displayedMonth.observe(viewLifecycleOwner) { month ->
            b.tvMonthYear.text = "${MONTH_NAMES[month.monthValue - 1]} ${month.year}"
        }
        vm.cells.observe(viewLifecycleOwner) { adapter.submitList(it) }
        vm.summary.observe(viewLifecycleOwner) { renderSummary(it) }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }

    private fun renderSummary(summary: MonthSummary) {
        b.layoutSummary.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())
        summary.counts.forEach { (type, count) ->
            val row = inflater.inflate(R.layout.item_day_type_choice, b.layoutSummary, false)
            val binding = ItemDayTypeChoiceBinding.bind(row)
            tintDot(binding.colorDot, type.colorHex)
            binding.tvLabel.text = "${type.letter} — ${type.fullName}: $count дн."
            b.layoutSummary.addView(row)
        }
        val dp = resources.displayMetrics.density
        b.layoutSummary.addView(View(requireContext()).apply {
            setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.ui_outline))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (1 * dp).toInt())
                .apply { setMargins((16 * dp).toInt(), (4 * dp).toInt(), (16 * dp).toInt(), (4 * dp).toInt()) }
        })
        val totalRow = TextView(requireContext()).apply {
            text = "Отработано за месяц: ${summary.accountedHours} ч"
            minHeight = (48 * dp).toInt()
            gravity = Gravity.CENTER_VERTICAL
            setPadding((16 * dp).toInt(), 0, (16 * dp).toInt(), 0)
            textSize = 16f
            setTextColor(ContextCompat.getColor(requireContext(), R.color.ui_on_surface))
            setTypeface(null, Typeface.BOLD)
        }
        b.layoutSummary.addView(totalRow)
    }

    /**
     * Короткий тап — «два входа, одна сущность» (prompt.md, раздел 3): ведёт в смену за дату,
     * поведение зависит от состояния дня. Выходной/отсыпной и т.п. — маршрут не предполагается,
     * будущий рабочий — только план (создавать нечего), сегодня/прошлый рабочий — открыть/создать смену.
     */
    private fun handleDayTap(cell: CalendarDayCell) {
        val type = vm.dayTypes.value?.firstOrNull { it.letter == cell.letter }
        val label = "${cell.letter} — ${type?.fullName ?: cell.letter}, ${cell.date}"
        when {
            type?.isWorkDay != true ->
                Snackbar.make(b.root, label, Snackbar.LENGTH_SHORT).show()
            cell.isFuture ->
                Snackbar.make(b.root, "Плановая смена: $label", Snackbar.LENGTH_SHORT).show()
            else ->
                (requireActivity() as MainActivity).openShift(cell.date)
        }
    }

    private fun showDayTypeDialog(cell: CalendarDayCell) {
        val types = vm.dayTypes.value ?: return
        val typeAdapter = object : ArrayAdapter<DayType>(requireContext(), R.layout.item_day_type_choice, types) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_day_type_choice, parent, false)
                val binding = ItemDayTypeChoiceBinding.bind(view)
                val type = getItem(position)!!
                tintDot(binding.colorDot, type.colorHex)
                binding.tvLabel.text = "${type.letter} — ${type.fullName}"
                return view
            }
        }
        val builder = AlertDialog.Builder(requireContext())
            .setTitle(cell.date)
            .setAdapter(typeAdapter) { _, which -> vm.setOverride(cell.date, types[which].letter) }
            .setNegativeButton("Отмена", null)
        if (cell.isOverridden) {
            builder.setNeutralButton("Сбросить (по циклу)") { _, _ -> vm.clearOverride(cell.date) }
        }
        builder.show()
    }

    private fun tintDot(dot: View, colorHex: String) {
        (dot.background.mutate() as GradientDrawable).setColor(parseColorSafe(colorHex))
    }

    companion object {
        val MONTH_NAMES = listOf(
            "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
            "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
        )
    }
}
