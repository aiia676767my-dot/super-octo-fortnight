package com.autoclicker.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.autoclicker.app.data.PresetRepository
import com.autoclicker.app.model.ClickConfig
import com.autoclicker.app.overlay.OverlayController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Accessibility service that owns the gesture dispatcher and floating overlay controls.
 */
class AutoClickerAccessibilityService : AccessibilityService() {

    private lateinit var repository: PresetRepository
    private lateinit var gestureEngine: GestureEngine
    private var overlayController: OverlayController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        repository = PresetRepository(this)
        gestureEngine = GestureEngine(
            service = this,
            screenBoundsProvider = { getScreenDimensions() },
            onStateChanged = { running ->
                _isRunning.value = running
                overlayController?.setRunningState(running)
            },
            onCycleUpdated = { cycle ->
                _currentCycle.value = cycle
                overlayController?.updateCycleCount(cycle)
            },
            onCompleted = { message ->
                if (!message.isNullOrBlank()) {
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                }
            }
        )
        _serviceConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No window event inspection required; gestures are triggered explicitly by the user.
    }

    override fun onInterrupt() {
        stopClicking()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        if (::gestureEngine.isInitialized) {
            gestureEngine.release()
        }
        overlayController?.hide()
        overlayController = null
        _isRunning.value = false
        _overlayVisible.value = false
        _serviceConnected.value = false
        if (instance === this) {
            instance = null
        }
    }

    fun showOverlay(config: ClickConfig = repository.getActivePreset()) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Разрешите показ поверх других окон", Toast.LENGTH_SHORT).show()
            return
        }
        val active = config.deepCopy()
        repository.setActivePresetId(active.id)
        if (overlayController == null) {
            overlayController = OverlayController(
                context = this,
                repository = repository,
                onTogglePlay = {
                    if (gestureEngine.isRunning) {
                        stopClicking()
                    } else {
                        startClicking()
                    }
                },
                onCloseOverlay = {
                    hideOverlay()
                }
            )
        }
        overlayController?.show(active)
        _overlayVisible.value = true
    }

    fun hideOverlay() {
        stopClicking()
        overlayController?.hide()
        _overlayVisible.value = false
    }

    fun startClicking() {
        val currentConfig = overlayController?.getCurrentConfig() ?: repository.getActivePreset()
        overlayController?.syncCoordinatesFromViews()
        val updatedConfig = overlayController?.getCurrentConfig() ?: currentConfig
        repository.upsertPreset(updatedConfig)
        gestureEngine.start(updatedConfig)
    }

    fun stopClicking() {
        if (::gestureEngine.isInitialized) {
            gestureEngine.stop()
        }
    }

    fun reloadConfigIfVisible(config: ClickConfig) {
        if (_overlayVisible.value) {
            stopClicking()
            overlayController?.show(config.deepCopy())
        }
    }

    private fun getScreenDimensions(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    companion object {
        @Volatile
        var instance: AutoClickerAccessibilityService? = null
            private set

        private val _serviceConnected = MutableStateFlow(false)
        val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

        private val _overlayVisible = MutableStateFlow(false)
        val overlayVisible: StateFlow<Boolean> = _overlayVisible.asStateFlow()

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _currentCycle = MutableStateFlow(0)
        val currentCycle: StateFlow<Int> = _currentCycle.asStateFlow()
    }
}
