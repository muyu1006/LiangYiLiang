package com.example.liangyiliang.ui.calibration

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.data.PrefsRepository
import com.example.liangyiliang.databinding.FragmentCalibrationBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import kotlinx.coroutines.launch

class CalibrationFragment : BaseScreenFragment() {

    private var _binding: FragmentCalibrationBinding? = null
    private val binding get() = _binding!!

    private val prefs get() = LiangApp.instance.prefs
    private var offset = PrefsRepository.DEFAULT_DB_OFFSET

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentCalibrationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        setTitle(getString(R.string.calibration_title))

        binding.seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                offset = PrefsRepository.MIN_DB_OFFSET + progress
                render()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        binding.btnSave.setOnClickListener { save() }
        binding.btnReset.setOnClickListener {
            offset = PrefsRepository.DEFAULT_DB_OFFSET
            binding.seek.progress = offset - PrefsRepository.MIN_DB_OFFSET
            render()
            save()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                prefs.dbOffset.collect { value ->
                    offset = value
                    binding.seek.progress = value - PrefsRepository.MIN_DB_OFFSET
                    render()
                }
            }
        }
    }

    private fun render() {
        binding.tvOffset.text = "$offset dB"
        binding.tvFormula.text = buildString {
            append("显示分贝 = 相对电平 + 偏移\n")
            append("当前          + $offset dB\n")
            append("满量程 0 dB 对应 $offset dB\n")
            append("调节偏移可使本机读数与其他声级计对齐")
        }
    }

    private fun save() {
        viewLifecycleOwner.lifecycleScope.launch {
            prefs.setDbOffset(offset)
            Toast.makeText(requireContext(), getString(R.string.calibration_saved), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
