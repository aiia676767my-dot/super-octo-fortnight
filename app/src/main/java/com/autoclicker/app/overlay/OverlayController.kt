package com.autoclicker.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.util.DisplayMetrics
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.autoclicker.app.R
import com.autoclicker.app.data.PresetRepository
import com.autoclicker.app.model.ActionType
import com.autoclicker.app.model.ClickAction
import com.autoclicker.app.model.ClickConfig
import com.autoclicker.app.model.StopCondition
import kotlin.math.abs

/**
 * Manages the floating control bar, draggable target markers, and swipe visual lines.
 */
class OverlayController(
    private val context: Context,
    private val repository: PresetRepository,
    private val onTogglePlay: () -> Unit,
    private val onCloseOverlay: () -> Unit
) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val themedContext = ContextThemeWrapper(context, R.style.Theme_AutoClicker_Overlay)
    private val inflater = LayoutInflater.from(themedContext)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var currentConfig: ClickConfig = repository.getActivePreset()
    private var isShown = false
    private var isRunning = false
    private var isCollapsed = false

    private var controlView: View? = null
    private var controlParams: WindowManager.LayoutParams? = null
    private var btnPlayPause: ImageButton? = null
    private var tvCycleStatus: TextView? = null
    private var collapsibleActionsGroup: LinearLayout? = null

    private var swipeLineView: SwipeLineOverlayView? = null

    private data class ActionMarkerBinding(
        val action: ClickAction,
        val primaryView: View,
        val primaryParams: WindowManager.LayoutParams,
        val endView: View? = null,
        val endParams: WindowManager.LayoutParams? = null
    )

    private val markerBindings = mutableListOf<ActionMarkerBinding>()

    fun show(config: ClickConfig) {
        currentConfig = config.deepCopy()
        if (!isShown) {
            createSwipeLineLayer()
            createControlPanel()
            isShown = true
        }
        rebuildMarkers()
        updateCycleCount(0)
        setRunningState(false)
    }

    fun hide() {
        if (!isShown) return
        clearMarkers()
        controlView?.let { safeRemoveView(it) }
        swipeLineView?.let { safeRemoveView(it) }
        controlView = null
        controlParams = null
        swipeLineView = null
        btnPlayPause = null
        tvCycleStatus = null
        collapsibleActionsGroup = null
        isShown = false
    }

    fun getCurrentConfig(): ClickConfig = currentConfig.deepCopy()

    fun setRunningState(running: Boolean) {
        isRunning = running
        btnPlayPause?.setImageResource(if (running) R.drawable.ic_pause else R.drawable.ic_play)
        btnPlayPause?.contentDescription = if (running) "Пауза" else "Старт"

        for (binding in markerBindings) {
            updateMarkerTouchability(binding.primaryView, binding.primaryParams, running)
            binding.endView?.let { endV ->
                binding.endParams?.let { endP ->
                    updateMarkerTouchability(endV, endP, running)
                }
            }
        }
    }

    fun updateCycleCount(cycle: Int) {
        tvCycleStatus?.text = if (cycle > 0) "#$cycle" else "${currentConfig.actions.size}т"
    }

    /**
     * Reads actual on-screen center coordinates from every marker view into [currentConfig].
     */
    fun syncCoordinatesFromViews() {
        val loc = IntArray(2)
        for (binding in markerBindings) {
            binding.primaryView.getLocationOnScreen(loc)
            binding.action.x = loc[0] + binding.primaryView.width / 2f
            binding.action.y = loc[1] + binding.primaryView.height / 2f
            if (binding.action.type == ActionType.SWIPE && binding.endView != null) {
                binding.endView.getLocationOnScreen(loc)
                binding.action.endX = loc[0] + binding.endView.width / 2f
                binding.action.endY = loc[1] + binding.endView.height / 2f
            } else {
                binding.action.endX = binding.action.x
                binding.action.endY = binding.action.y
            }
        }
    }

    private fun createSwipeLineLayer() {
        val view = SwipeLineOverlayView(context)
        val params = createOverlayLayoutParams(
            width = WindowManager.LayoutParams.MATCH_PARENT,
            height = WindowManager.LayoutParams.MATCH_PARENT,
            touchable = false
        )
        windowManager.addView(view, params)
        swipeLineView = view
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createControlPanel() {
        val view = inflater.inflate(R.layout.overlay_control_panel, null)
        val params = createOverlayLayoutParams(
            width = WindowManager.LayoutParams.WRAP_CONTENT,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            touchable = true
        ).apply {
            x = dpToPx(16)
            y = dpToPx(140)
        }

        val dragHandle = view.findViewById<View>(R.id.btnDragHandle)
        btnPlayPause = view.findViewById(R.id.btnPlayPause)
        tvCycleStatus = view.findViewById(R.id.tvCycleStatus)
        collapsibleActionsGroup = view.findViewById(R.id.collapsibleActionsGroup)

        attachDragListener(dragHandle, view, params, onMoved = {}, onClicked = {})

        btnPlayPause?.setOnClickListener {
            onTogglePlay()
        }

        view.findViewById<ImageButton>(R.id.btnAddTap).setOnClickListener {
            if (!isRunning) addTapAction()
        }

        view.findViewById<ImageButton>(R.id.btnAddSwipe).setOnClickListener {
            if (!isRunning) addSwipeAction()
        }

        view.findViewById<ImageButton>(R.id.btnRemoveLast).setOnClickListener {
            if (!isRunning && currentConfig.actions.isNotEmpty()) {
                syncCoordinatesFromViews()
                currentConfig.actions.removeAt(currentConfig.actions.lastIndex)
                saveAndRebuildMarkers()
            }
        }

        view.findViewById<ImageButton>(R.id.btnOverlaySettings).setOnClickListener {
            if (!isRunning) showPresetSettingsDialog()
        }

        view.findViewById<ImageButton>(R.id.btnCollapse).setOnClickListener {
            isCollapsed = !isCollapsed
            collapsibleActionsGroup?.visibility = if (isCollapsed) View.GONE else View.VISIBLE
        }

        view.findViewById<ImageButton>(R.id.btnCloseOverlay).setOnClickListener {
            syncCoordinatesFromViews()
            repository.upsertPreset(currentConfig)
            onCloseOverlay()
        }

        windowManager.addView(view, params)
        controlView = view
        controlParams = params
    }

    private fun addTapAction() {
        syncCoordinatesFromViews()
        val (w, h) = getScreenSize()
        val offset = (currentConfig.actions.size % 5) * dpToPx(24)
        val action = ClickAction(
            type = ActionType.TAP,
            x = (w / 2f) + offset - dpToPx(48),
            y = (h / 2f) + offset - dpToPx(48),
            delayAfterMs = 250L,
            durationMs = 50L
        )
        currentConfig.actions.add(action)
        saveAndRebuildMarkers()
    }

    private fun addSwipeAction() {
        syncCoordinatesFromViews()
        val (w, h) = getScreenSize()
        val offset = (currentConfig.actions.size % 4) * dpToPx(28)
        val action = ClickAction(
            type = ActionType.SWIPE,
            x = (w / 2f) - dpToPx(80) + offset,
            y = (h / 2f) + dpToPx(80),
            endX = (w / 2f) + dpToPx(80) + offset,
            endY = (h / 2f) - dpToPx(80),
            delayAfterMs = 350L,
            durationMs = 300L
        )
        currentConfig.actions.add(action)
        saveAndRebuildMarkers()
    }

    private fun saveAndRebuildMarkers() {
        repository.upsertPreset(currentConfig)
        rebuildMarkers()
        updateCycleCount(0)
    }

    private fun clearMarkers() {
        for (binding in markerBindings) {
            safeRemoveView(binding.primaryView)
            binding.endView?.let { safeRemoveView(it) }
        }
        markerBindings.clear()
        swipeLineView?.updateSegments(emptyList())
    }

    private fun rebuildMarkers() {
        clearMarkers()
        val markerSize = dpToPx(44)
        val halfMarker = markerSize / 2

        currentConfig.actions.forEachIndexed { index, action ->
            val stepNumber = index + 1
            if (action.type == ActionType.TAP) {
                val view = createMarkerView(
                    label = stepNumber.toString(),
                    bgRes = R.drawable.bg_target_tap
                )
                val params = createOverlayLayoutParams(markerSize, markerSize, touchable = !isRunning).apply {
                    x = (action.x - halfMarker).toInt()
                    y = (action.y - halfMarker).toInt()
                }
                attachDragListener(
                    touchView = view,
                    targetView = view,
                    params = params,
                    onMoved = { syncAndRedrawSwipes() },
                    onClicked = { if (!isRunning) showActionConfigDialog(index, action) }
                )
                windowManager.addView(view, params)
                markerBindings.add(ActionMarkerBinding(action, view, params))
            } else {
                val startView = createMarkerView(
                    label = "${stepNumber}S",
                    bgRes = R.drawable.bg_target_swipe_start
                )
                val startParams = createOverlayLayoutParams(markerSize, markerSize, touchable = !isRunning).apply {
                    x = (action.x - halfMarker).toInt()
                    y = (action.y - halfMarker).toInt()
                }
                val endView = createMarkerView(
                    label = "${stepNumber}E",
                    bgRes = R.drawable.bg_target_swipe_end
                )
                val endParams = createOverlayLayoutParams(markerSize, markerSize, touchable = !isRunning).apply {
                    x = (action.endX - halfMarker).toInt()
                    y = (action.endY - halfMarker).toInt()
                }

                attachDragListener(
                    touchView = startView,
                    targetView = startView,
                    params = startParams,
                    onMoved = { syncAndRedrawSwipes() },
                    onClicked = { if (!isRunning) showActionConfigDialog(index, action) }
                )
                attachDragListener(
                    touchView = endView,
                    targetView = endView,
                    params = endParams,
                    onMoved = { syncAndRedrawSwipes() },
                    onClicked = { if (!isRunning) showActionConfigDialog(index, action) }
                )

                windowManager.addView(startView, startParams)
                windowManager.addView(endView, endParams)
                markerBindings.add(ActionMarkerBinding(action, startView, startParams, endView, endParams))
            }
        }

        swipeLineView?.post { refreshSwipeLines() }
    }

    private fun syncAndRedrawSwipes() {
        syncCoordinatesFromViews()
        refreshSwipeLines()
    }

    private fun refreshSwipeLines() {
        val overlay = swipeLineView ?: return
        val overlayLoc = IntArray(2)
        overlay.getLocationOnScreen(overlayLoc)

        val startLoc = IntArray(2)
        val endLoc = IntArray(2)
        val segments = mutableListOf<SwipeLineSegment>()

        for (binding in markerBindings) {
            if (binding.action.type == ActionType.SWIPE && binding.endView != null) {
                binding.primaryView.getLocationOnScreen(startLoc)
                binding.endView.getLocationOnScreen(endLoc)
                val sx = startLoc[0] - overlayLoc[0] + binding.primaryView.width / 2f
                val sy = startLoc[1] - overlayLoc[1] + binding.primaryView.height / 2f
                val ex = endLoc[0] - overlayLoc[0] + binding.endView.width / 2f
                val ey = endLoc[1] - overlayLoc[1] + binding.endView.height / 2f
                segments.add(SwipeLineSegment(sx, sy, ex, ey))
            }
        }
        overlay.updateSegments(segments)
    }

    private fun createMarkerView(label: String, bgRes: Int): View {
        val view = inflater.inflate(R.layout.overlay_target_point, null)
        val tv = view.findViewById<TextView>(R.id.tvTargetNumber)
        tv.text = label
        tv.setBackgroundResource(bgRes)
        return view
    }

    private fun updateMarkerTouchability(view: View, params: WindowManager.LayoutParams, running: Boolean) {
        if (running) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            view.alpha = 0.4f
        } else {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            view.alpha = 1.0f
        }
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragListener(
        touchView: View,
        targetView: View,
        params: WindowManager.LayoutParams,
        onMoved: () -> Unit,
        onClicked: () -> Unit
    ) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        touchView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                    }
                    params.x = (initialX + dx).toInt()
                    params.y = (initialY + dy).toInt()
                    runCatching { windowManager.updateViewLayout(targetView, params) }
                    onMoved()
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        onClicked()
                    } else {
                        syncCoordinatesFromViews()
                        repository.upsertPreset(currentConfig)
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun showActionConfigDialog(index: Int, action: ClickAction) {
        syncCoordinatesFromViews()
        val dialogView = inflater.inflate(R.layout.dialog_point_config, null)
        val etDelay = dialogView.findViewById<EditText>(R.id.etDelayMs)
        val etDuration = dialogView.findViewById<EditText>(R.id.etDurationMs)
        val etRepeat = dialogView.findViewById<EditText>(R.id.etRepeatCount)

        etDelay.setText(action.delayAfterMs.toString())
        etDuration.setText(action.durationMs.toString())
        etRepeat.setText(action.repeatCount.toString())

        val titlePrefix = if (action.type == ActionType.TAP) "Точка" else "Свайп"
        val dialog = AlertDialog.Builder(themedContext)
            .setTitle("$titlePrefix #${index + 1}")
            .setView(dialogView)
            .setPositiveButton("Сохранить") { _, _ ->
                val minDuration = if (action.type == ActionType.SWIPE) 50L else 10L
                action.delayAfterMs = etDelay.text.toString().toLongOrNull()?.coerceAtLeast(10L) ?: action.delayAfterMs
                action.durationMs = etDuration.text.toString().toLongOrNull()?.coerceAtLeast(minDuration) ?: action.durationMs
                action.repeatCount = etRepeat.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: action.repeatCount
                repository.upsertPreset(currentConfig)
                Toast.makeText(context, "Параметры обновлены", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Удалить") { _, _ ->
                if (index in currentConfig.actions.indices) {
                    currentConfig.actions.removeAt(index)
                    saveAndRebuildMarkers()
                }
            }
            .setNegativeButton("Отмена", null)
            .create()

        dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        dialog.show()
    }

    private fun showPresetSettingsDialog() {
        syncCoordinatesFromViews()
        val dialogView = inflater.inflate(R.layout.dialog_preset_settings, null)
        val etName = dialogView.findViewById<EditText>(R.id.etPresetName)
        val spinnerStop = dialogView.findViewById<Spinner>(R.id.spinnerStopCondition)
        val etTargetCycles = dialogView.findViewById<EditText>(R.id.etTargetCycles)
        val etTargetSeconds = dialogView.findViewById<EditText>(R.id.etTargetSeconds)
        val etRandomOffset = dialogView.findViewById<EditText>(R.id.etRandomOffset)
        val etRandomDelay = dialogView.findViewById<EditText>(R.id.etRandomDelay)

        etName.setText(currentConfig.name)
        etTargetCycles.setText(currentConfig.targetCycles.toString())
        etTargetSeconds.setText(currentConfig.targetDurationSec.toString())
        etRandomOffset.setText(currentConfig.randomOffsetPx.toString())
        etRandomDelay.setText(currentConfig.randomDelayMs.toString())

        val options = listOf("Бесконечно", "По числу циклов", "По таймеру (сек)")
        spinnerStop.adapter = ArrayAdapter(themedContext, android.R.layout.simple_spinner_dropdown_item, options)
        spinnerStop.setSelection(currentConfig.stopCondition.ordinal)

        val dialog = AlertDialog.Builder(themedContext)
            .setTitle("Настройки пресета")
            .setView(dialogView)
            .setPositiveButton("Сохранить") { _, _ ->
                currentConfig.name = etName.text.toString().trim().ifEmpty { currentConfig.name }
                currentConfig.stopCondition = StopCondition.entries[spinnerStop.selectedItemPosition]
                currentConfig.targetCycles = etTargetCycles.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 10
                currentConfig.targetDurationSec = etTargetSeconds.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 60
                currentConfig.randomOffsetPx = etRandomOffset.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0
                currentConfig.randomDelayMs = etRandomDelay.text.toString().toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                repository.upsertPreset(currentConfig)
                Toast.makeText(context, "Пресет «${currentConfig.name}» сохранён", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .create()

        dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        dialog.show()
    }

    private fun createOverlayLayoutParams(
        width: Int,
        height: Int,
        touchable: Boolean
    ): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (!touchable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun safeRemoveView(view: View) {
        runCatching { windowManager.removeView(view) }
    }

    private fun getScreenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = windowManager.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    private fun dpToPx(dp: Int): Int =
        (dp * context.resources.displayMetrics.density).toInt()
}
