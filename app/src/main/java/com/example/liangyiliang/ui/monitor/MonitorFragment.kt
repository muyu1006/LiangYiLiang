package com.example.liangyiliang.ui.monitor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.databinding.FragmentMonitorBinding
import com.example.liangyiliang.databinding.ItemMeterBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.ui.records.History
import com.example.liangyiliang.util.Format
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class MonitorFragment : BaseScreenFragment(R.layout.fragment_monitor) {
    private val vm by viewModels<MonitorViewModel>()
    private var dialog: AlertDialog? = null
    private var presets = listOf<List<Meter>>()
    private val cards = linkedMapOf<Meter, ItemMeterBinding>()
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (view != null) viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.lifecycle.withResumed { vm.start(granted) }
        }
    }

    private fun authorized() = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentMonitorBinding.bind(view)
        wireHeader()
        b.history.setOnClickListener { (requireActivity() as MainActivity).showHistoryFromTool(RecordType.MONITOR) }
        b.choose.setOnClickListener { choose() }
        b.star.setOnClickListener {
            val layout = vm.state.value.meters
            vm.preset(layout, layout in presets)
        }
        b.load.setOnClickListener {
            val choices = presets
            dialog = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.monitor_load)
                .setItems(choices.map { group -> group.joinToString(" · ") { it.title } }.toTypedArray()) { _, i ->
                    vm.arrange(choices[i])
                }.setNegativeButton(android.R.string.cancel, null).show()
        }
        b.primary.setOnClickListener {
            val s = vm.state.value
            when (s.mode) {
                Mode.LIVE -> vm.pause()
                Mode.FINISHED -> if (s.saved) b.history.performClick() else vm.save()
                else -> if (s.meters.any { it.needsMic } && !authorized()) permission.launch(Manifest.permission.RECORD_AUDIO)
                        else vm.start(authorized())
            }
        }
        b.secondary.setOnClickListener {
            if (vm.state.value.mode == Mode.FINISHED) vm.reset() else vm.finish()
        }
        b.settings.setOnClickListener {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, ("package:" + requireContext().packageName).toUri()))
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { vm.state.collect { render(b, it) } }
                launch {
                    vm.presets.collect { saved ->
                        presets = saved.sorted().mapNotNull(Meter::decode).filter { vm.supported.containsAll(it) }
                        render(b, vm.state.value)
                    }
                }
            }
        }
    }

    private fun choose() {
        val options = vm.supported
        val selected = vm.state.value.meters.toMutableList()
        val checks = BooleanArray(options.size) { options[it] in selected }
        val picker = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.monitor_limit)
            .setMultiChoiceItems(options.map { it.title }.toTypedArray(), checks) { d, i, checked ->
                val picker = d as AlertDialog
                if (!checked) selected.remove(options[i])
                else if (selected.size < 4) selected.add(options[i])
                else {
                    picker.listView.setItemChecked(i, false)
                    Toast.makeText(requireContext(), R.string.monitor_limit, Toast.LENGTH_SHORT).show()
                }
                picker.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = selected.size in 2..4
            }.setPositiveButton(android.R.string.ok) { _, _ -> vm.arrange(selected.toList()) }
            .setNegativeButton(android.R.string.cancel, null).show()
        picker.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = selected.size in 2..4
        dialog = picker
    }

    private fun render(b: FragmentMonitorBinding, s: Dashboard) {
        val ready = s.mode == Mode.READY
        val done = s.mode == Mode.FINISHED
        b.setup.isVisible = ready
        b.star.isEnabled = s.meters.size >= 2
        b.star.setText(if (s.meters in presets) R.string.monitor_unstar else R.string.monitor_star)
        b.load.isEnabled = presets.isNotEmpty()
        b.stage.text = when (s.mode) {
            Mode.READY -> "已选 ${s.meters.size} 项"
            Mode.LIVE -> "同步监测中"
            Mode.PAUSED -> "已暂停 · 硬件已释放"
            Mode.FINISHED -> "本次结果"
        }
        b.clock.text = getString(R.string.monitor_time, s.elapsed / 60000, s.elapsed / 1000 % 60)
        b.primary.setText(when (s.mode) {
            Mode.READY -> R.string.monitor_start
            Mode.LIVE -> R.string.monitor_pause
            Mode.PAUSED -> R.string.monitor_resume
            Mode.FINISHED -> if (s.saved) R.string.monitor_history else R.string.monitor_save
        })
        b.primary.isEnabled = s.meters.size >= 2 && !s.saving && (!done || s.readings.count { it.value.value != null } >= 2)
        b.secondary.isVisible = !ready
        b.secondary.isEnabled = !s.saving
        b.secondary.setText(if (done) R.string.monitor_again else R.string.monitor_end)
        b.settings.isVisible = (ready || s.mode == Mode.PAUSED) && s.meters.any { it.needsMic } && !authorized()
        b.info.text = s.message.ifBlank {
            when {
                vm.supported.size < 2 -> "可用仪表不足两个，请检查本机传感器。"
                ready -> "仅列出本机支持的仪表。切到后台会暂停，返回后手动继续。"
                else -> "曲线从左到右，各仪表独立缩放。分贝为相对读数。"
            }
        }
        if (cards.keys.toList() != s.meters) {
            cards.clear()
            b.grid.removeAllViews()
            val gap = resources.getDimensionPixelSize(R.dimen.space_8)
            s.meters.chunked(if (s.meters.size == 2) 1 else 2).forEach { group ->
                val row = LinearLayout(requireContext()).apply { isBaselineAligned = false }
                b.grid.addView(row, LinearLayout.LayoutParams(-1, -2))
                group.forEachIndexed { i, meter ->
                    val item = ItemMeterBinding.inflate(layoutInflater, row, false)
                    item.title.text = meter.title
                    item.position.text = getString(R.string.monitor_position, cards.size + 1)
                    item.root.setOnClickListener { vm.arrange(listOf(meter) + (s.meters - meter)) }
                    if (i > 0) (item.root.layoutParams as LinearLayout.LayoutParams).marginStart = gap
                    row.addView(item.root)
                    cards[meter] = item
                }
            }
        }
        for ((meter, item) in cards) {
            val channel = s.readings[meter]
            item.root.isEnabled = ready
            item.root.isClickable = ready
            val value = channel?.value
            item.reading.text = if (ready) meter.unit else value?.let { "${Format.one(it.toFloat())} ${meter.unit}" } ?: "—"
            item.chart.isVisible = !ready
            val points = channel?.curve.orEmpty()
            item.chart.plot(if (meter == Meter.COMPASS) History.unwrap(points) else points, linear = true)
            item.hint.text = when {
                ready -> if (meter.needsMic) "麦克风" else "传感器"
                value == null -> if (done) "无有效读数" else "等待读数"
                channel.hint.isNotEmpty() -> channel.hint
                else -> "${Format.one(points.min().toFloat())} – ${Format.one(points.max().toFloat())} ${meter.unit}"
            }
        }
    }

    override fun onPause() {
        vm.pause()
        super.onPause()
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        dialog = null
        cards.clear()
        super.onDestroyView()
    }
}
