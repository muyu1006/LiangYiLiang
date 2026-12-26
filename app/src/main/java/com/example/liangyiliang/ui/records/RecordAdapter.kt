package com.example.liangyiliang.ui.records

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.databinding.ItemRecordBinding
import com.example.liangyiliang.databinding.ItemRecordHeaderBinding
import com.example.liangyiliang.util.Format
import org.json.JSONObject

sealed class RecordRow {
    data class Header(val title: String) : RecordRow()
    data class Item(val entity: RecordEntity) : RecordRow()
}

class RecordAdapter(
    private val onClick: (RecordEntity) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val rows = ArrayList<RecordRow>()

    fun submit(list: List<RecordRow>) {
        rows.clear()
        rows.addAll(list)
        notifyDataSetChanged()
    }

    fun rowAt(position: Int): RecordRow? = rows.getOrNull(position)

    override fun getItemViewType(position: Int): Int = if (rows[position] is RecordRow.Header) TYPE_HEADER else TYPE_ITEM

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(ItemRecordHeaderBinding.inflate(inflater, parent, false))
        } else {
            ItemHolder(ItemRecordBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is RecordRow.Header -> (holder as HeaderHolder).binding.tvHeader.text = row.title
            is RecordRow.Item -> (holder as ItemHolder).bind(row.entity)
        }
    }

    override fun getItemCount(): Int = rows.size

    class HeaderHolder(val binding: ItemRecordHeaderBinding) : RecyclerView.ViewHolder(binding.root)

    inner class ItemHolder(val binding: ItemRecordBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(entity: RecordEntity) {
            val type = RecordType.of(entity.type)
            val valueText = when (type) {
                RecordType.LUX -> if (entity.value >= 1000) "${Format.zero(entity.value.toFloat())} ${entity.unit}" else "${Format.one(entity.value.toFloat())} ${entity.unit}"
                RecordType.ALTITUDE -> "${Format.one(entity.value.toFloat())} ${entity.unit}"
                RecordType.TILT -> "${Format.one(entity.value.toFloat())}${entity.unit}"
                else -> "${Format.zero(entity.value.toFloat())} ${entity.unit}"
            }
            binding.root.alpha = 1f
            binding.tvValue.text = valueText
            binding.tvMeta.text = metaOf(entity, type)

            val colorRes = when (type) {
                RecordType.TILT, RecordType.LUX -> R.color.amber
                else -> R.color.accent
            }
            binding.dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ContextCompat.getColor(binding.root.context, colorRes))
            }
            binding.root.setOnClickListener { onClick(entity) }
        }

        private fun metaOf(entity: RecordEntity, type: RecordType): String {
            val time = Format.time(entity.createdAt)
            val extra = runCatching { JSONObject(entity.extra) }.getOrNull()
            val detail = when (type) {
                RecordType.DECIBEL -> extra?.optDouble("peak", -1.0)?.takeIf { it > 0 }?.let {
                    "峰值 ${Format.one(it.toFloat())} dB"
                }
                RecordType.TILT -> extra?.let {
                    "横滚 ${Format.one(it.optDouble("tiltX", 0.0).toFloat())}° · 俯仰 ${Format.one(it.optDouble("tiltY", 0.0).toFloat())}°"
                }
                RecordType.AZIMUTH -> extra?.optString("direction")?.takeIf { it.isNotEmpty() }?.let { "$it 方向" }
                RecordType.LUX -> extra?.optString("rating")?.takeIf { it.isNotEmpty() }
                RecordType.ALTITUDE -> extra?.optDouble("pressureHpa")?.takeIf { it.isFinite() }?.let {
                    binding.root.context.getString(R.string.altitude_pressure_value, Format.one(it.toFloat()))
                }
                RecordType.ENV -> extra?.let {
                    val parts = ArrayList<String>()
                    parts.add("评分 ${entity.value.toInt()}")
                    it.optDouble("avgDb", Double.NaN).takeIf { v -> v.isFinite() }?.let { v ->
                        parts.add("噪声 ${Format.one(v.toFloat())} dB")
                    }
                    it.optDouble("avgLux", Double.NaN).takeIf { v -> v.isFinite() }?.let { v ->
                        parts.add("照度 ${Format.zero(v.toFloat())} lx")
                    }
                    parts.joinToString(" · ")
                }
            }
            return listOfNotNull(type.label, detail, time).joinToString(" · ")
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ITEM = 1
    }
}
