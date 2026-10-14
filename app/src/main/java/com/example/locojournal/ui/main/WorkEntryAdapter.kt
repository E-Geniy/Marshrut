package com.example.locojournal.ui.main

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.locojournal.R
import com.example.locojournal.data.model.WorkEntry
import com.example.locojournal.databinding.ItemWorkEntryBinding
import com.example.locojournal.utils.TimeUtils
import com.example.locojournal.utils.toDisplaySpan

class WorkEntryAdapter(
    private val onEdit:   (WorkEntry) -> Unit,
    private val onDelete: (WorkEntry) -> Unit
) : ListAdapter<WorkEntry, WorkEntryAdapter.VH>(DIFF) {

    /**
     * Текущая строка — последняя запись без «Конца» (UI_REDESIGN.md, 2.4). Если открыты и парк,
     * и подпарк — текущим считается подпарк (он позже), основной парк остаётся обычной строкой.
     */
    private fun currentId(): Long? = currentList.lastOrNull { it.endTime == -1L }?.id

    /**
     * Первая/последняя строка и текущая зависят от всего списка, а DiffUtil перерисовывает только
     * изменившиеся записи — поэтому после обновления списка перерисовываем всё (строк немного).
     */
    fun submitEntries(list: List<WorkEntry>, onCommitted: () -> Unit) {
        submitList(list) {
            notifyItemRangeChanged(0, itemCount)
            onCommitted()
        }
    }

    inner class VH(private val b: ItemWorkEntryBinding) : RecyclerView.ViewHolder(b.root) {

        /** Новая запись мягко выезжает снизу, точка маршрута один раз вспыхивает — нажатие сработало. */
        fun playEnterAnimation() {
            val dp = b.root.resources.displayMetrics.density
            b.root.translationY = 24 * dp
            b.root.alpha = 0f
            b.root.animate().translationY(0f).alpha(1f).setDuration(300)
                .setInterpolator(DecelerateInterpolator()).start()
            b.routeLine.flash()
        }

        fun bind(entry: WorkEntry, position: Int) {
            val dp = b.root.context.resources.displayMetrics.density
            val isCurrent = entry.id == currentId()

            b.routeLine.isFirst = position == 0
            b.routeLine.isLast = position == itemCount - 1
            b.routeLine.isCurrent = isCurrent

            // Подпарк: отступ и курсив
            b.tvLocation.setPadding(if (entry.isSubPark) (10 * dp).toInt() else 0, 0, 0, 0)
            b.tvLocation.setTypeface(null, when {
                entry.isSubPark && isCurrent -> Typeface.BOLD_ITALIC
                entry.isSubPark              -> Typeface.ITALIC
                isCurrent                    -> Typeface.BOLD
                else                         -> Typeface.NORMAL
            })
            b.tvLocation.text = if (entry.isSubPark) "↳ ${entry.location}" else entry.location

            b.tvStart.text = TimeUtils.formatTime(entry.startTime)
            b.tvEnd.text   = TimeUtils.formatTime(entry.endTime)

            // Стоянки: жирный если > 20 мин, оранжевый если обед
            b.tvIdleOff.setTypeface(null, Typeface.NORMAL)
            b.tvIdleOff.text = entry.idleTimesOff.toDisplaySpan(entry.lunchTimeOff)

            b.tvIdleOn.setTypeface(null, Typeface.NORMAL)
            b.tvIdleOn.text = entry.idleTimesOn.toDisplaySpan(entry.lunchTimeOn)

            if (isCurrent) b.root.setBackgroundResource(R.drawable.bg_row_active) else b.root.background = null

            b.root.setOnClickListener     { onEdit(entry) }
            b.root.setOnLongClickListener { onDelete(entry); true }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemWorkEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position), position)

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<WorkEntry>() {
            override fun areItemsTheSame(a: WorkEntry, b: WorkEntry) = a.id == b.id
            override fun areContentsTheSame(a: WorkEntry, b: WorkEntry) = a == b
        }
    }
}
