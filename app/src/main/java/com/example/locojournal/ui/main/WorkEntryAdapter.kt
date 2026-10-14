package com.example.locojournal.ui.main

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.ViewGroup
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

    inner class VH(private val b: ItemWorkEntryBinding) : RecyclerView.ViewHolder(b.root) {

        fun bind(entry: WorkEntry) {
            val dp = b.root.context.resources.displayMetrics.density

            // Подпарк: отступ и курсив
            b.tvLocation.setPadding(if (entry.isSubPark) (32 * dp).toInt() else 0, 0, 0, 0)
            b.tvLocation.setTypeface(null, if (entry.isSubPark) Typeface.ITALIC else Typeface.NORMAL)
            b.tvLocation.text = if (entry.isSubPark) "↳ ${entry.location}" else entry.location

            b.tvStart.text = TimeUtils.formatTime(entry.startTime)
            b.tvEnd.text   = TimeUtils.formatTime(entry.endTime)

            // Стоянки: жирный если > 20 мин, оранжевый если обед
            b.tvIdleOff.setTypeface(null, Typeface.NORMAL)
            b.tvIdleOff.text = entry.idleTimesOff.toDisplaySpan(entry.lunchTimeOff)

            b.tvIdleOn.setTypeface(null, Typeface.NORMAL)
            b.tvIdleOn.text = entry.idleTimesOn.toDisplaySpan(entry.lunchTimeOn)

            b.root.background = null

            b.root.setOnClickListener     { onEdit(entry) }
            b.root.setOnLongClickListener { onDelete(entry); true }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemWorkEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position))

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<WorkEntry>() {
            override fun areItemsTheSame(a: WorkEntry, b: WorkEntry) = a.id == b.id
            override fun areContentsTheSame(a: WorkEntry, b: WorkEntry) = a == b
        }
    }
}
