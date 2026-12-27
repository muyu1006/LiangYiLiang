package com.example.liangyiliang.ui.records

import android.app.Application
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.data.MeasurementBackup
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.databinding.FragmentMaintenanceBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MaintenanceFragment : BaseScreenFragment(R.layout.fragment_maintenance) {
    private val model by viewModels<MaintenanceModel>()
    private var dialog: AlertDialog? = null
    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let(model::backup)
    }
    private val open = registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::inspect)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentMaintenanceBinding.bind(view)
        wireHeader()
        b.backup.setOnClickListener { save.launch("liangyiliang-${System.currentTimeMillis()}.json") }
        b.restore.setOnClickListener { open.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }
        b.csv.setOnClickListener { requestCsv() }
        b.clear.setOnClickListener { model.prepareClear() }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    LiangApp.instance.records.all.collect {
                        b.count.text = getString(R.string.storage_count, it.size)
                    }
                }
                launch {
                    model.state.collect { s ->
                        b.message.text = s.message
                        listOf(b.clear, b.backup, b.restore, b.csv).forEach { it.isEnabled = !s.busy && s.pending == null }
                        if (s.pending != null && dialog?.isShowing != true) confirm(s.pending, s.deleting)
                    }
                }
            }
        }
    }

    private fun confirm(rows: List<RecordEntity>, deleting: Boolean, lastStep: Boolean = false) {
        val message = when {
            !deleting -> getString(R.string.storage_restore_check, rows.size)
            lastStep -> getString(R.string.storage_confirm, rows.size)
            else -> getString(R.string.storage_clear_check, rows.size, rows.count { it.favorite })
        }
        val action = when {
            !deleting -> R.string.storage_merge
            lastStep -> R.string.storage_clear
            else -> R.string.storage_continue
        }
        dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (deleting) R.string.storage_clear else R.string.open_backup)
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel) { _, _ -> model.cancel() }
            .setOnCancelListener { model.cancel() }
            .setPositiveButton(action) { _, _ ->
                if (deleting && !lastStep) confirm(rows, true, true) else model.commit()
            }.show()
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        dialog = null
        super.onDestroyView()
    }
}

class MaintenanceModel(app: Application) : AndroidViewModel(app) {
    data class State(
        val busy: Boolean = false, val message: String = "",
        val pending: List<RecordEntity>? = null, val deleting: Boolean = false
    )
    val state = MutableStateFlow(State())
    private val context = getApplication<Application>()
    private val records get() = LiangApp.instance.records

    private fun runJob(task: suspend () -> State) {
        if (state.value.busy) return
        state.value = State(true, context.getString(R.string.storage_busy))
        viewModelScope.launch {
            state.value = try {
                withContext(Dispatchers.IO) { task() }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                State(message = context.getString(R.string.storage_error))
            }
        }
    }

    // 先在私有缓存完成写入和大小检查，再向用户选定的位置复制。
    fun backup(uri: Uri) = runJob {
        val rows = records.loadAll()
        val file = File.createTempFile("measure", ".json", context.cacheDir)
        try {
            MeasurementBackup.write(file.outputStream(), rows)
            require(file.length() <= MeasurementBackup.MAX_BYTES)
            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { target ->
                file.inputStream().use { it.copyTo(target) }
            }
            State(message = context.getString(R.string.storage_saved, rows.size))
        } finally {
            file.delete()
        }
    }

    fun inspect(uri: Uri) = runJob {
        val file = File.createTempFile("restore", ".json", context.cacheDir)
        try {
            checkNotNull(context.contentResolver.openInputStream(uri)).use { source ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MeasurementBackup.MAX_BYTES)
                        output.write(buffer, 0, count)
                    }
                }
            }
            State(pending = file.inputStream().use(MeasurementBackup::read))
        } finally {
            file.delete()
        }
    }

    fun prepareClear() = runJob {
        val rows = records.loadAll()
        if (rows.isEmpty()) State(message = context.getString(R.string.empty_records))
        else State(pending = rows, deleting = true)
    }

    fun cancel() { state.value = State() }

    fun commit() {
        val request = state.value
        val rows = request.pending ?: return
        runJob {
            if (request.deleting) {
                State(message = context.getString(R.string.storage_cleared, records.clearSnapshot(rows)))
            } else {
                val added = records.mergeBackup(rows)
                State(message = context.getString(R.string.storage_restored, added, rows.size - added))
            }
        }
    }
}
