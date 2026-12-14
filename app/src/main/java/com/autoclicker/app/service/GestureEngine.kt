package com.autoclicker.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.SystemClock
import com.autoclicker.app.model.ActionType
import com.autoclicker.app.model.ClickAction
import com.autoclicker.app.model.ClickConfig
import com.autoclicker.app.model.StopCondition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.random.Random

/**
 * Executes sequences of tap and swipe gestures via [AccessibilityService.dispatchGesture].
 */
class GestureEngine(
    private val service: AccessibilityService,
    private val screenBoundsProvider: () -> Pair<Int, Int>,
    private val onStateChanged: (Boolean) -> Unit,
    private val onCycleUpdated: (Int) -> Unit,
    private val onCompleted: (String?) -> Unit
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var executionJob: Job? = null

    val isRunning: Boolean
        get() = executionJob?.isActive == true

    fun start(config: ClickConfig) {
        if (isRunning) return
        val actionsSnapshot = config.actions.map { it.deepCopy() }
        if (actionsSnapshot.isEmpty()) {
            onCompleted("Добавьте хотя бы одну точку перед запуском")
            return
        }

        val configSnapshot = config.deepCopy()
        onStateChanged(true)
        onCycleUpdated(0)

        executionJob = scope.launch {
            var completedReason: String? = null
            try {
                var cycle = 0
                val startElapsedMs = SystemClock.elapsedRealtime()
                val timeLimitMs = configSnapshot.targetDurationSec.coerceAtLeast(1) * 1000L

                while (isActive) {
                    if (shouldStop(configSnapshot, cycle, startElapsedMs, timeLimitMs)) {
                        completedReason = "Выполнение завершено"
                        break
                    }

                    for (action in actionsSnapshot) {
                        val repeats = action.repeatCount.coerceAtLeast(1)
                        for (rep in 0 until repeats) {
                            if (!isActive || shouldStop(configSnapshot, cycle, startElapsedMs, timeLimitMs)) {
                                break
                            }
                            dispatchSingleAction(action, configSnapshot)
                            val jitterDelay = if (configSnapshot.randomDelayMs > 0L) {
                                Random.nextLong(0L, configSnapshot.randomDelayMs + 1L)
                            } else {
                                0L
                            }
                            val waitMs = (action.delayAfterMs + jitterDelay).coerceAtLeast(10L)
                            delay(waitMs)
                        }
                        if (!isActive || shouldStop(configSnapshot, cycle, startElapsedMs, timeLimitMs)) {
                            break
                        }
                    }

                    if (!isActive) break
                    cycle++
                    onCycleUpdated(cycle)

                    if (shouldStop(configSnapshot, cycle, startElapsedMs, timeLimitMs)) {
                        completedReason = "Выполнение завершено (циклов: $cycle)"
                        break
                    }
                }
            } finally {
                onStateChanged(false)
                if (completedReason != null) {
                    onCompleted(completedReason)
                }
            }
        }
    }

    fun stop() {
        executionJob?.cancel()
        executionJob = null
        onStateChanged(false)
    }

    fun release() {
        stop()
        scope.cancel()
    }

    private fun shouldStop(
        config: ClickConfig,
        completedCycles: Int,
        startElapsedMs: Long,
        timeLimitMs: Long
    ): Boolean {
        return when (config.stopCondition) {
            StopCondition.INFINITE -> false
            StopCondition.BY_COUNT -> completedCycles >= config.targetCycles.coerceAtLeast(1)
            StopCondition.BY_TIME -> (SystemClock.elapsedRealtime() - startElapsedMs) >= timeLimitMs
        }
    }

    private suspend fun dispatchSingleAction(action: ClickAction, config: ClickConfig): Boolean {
        val (screenW, screenH) = screenBoundsProvider()
        val maxX = (screenW - 2).coerceAtLeast(10).toFloat()
        val maxY = (screenH - 2).coerceAtLeast(10).toFloat()

        val offsetRange = config.randomOffsetPx.coerceAtLeast(0)
        val dx = if (offsetRange > 0) Random.nextInt(-offsetRange, offsetRange + 1).toFloat() else 0f
        val dy = if (offsetRange > 0) Random.nextInt(-offsetRange, offsetRange + 1).toFloat() else 0f

        val startX = (action.x + dx).coerceIn(1f, maxX)
        val startY = (action.y + dy).coerceIn(1f, maxY)

        val path = Path().apply {
            moveTo(startX, startY)
            if (action.type == ActionType.SWIPE) {
                val endX = (action.endX + dx).coerceIn(1f, maxX)
                val endY = (action.endY + dy).coerceIn(1f, maxY)
                lineTo(endX, endY)
            }
        }

        val minDuration = if (action.type == ActionType.SWIPE) 50L else 10L
        val duration = action.durationMs.coerceIn(minDuration, 60_000L)
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        return suspendCancellableCoroutine { cont ->
            val dispatched = service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!dispatched && cont.isActive) {
                cont.resume(false)
            }
        }
    }
}
