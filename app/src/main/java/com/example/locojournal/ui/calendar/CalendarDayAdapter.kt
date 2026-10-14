package com.example.locojournal.ui.calendar

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.locojournal.databinding.ItemCalendarDayBinding
import com.example.locojournal.utils.darkerColor
import com.example.locojournal.utils.withAlpha
import com.google.android.material.color.MaterialColors

class CalendarDayAdapter(
    private val onDayClick: (CalendarDayCell) -> Unit,
    private val onDayLongClick: (CalendarDayCell) -> Unit
) : ListAdapter<CalendarDayCell, CalendarDayAdapter.VH>(DIFF) {

    inner class VH(private val b: ItemCalendarDayBinding) : RecyclerView.ViewHolder(b.root) {

        private val density = b.root.resources.displayMetrics.density
        private val normalStroke = (1.5f * density).toInt().coerceAtLeast(1)
        private val todayStroke = (3f * density).toInt()
        private val textColor = MaterialColors.getColor(b.root, android.R.attr.textColorPrimary)

        fun bind(cell: CalendarDayCell) {
            if (cell.isBlank) {
                b.root.visibility = View.INVISIBLE
                b.root.setOnClickListener(null)
                b.root.setOnLongClickListener(null)
                return
            }
            b.root.visibility = View.VISIBLE
            b.tvDayNumber.text = cell.dayOfMonth.toString()
            b.tvDayNumber.setTextColor(textColor)
            b.tvDayLetter.text = cell.letter
            b.tvDayLetter.setTextColor(textColor)

            val bg = b.bgTint.background.mutate() as GradientDrawable
            // Прогноз (будущее) — тускло; факт (прошедшее и сегодня) — на всю яркость.
            bg.setColor(withAlpha(cell.colorHex, if (cell.isFuture) 110 else 255))
            bg.setStroke(if (cell.isToday) todayStroke else normalStroke, darkerColor(cell.colorHex))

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
