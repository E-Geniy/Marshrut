package com.example.locojournal.ui.calendar

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.locojournal.databinding.ItemCalendarDayBinding
import com.example.locojournal.utils.parseColorSafe

class CalendarDayAdapter(
    private val onDayClick: (CalendarDayCell) -> Unit,
    private val onDayLongClick: (CalendarDayCell) -> Unit
) : ListAdapter<CalendarDayCell, CalendarDayAdapter.VH>(DIFF) {

    inner class VH(private val b: ItemCalendarDayBinding) : RecyclerView.ViewHolder(b.root) {

        fun bind(cell: CalendarDayCell) {
            if (cell.isBlank) {
                b.root.visibility = View.INVISIBLE
                b.root.setOnClickListener(null)
                b.root.setOnLongClickListener(null)
                return
            }
            b.root.visibility = View.VISIBLE
            b.tvDayNumber.text = cell.dayOfMonth.toString()
            b.tvDayLetter.text = cell.letter

            // Факт — сплошная рамка, прогноз по циклу — пунктир. Критерий тот же, что и раньше
            // (isFuture), поменялось только оформление: вместо полупрозрачности — тип рамки.
            b.cellBg.bind(parseColorSafe(cell.colorHex), isForecast = cell.isFuture, isToday = cell.isToday)

            b.root.setOnClickListener { onDayClick(cell) }
            b.root.setOnLongClickListener { onDayLongClick(cell); true }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemCalendarDayBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position))

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<CalendarDayCell>() {
            override fun areItemsTheSame(a: CalendarDayCell, b: CalendarDayCell) = a.date == b.date
            override fun areContentsTheSame(a: CalendarDayCell, b: CalendarDayCell) = a == b
        }
    }
}
