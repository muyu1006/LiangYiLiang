package com.example.liangyiliang.ui.records

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.databinding.ItemEmptyHistoryBinding
import com.example.liangyiliang.databinding.ItemRecordBinding
import com.example.liangyiliang.databinding.ItemRecordHeaderBinding
import com.example.liangyiliang.util.Format

sealed class RecordRow {
    data class Header(val summary: Summary, val canCompare: Boolean) : RecordRow()
    data class Item(val entity: RecordEntity, val background: Int) : RecordRow()
    data class Empty(val noRecords: Boolean) : RecordRow()
}

fun History.rows() = buildList {
    if (all.isNotEmpty()) add(RecordRow.Header(summary, lights.size >= 2))
    if (visible.isEmpty()) add(RecordRow.Empty(all.isEmpty()))
    visible.forEachIndexed { index, entity ->
        val background = when {
            visible.size == 1 -> R.drawable.bg_row_single
            index == 0 -> R.drawable.bg_row_first
            index == visible.lastIndex -> R.drawable.bg_row_last
            else -> R.drawable.bg_row_middle
        }
        add(RecordRow.Item(entity, background))
    }
}

class RecordAdapter(
    private val open: (RecordEntity) -> Unit,
    private val compare: () -> Unit,
    private val emptyAction: (Boolean) -> Unit
) : ListAdapter<RecordRow, RecyclerView.ViewHolder>(object : DiffUtil.ItemCallback<RecordRow>() {
    override fun areItemsTheSame(a: RecordRow, b: RecordRow) =
        if (a is RecordRow.Item && b is RecordRow.Item) a.entity.id == b.entity.id else a.javaClass == b.javaClass
    override fun areContentsTheSame(a: RecordRow, b: RecordRow) = a == b
}) {
    fun rowAt(position: Int) = currentList.getOrNull(position)

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is RecordRow.Header -> 0
        is RecordRow.Empty -> 1
        is RecordRow.Item -> 2
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            0 -> Header(ItemRecordHeaderBinding.inflate(inflater, parent, false))
            1 -> Empty(ItemEmptyHistoryBinding.inflate(inflater, parent, false))
            else -> Item(ItemRecordBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is RecordRow.Header -> (holder as Header).bind(row)
            is RecordRow.Empty -> (holder as Empty).bind(row.noRecords)
            is RecordRow.Item -> (holder as Item).bind(row)
        }
    }

    private inner class Header(val b: ItemRecordHeaderBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(row: RecordRow.Header) = with(b) {
            val c = root.context
            val data = row.summary
            val metric = data.metric
            count.text = c.getString(R.string.history_count, data.count)
            overview.isVisible = data.count > 0
            summary.text = if (metric == null) c.getString(R.string.overview_total, data.count, data.today)
                else c.getString(R.string.overview_metric, metric.toolName, data.count,
                    data.latest?.let { Reading(it).value } ?: "—")
            latest.text = data.latest?.let { c.getString(R.string.overview_last, Format.time(it.createdAt)) }
                ?: c.getString(R.string.overview_no_value)
            trendLabel.text = when {
                metric == null -> c.getString(R.string.overview_week)
                data.points.size < 2 -> metric.unit
                metric == RecordType.AZIMUTH -> c.getString(R.string.overview_azimuth)
                else -> c.getString(R.string.overview_recent, data.points.size, metric.unit)
            }
            trend.bind(data)
            trend.isVisible = data.points.size >= 2
            insufficient.isVisible = !trend.isVisible
            insufficient.setText(if (metric == null) R.string.daily_empty else R.string.trend_empty)
            trend.contentDescription = data.points.joinToString("、") { Format.one(it.toFloat()) }
            compareHint.setText(if (row.canCompare) R.string.compare_ready else R.string.compare_need)
            btnCompareLight.setOnClickListener { compare() }
        }
    }

    private inner class Item(val b: ItemRecordBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(row: RecordRow.Item) = with(b) {
            val reading = Reading(row.entity)
            root.alpha = 1f
            root.translationX = 0f
            root.setBackgroundResource(row.background)
            icon.show(reading.type)
            title.text = reading.caption
            time.text = Format.time(row.entity.createdAt)
            tvValue.text = reading.value
            status.text = reading.status
            status.isVisible = !reading.status.isNullOrBlank()
            status.setTextColor(root.context.getColor(when (reading.type) {
                RecordType.DECIBEL, RecordType.ALTITUDE -> R.color.secondary
                RecordType.TILT, RecordType.LUX -> R.color.success
                else -> R.color.accent
            }))
            root.setOnClickListener { open(row.entity) }
        }
    }

    private inner class Empty(val b: ItemEmptyHistoryBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(none: Boolean) = with(b) {
            message.setText(if (none) R.string.empty_records else R.string.history_none)
            hint.setText(if (none) R.string.empty_records_hint else R.string.history_no_match)
            b.emptyAction.setText(if (none) R.string.history_measure else R.string.history_reset)
            b.emptyAction.setOnClickListener { this@RecordAdapter.emptyAction(none) }
        }
    }
}
