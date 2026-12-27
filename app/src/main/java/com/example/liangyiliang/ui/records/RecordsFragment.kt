package com.example.liangyiliang.ui.records

import android.graphics.Canvas
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.view.isGone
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
import java.util.Calendar
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RecordsFragment : BaseScreenFragment(R.layout.fragment_records) {
    private var _binding: FragmentRecordsBinding? = null
    private val binding get() = _binding!!
    private lateinit var adapter: RecordAdapter
    private var detail: BottomSheetDialog? = null
    private var popup: AlertDialog? = null
    private var undo: Snackbar? = null
    private val selection = MutableStateFlow(HistoryFilter())
    private var current: History? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val category = Category.entries.find { it.name == savedInstanceState?.getString("category") } ?: Category.ALL
        val type = category.types.find { it.key == savedInstanceState?.getString("record_filter") }
        selection.value = HistoryFilter(category, type)
    }

    private val reload = MutableStateFlow(0)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentRecordsBinding.bind(view)
        val b = binding
        adapter = RecordAdapter(::showDetail, ::selectLightRecords) { none ->
            if (none) (requireActivity() as MainActivity).openMeasure() else select(HistoryFilter())
        }
        adapter.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        b.list.layoutManager = LinearLayoutManager(requireContext())
        b.list.adapter = adapter
        b.list.itemAnimator = null
        b.btnAction.setOnClickListener { current?.let { requestCsv(it) } }
        b.exportCsv.setOnClickListener { b.btnAction.performClick() }
        b.btnAction.isEnabled = false
        b.exportCsv.isEnabled = false
        buildFilters()
        attachSwipeToDelete()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val recordsFlow = reload.flatMapLatest {
                    LiangApp.instance.records.all.catch { error ->
                        if (error !is android.database.SQLException) throw error
                        current = null
                        b.btnAction.isEnabled = false
                        b.exportCsv.isVisible = false
                        b.list.isVisible = false
                        status(R.string.status_data, R.string.status_load_hint, R.drawable.ic_data, R.string.retry_load) {
                            reload.value++
                        }
                    }
                }
                combine(recordsFlow, selection, localDays()) { records, filter, now ->
                    withContext(Dispatchers.Default) {
                        val history = History.build(records, filter, now)
                        history to history.rows()
                    }
                }.collect { (history, rows) ->
                    if (history.filter != selection.value) return@collect
                    b.statePanel.root.isGone = true
                    b.list.isVisible = true
                    val changed = current?.filter?.let { it != history.filter } ?: false
                    current = history
                    b.exportCsv.isVisible = history.all.isNotEmpty()
                    b.btnAction.isEnabled = true
                    b.exportCsv.isEnabled = true
                    adapter.submitList(rows) { if (changed && _binding === b) b.list.scrollToPosition(0) }
                }
            }
        }
    }

    private fun localDays() = flow {
        while (true) {
            val now = Calendar.getInstance()
            emit(now)
            val tomorrow = (now.clone() as Calendar).apply {
                add(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            delay((tomorrow.timeInMillis - System.currentTimeMillis()).coerceAtLeast(1))
        }
    }

    private fun chip(title: String, segment: Boolean, action: () -> Unit) =
        TextView(requireContext()).apply {
            text = title
            gravity = android.view.Gravity.CENTER
            setTextAppearance(if (segment) R.style.Text_Body else R.style.Text_Tag)
            setTextColor(ContextCompat.getColorStateList(context, R.color.label_tint))
            setBackgroundResource(if (segment) R.drawable.bg_segment else R.drawable.bg_filter)
            foreground = AppCompatResources.getDrawable(context, R.drawable.feedback)
            minHeight = dp(if (segment) 38 else 34)
            isFocusable = true
            val pad = if (segment) 0 else dp(12)
            setPadding(pad, dp(4), pad, dp(4))
            setOnClickListener { action() }
        }

    private fun buildFilters() {
        for (category in Category.entries) {
            val tab = chip(category.label, true) { select(HistoryFilter(category)) }
            binding.categories.addView(tab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        buildTypes()
    }

    private fun buildTypes() {
        val category = selection.value.category
        binding.filterRow.removeAllViews()
        binding.filterScroll.isGone = category.types.size == 1
        (listOf(null) + category.types).forEachIndexed { index, type ->
            val tag = chip(type?.toolName ?: getString(R.string.records_filter_all), false) { select(HistoryFilter(category, type)) }
            binding.filterRow.addView(tag, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { if (index > 0) marginStart = dp(8) })
        }
        updateFilters()
    }

    private fun updateFilters() {
        val filter = selection.value
        Category.entries.forEachIndexed { index, category ->
            binding.categories.getChildAt(index).isSelected = category == filter.category
        }
        (listOf(null) + filter.category.types).forEachIndexed { index, type ->
            binding.filterRow.getChildAt(index).isSelected = type == filter.type
        }
    }

    fun showLight() {
        select(HistoryFilter(Category.ENVIRONMENT, RecordType.LUX))
        binding.list.scrollToPosition(0)
    }

    private fun select(next: HistoryFilter) {
        val before = selection.value
        if (next == before) return
        binding.btnAction.isEnabled = false
        binding.exportCsv.isEnabled = false
        selection.value = next
        if (next.category == before.category) updateFilters() else {
            buildTypes()
            binding.filterScroll.scrollTo(0, 0)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("category", selection.value.category.name)
        outState.putString("record_filter", selection.value.type?.key)
    }

    private fun selectLightRecords() {
        val records = current?.lights ?: return
        if (records.size < 2) {
            Toast.makeText(requireContext(), R.string.compare_need, Toast.LENGTH_SHORT).show()
            return
        }
        val res = resources
        val button = binding.list.findViewById<View>(R.id.btnCompareLight) ?: return
        if (!button.isEnabled) return
        button.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val labels = withContext(Dispatchers.Default) {
                val time = java.text.SimpleDateFormat("yyyy-MM-dd\nHH:mm:ss", java.util.Locale.CHINA)
                Array(records.size) { index ->
                    val row = records[index]
                    res.getString(R.string.light_compare_reading, time.format(java.util.Date(row.createdAt)),
                        Format.one(row.value.toFloat()))
                }
            }
            button.isEnabled = true
            if (isResumed && current?.lights === records) showPicker(records, labels)
        }
    }

    private fun showPicker(records: List<RecordEntity>, labels: Array<String>) {
        val selected = linkedSetOf<Int>()
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.light_compare_select)
            .setMultiChoiceItems(labels, null) { dialog, index, checked ->
                if (!checked) {
                    selected.remove(index)
                } else if (selected.size < 2) {
                    selected.add(index)
                } else {
                    (dialog as AlertDialog).listView.setItemChecked(index, false)
                }
                (dialog as AlertDialog).getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                    .isEnabled = selected.size == 2
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.light_compare_show) { _, _ ->
                val (first, second) = selected.map(records::get).sortedBy { it.createdAt }
                showLightComparison(first, second)
            }
            .show()
        popup = dialog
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
        popup = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.light_compare_title)
            .setView(ScrollView(context).apply { addView(content) })
            .setPositiveButton(android.R.string.ok, null)
            .show()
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
                        LiangApp.instance.records.restore(listOf(entity))
                    }
                }
            undo?.show()
        }
    }

    private fun showDetail(entity: RecordEntity) {
        if (detail != null) return
        val dialog = BottomSheetDialog(requireContext())
        val content = DialogRecordDetailBinding.inflate(layoutInflater)
        val reading = Reading(entity)
        content.icon.show(reading.type)
        content.title.text = reading.name
        content.tvValue.text = reading.value
        content.tvMeta.text = Format.fullTime(entity.createdAt)
        val curve = reading.soundCurve()
        if (curve.isNotEmpty()) {
            content.curveTitle.text = getString(R.string.noise_history,
                Format.one(curve.min().toFloat()), Format.one(curve.max().toFloat()))
            content.curveTitle.isVisible = true
            content.soundPlot.isVisible = true
            content.soundPlot.plot(curve)
        }
        content.tvExtra.text = reading.details()
        content.tvExtra.isVisible = content.tvExtra.text.isNotBlank()
        content.raw.isVisible = reading.type == RecordType.UNKNOWN || entity.extra.isNotBlank() ||
            !entity.validReading(reading.type)
        content.raw.setOnClickListener {
            val raw = listOf("ID　${entity.id}", "类型　${entity.type}", "原值　${entity.value}",
                "单位　${entity.unit}", "时间戳　${entity.createdAt}", entity.note, entity.extra)
            popup = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.history_raw_title)
                .setMessage(raw.joinToString("\n")).setPositiveButton(android.R.string.ok, null).show()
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

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    override fun onDestroyView() {
        popup?.dismiss()
        popup = null
        undo?.dismiss()
        undo = null
        detail?.dismiss()
        detail = null
        current = null
        binding.list.adapter = null
        adapter.submitList(emptyList())
        _binding = null
        super.onDestroyView()
    }
}
