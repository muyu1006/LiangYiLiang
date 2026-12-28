package com.example.liangyiliang.ui.records

import android.graphics.Canvas
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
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
        fun time(key: String) = savedInstanceState?.takeIf { it.containsKey(key) }?.getLong(key)
        selection.value = HistoryFilter(category, type, savedInstanceState?.getString("keyword").orEmpty(),
            savedInstanceState?.getBoolean("starred") == true, time("from"), time("through"))
    }

    private var selected: Set<Long>? = null
    private val exitBatch = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = batch(null)
    }

    private val reload = MutableStateFlow(0)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentRecordsBinding.bind(view)
        val b = binding
        adapter = RecordAdapter(
            { row -> if (selected != null) toggle(row) else showDetail(row) },
            { chooseSeries(true) }, { chooseSeries(false) }, ::toggle
        ) { none ->
            if (none) (requireActivity() as MainActivity).openMeasure() else select(HistoryFilter())
        }
        adapter.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        b.list.layoutManager = LinearLayoutManager(requireContext())
        b.list.adapter = adapter
        b.list.itemAnimator = null
        b.filter.setOnClickListener { popup = filterDialog(selection.value, ::select) }
        b.multiple.setOnClickListener { batch(if (selected == null) emptySet() else null) }
        b.manage.setOnClickListener { (requireActivity() as MainActivity).open(MaintenanceFragment()) }
        b.selectAll.setOnClickListener {
            val rows = current?.visible ?: return@setOnClickListener
            batch(if (selected?.size == rows.size) emptySet() else rows.mapTo(hashSetOf()) { it.id })
        }
        b.batchDelete.setOnClickListener { selectedRows().takeIf { it.isNotEmpty() }?.let(::confirmDelete) }
        b.batchCsv.setOnClickListener { selectedRows().takeIf { it.isNotEmpty() }?.let(::exportSelected) }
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
                    batch(selected?.let { ids ->
                        if (history.visible.isEmpty()) null else history.visible.mapNotNullTo(hashSetOf()) {
                            it.id.takeIf(ids::contains)
                        }
                    })
                    b.multiple.isEnabled = history.visible.isNotEmpty()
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
            val tab = chip(category.label, true) { select(selection.value.copy(category = category, type = null)) }
            binding.categories.addView(tab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        buildTypes()
    }

    private fun buildTypes() {
        val category = selection.value.category
        binding.filterRow.removeAllViews()
        binding.filterScroll.isGone = category.types.size == 1
        (listOf(null) + category.types).forEachIndexed { index, type ->
            val tag = chip(type?.toolName ?: getString(R.string.records_filter_all), false) { select(selection.value.copy(category = category, type = type)) }
            binding.filterRow.addView(tag, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { if (index > 0) marginStart = dp(8) })
        }
        updateFilters()
    }

    private fun updateFilters() {
        val filter = selection.value
        binding.conditions.isVisible = filter.narrowed
        binding.conditions.text = filter.conditions
        binding.filter.isSelected = filter.narrowed
        Category.entries.forEachIndexed { index, category ->
            binding.categories.getChildAt(index).isSelected = category == filter.category
        }
        (listOf(null) + filter.category.types).forEachIndexed { index, type ->
            binding.filterRow.getChildAt(index).isSelected = type == filter.type
        }
    }

    fun showType(type: RecordType) {
        select(HistoryFilter(if (type in Category.ENVIRONMENT.types) Category.ENVIRONMENT else Category.ALL, type))
        binding.list.scrollToPosition(0)
        val scroll = binding.filterScroll
        val chip = binding.filterRow.getChildAt(selection.value.category.types.indexOf(type) + 1)
        scroll.post { scroll.scrollTo((chip.left - dp(8)).coerceAtLeast(0), 0) }
    }

    private fun select(next: HistoryFilter) {
        val before = selection.value
        if (next == before) return
        batch(null)
        binding.multiple.isEnabled = false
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
        outState.putString("keyword", selection.value.keyword)
        outState.putBoolean("starred", selection.value.favoriteOnly)
        selection.value.from?.let { outState.putLong("from", it) }
        selection.value.through?.let { outState.putLong("through", it) }
    }

    private fun batch(ids: Set<Long>?) {
        selected = ids
        val active = ids != null
        val size = ids?.size ?: 0
        // 页面重建后，进入多选时再注册，让返回键优先于根页导航。
        if (active && !exitBatch.isEnabled) {
            requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, exitBatch)
        } else if (!active && exitBatch.isEnabled) {
            exitBatch.remove()
        }
        exitBatch.isEnabled = active
        binding.batch.isVisible = active
        binding.btnAction.isVisible = !active
        binding.exportCsv.isVisible = !active && current?.all?.isNotEmpty() == true
        binding.multiple.setText(if (active) R.string.batch_end else R.string.batch_mode)
        binding.selectedCount.text = getString(R.string.batch_count, size)
        binding.batchCsv.isEnabled = size > 0
        binding.batchDelete.isEnabled = size > 0
        binding.selectAll.setText(if (size == current?.visible?.size) R.string.batch_none else R.string.batch_all)
        adapter.selection(ids)
    }

    private fun toggle(row: RecordEntity) {
        val ids = selected.orEmpty()
        batch(if (row.id in ids) ids - row.id else ids + row.id)
    }

    private fun selectedRows(): List<RecordEntity> {
        val ids = selected ?: return emptyList()
        return current?.visible.orEmpty().filter { it.id in ids }
    }

    private fun confirmDelete(rows: List<RecordEntity>) {
        popup = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.action_delete)
            .setMessage(getString(R.string.batch_delete_question, rows.size, rows.count { it.favorite }))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.action_delete) { _, _ -> delete(rows) }.show()
    }

    private fun chooseSeries(compare: Boolean) {
        val history = current ?: return
        if (history.filter != selection.value) return
        viewLifecycleOwner.lifecycleScope.launch {
            val groups = withContext(Dispatchers.Default) {
                history.visible.groupBy { it.series(comparing = compare) }.mapNotNull { (series, rows) ->
                    if (series == null || compare && rows.size < 2) null else series to rows
                }.toMutableList()
            }
            if (!isResumed || current !== history) return@launch
            if (!compare) groups.add(Series(null, getString(R.string.analysis_count)) to history.visible)
            fun open(index: Int) {
                val (series, rows) = groups[index]
                if (compare) showPicker(series, rows)
                else popup = intervalDialog(series, rows)
            }
            when (groups.size) {
                0 -> Toast.makeText(requireContext(), R.string.compare_missing, Toast.LENGTH_SHORT).show()
                1 -> open(0)
                else -> popup = MaterialAlertDialogBuilder(requireContext())
                    .setTitle(if (compare) R.string.compare else R.string.analysis_pick)
                    .setItems(groups.map { "${it.first.name}　·　${it.second.size} 条" }.toTypedArray()) { _, index -> open(index) }
                    .setNegativeButton(android.R.string.cancel, null).show()
            }
        }
    }

    private fun showPicker(series: Series, records: List<RecordEntity>) {
        viewLifecycleOwner.lifecycleScope.launch {
            val labels = withContext(Dispatchers.Default) {
                val time = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA)
                Array(records.size) { index ->
                    val row = records[index]
                    val scene = if (series.type == RecordType.ENV)
                        row.extraJson()?.optString("scene", "旧版自习") ?: "旧版自习" else null
                    val note = listOfNotNull(scene, row.note.takeIf { it.isNotBlank() }).joinToString(" · ").take(32)
                    "${time.format(java.util.Date(row.createdAt))}\n${Reading(row).value}　$note"
                }
            }
            if (isResumed) pickPair(series, records, labels)
        }
    }

    private fun pickPair(series: Series, records: List<RecordEntity>, labels: Array<String>) {
        val selected = linkedSetOf<Int>()
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.compare_choose, series.name))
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
                val (first, second) = selected.map(records::get).sortedWith(compareBy({ it.createdAt }, { it.id }))
                showComparison(series, first, second)
            }
            .show()
        popup = dialog
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).isEnabled = false
    }

    private fun showComparison(series: Series, first: RecordEntity, second: RecordEntity) {
        val type = requireNotNull(series.type)
        val context = requireContext()
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(16))
        }
        val scale = maxOf(first.value, second.value, 1e-9)
        listOf(first, second).forEachIndexed { index, entry ->
            content.addView(TextView(context).apply {
                text = getString(R.string.compare_number, index + 1, Format.fullTime(entry.createdAt),
                    listOf(Reading(entry).value, Reading(entry).caption).joinToString("  ·  "))
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                setPadding(0, dp(12), 0, dp(8))
            })
            if (type == RecordType.LUX || type == RecordType.ENV) content.addView(LinearProgressIndicator(context).apply {
                max = 1000
                progress = (entry.value / scale * max).roundToInt().coerceIn(0, max)
                setIndicatorColor(ContextCompat.getColor(context, if (index == 0) R.color.accent else R.color.amber))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        content.addView(TextView(context).apply {
            text = comparisonText(first, second, type)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setPadding(0, dp(20), 0, 0)
        })
        popup = MaterialAlertDialogBuilder(context)
            .setTitle(getString(R.string.compare_title, series.name))
            .setView(ScrollView(context).apply { addView(content) })
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun attachSwipeToDelete() {
        val callback = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
                return if (selected == null && adapter.rowAt(viewHolder.bindingAdapterPosition) is RecordRow.Item) {
                    makeMovementFlags(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT)
                } else {
                    makeMovementFlags(0, 0)
                }
            }

            override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean = false

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val row = adapter.rowAt(viewHolder.bindingAdapterPosition)
                if (row is RecordRow.Item) {
                    adapter.notifyItemChanged(viewHolder.bindingAdapterPosition)
                    confirmDelete(listOf(row.entity))
                }
            }

            override fun onChildDraw(canvas: Canvas, recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, dX: Float, dY: Float, actionState: Int, isCurrentlyActive: Boolean) {
                viewHolder.itemView.alpha = 1f - (kotlin.math.abs(dX) / viewHolder.itemView.width).coerceIn(0f, 0.6f)
                super.onChildDraw(canvas, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(binding.list)
    }

    private fun change(action: suspend () -> Unit) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                action()
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Toast.makeText(requireContext(), R.string.save_error, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun delete(rows: List<RecordEntity>) {
        change {
            LiangApp.instance.records.deleteRows(rows)
            batch(null)
            val context = requireContext()
            undo = Snackbar.make(binding.root, getString(R.string.deleted, rows.size), Snackbar.LENGTH_LONG)
                .setAnchorView(R.id.bottomNav)
                .setBackgroundTint(context.getColor(R.color.surface_alt))
                .setTextColor(context.getColor(R.color.text_primary))
                .setActionTextColor(context.getColor(R.color.accent))
                .setAction(R.string.action_undo) {
                    if (_binding != null) change { LiangApp.instance.records.restore(rows) }
                }
            undo?.show()
        }
    }

    private fun editNote(entity: RecordEntity) {
        val editor = EditText(requireContext()).apply {
            hint = getString(R.string.note_hint)
            minLines = 2
            maxLines = 6
            // 兼容长备注，并保证编辑后的记录仍可写入备份。
            filters = arrayOf(android.text.InputFilter.LengthFilter(
                maxOf(entity.note.length, minOf(4096, 256 * 1024 - entity.extra.length - entity.type.length - entity.unit.length))
            ))
            setText(entity.note)
            setSelection(text.length)
        }
        val box = LinearLayout(requireContext()).apply {
            setPadding(dp(20), dp(4), dp(20), 0)
            addView(editor, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        popup = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.note_edit).setView(box)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val note = editor.text.toString()
                change { LiangApp.instance.records.updateNote(entity.id, note) }
            }.show()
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
        for ((label, points) in reading.plots()) {
            content.plots.addView(TextView(requireContext()).apply {
                setTextAppearance(R.style.Text_Tag)
                setPadding(0, dp(14), 0, 0)
                text = label
            })
            content.plots.addView(TrendView(requireContext(), null).apply { plot(points, linear = true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(90)))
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
        content.note.setOnClickListener {
            dialog.dismiss()
            editNote(entity)
        }
        content.favorite.setText(if (entity.favorite) R.string.star_remove else R.string.star_add)
        content.favorite.setOnClickListener {
            dialog.dismiss()
            change { LiangApp.instance.records.setFavorite(entity.id, !entity.favorite) }
        }
        content.btnDelete.setOnClickListener {
            dialog.dismiss()
            confirmDelete(listOf(entity))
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
        selected = null
        exitBatch.isEnabled = false
        binding.list.adapter = null
        adapter.submitList(emptyList())
        _binding = null
        super.onDestroyView()
    }
}
