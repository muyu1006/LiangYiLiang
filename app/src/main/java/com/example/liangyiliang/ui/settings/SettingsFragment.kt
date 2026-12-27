package com.example.liangyiliang.ui.settings

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.BuildConfig
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.R
import com.example.liangyiliang.data.PrefsRepository
import com.example.liangyiliang.databinding.FragmentSettingsBinding
import com.example.liangyiliang.databinding.ItemSettingBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.ui.home.FavoriteTools
import com.example.liangyiliang.ui.home.FavoritesFragment
import com.example.liangyiliang.util.Format
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class SettingsFragment : BaseScreenFragment(R.layout.fragment_settings) {
    private val prefs get() = LiangApp.instance.prefs
    private val themes = linkedMapOf(
        PrefsRepository.THEME_LIGHT to R.string.settings_theme_light,
        PrefsRepository.THEME_DARK to R.string.settings_theme_dark,
        PrefsRepository.THEME_SYSTEM to R.string.settings_theme_system
    )
    private var popup: AlertDialog? = null
    private var declination: Float? = null
    private var theme = PrefsRepository.THEME_DARK

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentSettingsBinding.bind(view)
        val host = requireActivity() as MainActivity
        val device = DeviceInfo(host)
        b.deviceName.text = device.name
        b.system.text = getString(R.string.profile_system, Build.VERSION.RELEASE, device.sensorCount)
        b.support.text = getString(R.string.profile_support, device.supported.size, device.total)
        b.device.setOnClickListener { info(R.string.profile_device, device.describe(host)) }

        b.rowCalibration.setup(R.string.profile_calibrate, R.drawable.ic_target) { host.openCalibration() }
        b.rowDeclination.setup(R.string.settings_declination, R.drawable.ic_declination, R.color.secondary) { popup = editDeclination(declination) }
        b.rowHardware.setup(R.string.profile_hardware, R.drawable.ic_shield) { hardware(device) }
        b.rowTheme.setup(R.string.settings_theme, R.drawable.ic_theme, R.color.violet) { chooseTheme() }
        b.rowData.setup(R.string.profile_data, R.drawable.ic_data, R.color.secondary) {
            popup = dialog(R.string.profile_data)
                .setItems(arrayOf(getString(R.string.profile_history), getString(R.string.profile_all), getString(R.string.storage_backup))) { _, item ->
                    when (item) {
                        0 -> host.openRecords()
                        1 -> requestCsv()
                        else -> host.open(com.example.liangyiliang.ui.records.MaintenanceFragment())
                    }
                }.show()
        }
        b.rowAbout.setup(R.string.settings_about, R.drawable.ic_info) {
            popup = dialog(R.string.settings_about).setIcon(R.drawable.ic_launcher_icon)
                .setMessage(getString(R.string.profile_about_text, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
                .setPositiveButton(android.R.string.ok, null).show()
        }
        b.rowAbout.value.text = getString(R.string.profile_version, BuildConfig.VERSION_NAME)
        b.rowGuide.setup(R.string.profile_guide, R.drawable.ic_book, R.color.secondary) {
            info(R.string.profile_guide, getText(R.string.profile_guide_text))
        }
        b.rowNotes.setup(R.string.profile_notes, R.drawable.ic_ruler, R.color.amber) {
            info(R.string.profile_notes, getText(R.string.profile_notes_text))
        }
        b.rowPrivacy.setup(R.string.profile_privacy, R.drawable.ic_lock) {
            info(R.string.profile_privacy, getText(R.string.profile_privacy_text))
        }
        b.rowDeclination.root.isEnabled = false
        b.rowTheme.root.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    prefs.dbOffset.collect {
                        b.rowCalibration.hint.isVisible = true
                        b.rowCalibration.hint.text = getString(R.string.settings_calibration_desc, it.toString())
                    }
                }
                launch {
                    prefs.configuredDeclination.collect {
                        declination = it
                        b.rowDeclination.value.text = it?.let { angle -> getString(R.string.profile_angle, Format.one(angle)) }
                            ?: getString(R.string.profile_magnetic)
                        b.rowDeclination.root.isEnabled = true
                    }
                }
                launch {
                    prefs.theme.collect {
                        theme = it
                        b.rowTheme.value.setText(themes[it] ?: R.string.settings_theme_dark)
                        b.rowTheme.root.isEnabled = true
                    }
                }
                launch {
                    prefs.favoriteTools.collect {
                        val tools = FavoriteTools.decode(it)
                        b.rowFavorites.setup(R.string.profile_favorites, R.drawable.ic_star, R.color.amber) {
                            host.open(FavoritesFragment.newInstance(tools))
                        }
                        b.rowFavorites.value.text = getString(R.string.achievement_total, tools.size, FavoriteTools.LIMIT)
                    }
                }
            }
        }
    }

    private fun ItemSettingBinding.setup(label: Int, image: Int, color: Int = R.color.accent, click: () -> Unit) {
        title.setText(label)
        icon.setImageResource(image)
        icon.setColorFilter(requireContext().getColor(color))
        root.setOnClickListener { click() }
    }

    private fun dialog(title: Int) = MaterialAlertDialogBuilder(requireContext()).setTitle(title)

    private fun info(title: Int, content: CharSequence) {
        popup = dialog(title).setMessage(content).setPositiveButton(android.R.string.ok, null).show()
    }

    private fun hardware(device: DeviceInfo) {
        val context = requireContext()
        val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        for (item in device.hardware) {
            val row = ItemSettingBinding.inflate(layoutInflater, rows, true)
            row.root.isFocusable = false
            row.icon.setImageResource(item.icon)
            row.icon.setColorFilter(context.getColor(if (item.supported) item.color else R.color.text_tertiary))
            row.title.setText(item.label)
            row.arrow.isVisible = false
            val permission = item.permission?.takeIf { item.supported }?.let {
                val label = if (it == android.Manifest.permission.CAMERA) "相机" else "麦克风"
                if (context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED) "$label 已授权" else "$label 未授权"
            }
            row.hint.isVisible = true
            row.hint.text = listOfNotNull(item.tools, permission).joinToString("\n")
            row.value.setText(if (item.supported) R.string.supported else R.string.unsupported)
            row.value.setTextColor(context.getColor(if (item.supported) R.color.success else R.color.text_tertiary))
        }
        popup = dialog(R.string.profile_hardware).setView(ScrollView(context).apply { addView(rows) })
            .setPositiveButton(android.R.string.ok, null).show()
    }

    private fun chooseTheme() {
        val keys = themes.keys.toList()
        popup = dialog(R.string.settings_theme)
            .setSingleChoiceItems(themes.values.map { getString(it) }.toTypedArray(), keys.indexOf(theme)) { dialog, index ->
                dialog.dismiss()
                val next = keys[index]
                if (next != theme) requireActivity().lifecycleScope.launch {
                    prefs.setTheme(next)
                    AppCompatDelegate.setDefaultNightMode(LiangApp.nightModeOf(next))
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    override fun onDestroyView() {
        popup?.dismiss()
        popup = null
        super.onDestroyView()
    }
}

internal fun androidx.fragment.app.Fragment.editDeclination(declination: Float?): AlertDialog {
    val prefs = LiangApp.instance.prefs
    val input = EditText(requireContext()).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        hint = getString(R.string.profile_magnetic)
        setBackgroundResource(R.drawable.bg_input)
        val spacing = resources.getDimensionPixelSize(R.dimen.space_12)
        setPadding(spacing, spacing, spacing, spacing)
        declination?.let { text.append(it.toString()) }
        selectAll()
    }
    val container = LinearLayout(requireContext()).apply {
        val pad = resources.getDimensionPixelSize(R.dimen.space_20)
        setPadding(pad, pad / 2, pad, 0)
        addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }
    val editor = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.settings_declination).setMessage(R.string.declination_lead)
        .setView(container)
        .setNeutralButton(R.string.profile_magnetic) { _, _ ->
            requireActivity().lifecycleScope.launch { prefs.clearDeclination() }
        }
        .setPositiveButton(android.R.string.ok, null)
        .setNegativeButton(android.R.string.cancel, null).show()
    editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val value = input.text.toString().trim().replace(',', '.').toFloatOrNull()
        if (value == null || value !in -30f..30f) input.error = getString(R.string.profile_invalid)
        else {
            requireActivity().lifecycleScope.launch { prefs.setDeclination(value) }
            editor.dismiss()
        }
    }
    return editor
}
