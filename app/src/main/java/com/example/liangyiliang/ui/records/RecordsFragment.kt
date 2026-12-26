package com.example.liangyiliang.ui.records

import android.graphics.Canvas
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.databinding.DialogRecordDetailBinding
import com.example.liangyiliang.databinding.FragmentRecordsBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.Format
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class RecordsFragment : BaseScreenFragment() {

    private var _binding: FragmentRecordsBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: RecordAdapter
    private var detail: BottomSheetDialog? = null
    private var undo: Snackbar? = null
    private val filters: List<RecordType?> = listOf(null) + RecordType.entries
    private var filter: RecordType? = null
    private var current: List<RecordEntity> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentRecordsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader(actionIcon = R.drawable.ic_download, action = { exportRecords { current } })
        savedInstanceState?.let { state ->
            filter = RecordType.entries.firstOrNull { it.key == state.getString(KEY_FILTER) }
        }

        adapter = RecordAdapter { entity -> showDetail(entity) }
        adapter.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter
        binding.list.itemAnimator = null

        binding.btnCompareLight.setOnClickListener { selectLightRecords() }
        buildFilterChips()
        attachSwipeToDelete()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                LiangApp.instance.records.all.collect { records ->
                    current = records
                    binding.btnCompareLight.isEnabled = records.count { it.type == RecordType.LUX.key } >= 2
                    renderRows()
                }
            }
        }
    }

    private fun renderRows() {
        val rows = buildRows(current)
        adapter.submit(rows)
        binding.emptyPanel.isVisible = rows.isEmpty()
        binding.list.isVisible = rows.isNotEmpty()
    }

    private fun selectLightRecords() {
        val records = current.filter { it.type == RecordType.LUX.key }
        if (records.size < 2) return
        val selected = linkedSetOf<Int>()
        val labels = records.map {
            getString(R.string.light_compare_reading, Format.fullTime(it.createdAt), Format.one(it.value.toFloat()))
        }.toTypedArray()

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.light_compare_select)
            .setMultiChoiceItems(labels, null) { dialog, index, checked ->
                if (!checked) {
                    selected.remove(index)
                } else if (selected.size < 2) {
                    selected.add(index)
                } else {
                    (dialog as androidx.appcompat.app.AlertDialog).listView.setItemChecked(index, false)
                }
                (dialog as androidx.appcompat.app.AlertDialog).getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                    .isEnabled = selected.size == 2
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.light_compare_show) { _, _ ->
                val (first, second) = selected.map(records::get).sortedBy { it.createdAt }
                showLightComparison(first, second)
            }
            .show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).isEnabled = false
    }

    private fun showLightComparison(first: RecordEntity, second: RecordEntity) {
        val context = requireContext()
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(16))
        }
        val scale = maxOf(first.value, second.value, 1e-9)
        listOf(first, second).forEachIndexed { index, entry ->
            content.addView(TextView(context).apply {
                text = getString(R.string.light_compare_item, index + 1, Format.fullTime(entry.createdAt), Format.one(entry.value.toFloat()))
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                setPadding(0, dp(12), 0, dp(8))
            })
            content.addView(LinearProgressIndicator(context).apply {
                max = 1000
                progress = (entry.value / scale * max).roundToInt().coerceIn(0, max)
                setIndicatorColor(ContextCompat.getColor(context, if (index == 0) R.color.accent else R.color.amber))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        content.addView(TextView(context).apply {
            text = getString(R.string.light_compare_delta, Format.signed((second.value - first.value).toFloat(), " lx"))
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setPadding(0, dp(20), 0, 0)
        })
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.light_compare_title)
            .setView(ScrollView(context).apply { addView(content) })
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun buildRows(records: List<RecordEntity>): List<RecordRow> {
        val activeFilter = filter
        if (activeFilter != null) {
            return records.filter { RecordType.of(it.type) == activeFilter }.map { RecordRow.Item(it) }
        }
        val rows = ArrayList<RecordRow>()
        RecordType.entries.forEach { type ->
            val items = records.filter { RecordType.of(it.type) == type }
            if (items.isEmpty()) return@forEach
            rows.add(RecordRow.Header("${type.label} · ${items.size} 条"))
            items.forEach { rows.add(RecordRow.Item(it)) }
        }
        return rows
    }

    private fun buildFilterChips() {
        binding.filterRow.removeAllViews()
        filters.forEach { type ->
            val label = type?.label ?: getString(R.string.records_filter_all)
            val chip = TextView(requireContext()).apply {
                text = label
                setTextAppearance(R.style.Text_Tag)
                setBackgroundResource(R.drawable.bg_filter)
                foreground = AppCompatResources.getDrawable(requireContext(), R.drawable.feedback)
                minHeight = resources.getDimensionPixelSize(R.dimen.touch_target)
                isFocusable = true
                gravity = android.view.Gravity.CENTER
                setPadding(dp(16), dp(8), dp(16), dp(8))
                setOnClickListener {
                    filter = type
                    updateChipStyles()
                    renderRows()
                }
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
            binding.filterRow.addView(chip, params)
        }
        updateChipStyles()
    }

    private fun updateChipStyles() {
        filters.forEachIndexed { index, type ->
            binding.filterRow.getChildAt(index).isSelected = type == filter
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_FILTER, filter?.key)
    }

    private fun attachSwipeToDelete() {
        val callback = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
                return if (adapter.rowAt(viewHolder.bindingAdapterPosition) is RecordRow.Item) {
                    makeMovementFlags(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT)
                } else {
                    makeMovementFlags(0, 0)
                }
            }

            override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean = false

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val row = adapter.rowAt(viewHolder.bindingAdapterPosition)
                if (row is RecordRow.Item) delete(row.entity)
            }

            override fun onChildDraw(canvas: Canvas, recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, dX: Float, dY: Float, actionState: Int, isCurrentlyActive: Boolean) {
                viewHolder.itemView.alpha = 1f - (kotlin.math.abs(dX) / viewHolder.itemView.width).coerceIn(0f, 0.6f)
                super.onChildDraw(canvas, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(binding.list)
    }

    private fun delete(entity: RecordEntity) {
        viewLifecycleOwner.lifecycleScope.launch {
            LiangApp.instance.records.delete(entity)
            val owner = viewLifecycleOwner
            val context = requireContext()
            undo = Snackbar.make(binding.root, getString(R.string.deleted, 1), Snackbar.LENGTH_LONG)
                .setAnchorView(R.id.bottomNav)
                .setBackgroundTint(context.getColor(R.color.surface_alt))
                .setTextColor(context.getColor(R.color.text_primary))
                .setActionTextColor(context.getColor(R.color.accent))
                .setAction(R.string.action_undo) {
                    owner.lifecycleScope.launch {
                        LiangApp.instance.records.restore(listOf(entity.copy(id = 0)))
                    }
                }
            undo?.show()
        }
    }

    private fun showDetail(entity: RecordEntity) {
        val dialog = BottomSheetDialog(requireContext())
        val content = DialogRecordDetailBinding.inflate(layoutInflater)
        val type = RecordType.of(entity.type)
        content.tvValue.text = entity.displayValue(type, detail = true)
        content.tvMeta.text = getString(R.string.record_meta, entity.typeLabel(type), Format.fullTime(entity.createdAt))
        val extra = entity.extraJson()
        content.tvExtra.text = if (type == RecordType.UNKNOWN) {
            listOf(entity.note, entity.extra).filter { it.isNotBlank() }.joinToString("\n").ifEmpty { "—" }
        } else if (type == RecordType.ALTITUDE && extra != null) {
            listOfNotNull(
                extra.optDouble("pressureHpa").takeIf { it.isFinite() }?.let {
                    getString(R.string.altitude_pressure_value, Format.one(it.toFloat()))
                },
                extra.optDouble("relativeMeters").takeIf { it.isFinite() }?.let {
                    getString(R.string.altitude_relative_value, Format.signed(it.toFloat(), " m"))
                }
            ).joinToString("\n").ifEmpty { entity.extra }
        } else if (extra == null || extra.length() == 0) {
            entity.extra.ifBlank { getString(R.string.records_extra) + "：—" }
        } else {
            extra.keys().asSequence().joinToString("\n") { key -> "$key : ${extra.opt(key)}" }
        }
        content.btnDelete.setOnClickListener {
            dialog.dismiss()
            delete(entity)
        }
        dialog.setContentView(content.root)
        detail = dialog
        val host = requireActivity() as MainActivity
        host.showRecordDetail(true)
        dialog.setOnDismissListener {
            host.showRecordDetail(false)
            detail = null
        }
        dialog.show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    override fun onDestroyView() {
        undo?.dismiss()
        undo = null
        detail?.setOnDismissListener(null)
        detail?.dismiss()
        detail = null
        current = emptyList()
        binding.list.adapter = null
        adapter.submit(emptyList())
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val KEY_FILTER = "record_filter"
    }
}
