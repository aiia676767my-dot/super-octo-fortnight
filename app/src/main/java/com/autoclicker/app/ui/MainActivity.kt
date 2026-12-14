package com.autoclicker.app.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.autoclicker.app.R
import com.autoclicker.app.data.PresetRepository
import com.autoclicker.app.databinding.ActivityMainBinding
import com.autoclicker.app.model.ClickConfig
import com.autoclicker.app.model.StopCondition
import com.autoclicker.app.service.AutoClickerAccessibilityService
import kotlinx.coroutines.launch

/**
 * Entry activity for granting required permissions, managing presets, and launching the overlay.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repository: PresetRepository
    private lateinit var presetAdapter: PresetAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repository = PresetRepository(this)
        setupRecyclerView()
        setupClickListeners()
        observeServiceState()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionUi()
        refreshPresets()
    }

    private fun setupRecyclerView() {
        presetAdapter = PresetAdapter(
            onSelectPreset = { config ->
                repository.setActivePresetId(config.id)
                AutoClickerAccessibilityService.instance?.reloadConfigIfVisible(config)
                refreshPresets()
                Toast.makeText(this, "Выбран пресет «${config.name}»", Toast.LENGTH_SHORT).show()
            },
            onLaunchPreset = { config ->
                repository.setActivePresetId(config.id)
                refreshPresets()
                launchOverlay(config)
            },
            onDeletePreset = { config ->
                confirmDeletePreset(config)
            }
        )
        binding.rvPresets.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = presetAdapter
        }
    }

    private fun setupClickListeners() {
        binding.btnGrantOverlay.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        binding.btnGrantAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        binding.btnToggleOverlay.setOnClickListener {
            val service = AutoClickerAccessibilityService.instance
            if (AutoClickerAccessibilityService.overlayVisible.value && service != null) {
                service.hideOverlay()
            } else {
                launchOverlay(repository.getActivePreset())
            }
        }

        binding.btnCreatePreset.setOnClickListener {
            showCreatePresetDialog()
        }
    }

    private fun observeServiceState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    AutoClickerAccessibilityService.serviceConnected.collect {
                        refreshPermissionUi()
                    }
                }
                launch {
                    AutoClickerAccessibilityService.overlayVisible.collect { visible ->
                        binding.btnToggleOverlay.text = if (visible) {
                            getString(R.string.hide_overlay)
                        } else {
                            getString(R.string.show_overlay)
                        }
                    }
                }
                launch {
                    AutoClickerAccessibilityService.isRunning.collect { running ->
                        binding.tvEngineStatus.text = if (running) {
                            getString(R.string.engine_status_running)
                        } else {
                            getString(R.string.engine_status_idle)
                        }
                    }
                }
            }
        }
    }

    private fun launchOverlay(config: ClickConfig) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, R.string.need_overlay_permission, Toast.LENGTH_LONG).show()
            return
        }
        val service = AutoClickerAccessibilityService.instance
        if (service == null || !isAccessibilityServiceEnabled(this)) {
            Toast.makeText(this, R.string.need_accessibility_permission, Toast.LENGTH_LONG).show()
            return
        }
        service.showOverlay(config)
    }

    private fun refreshPermissionUi() {
        val overlayGranted = Settings.canDrawOverlays(this)
        val accessibilityGranted = isAccessibilityServiceEnabled(this) &&
            AutoClickerAccessibilityService.serviceConnected.value

        binding.tvOverlayStatus.text = if (overlayGranted) {
            getString(R.string.status_granted)
        } else {
            getString(R.string.status_required)
        }
        binding.btnGrantOverlay.isEnabled = !overlayGranted

        binding.tvAccessibilityStatus.text = if (accessibilityGranted) {
            getString(R.string.status_granted)
        } else {
            getString(R.string.status_required)
        }
        binding.btnGrantAccessibility.isEnabled = !accessibilityGranted
    }

    private fun refreshPresets() {
        val presets = repository.getAllPresets()
        val activeId = repository.getActivePresetId()
        presetAdapter.submitList(presets, activeId)
    }

    private fun showCreatePresetDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.preset_name_hint)
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.new_preset_title)
            .setView(input)
            .setPositiveButton(R.string.create) { _, _ ->
                val name = input.text.toString().trim().ifEmpty {
                    "Пресет ${repository.getAllPresets().size + 1}"
                }
                val newPreset = PresetRepository.createDefaultPreset(name)
                repository.upsertPreset(newPreset)
                repository.setActivePresetId(newPreset.id)
                refreshPresets()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDeletePreset(config: ClickConfig) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_preset_title)
            .setMessage(getString(R.string.delete_preset_message, config.name))
            .setPositiveButton(R.string.delete) { _, _ ->
                repository.deletePreset(config.id)
                refreshPresets()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    companion object {
        fun isAccessibilityServiceEnabled(context: Context): Boolean {
            val expectedComponent = ComponentName(
                context,
                AutoClickerAccessibilityService::class.java
            ).flattenToString()
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                if (splitter.next().equals(expectedComponent, ignoreCase = true)) {
                    return true
                }
            }
            return false
        }

        fun formatStopCondition(config: ClickConfig): String = when (config.stopCondition) {
            StopCondition.INFINITE -> "Бесконечно"
            StopCondition.BY_COUNT -> "${config.targetCycles} цикл."
            StopCondition.BY_TIME -> "${config.targetDurationSec} сек."
        }
    }
}
