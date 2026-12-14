package com.autoclicker.app.model

import java.util.UUID

/**
 * Type of simulated pointer gesture.
 */
enum class ActionType {
    TAP,
    SWIPE
}

/**
 * Condition that determines when an active clicking session stops automatically.
 */
enum class StopCondition {
    INFINITE,
    BY_COUNT,
    BY_TIME
}

/**
 * Single click or swipe step in an auto-clicker sequence.
 */
data class ClickAction(
    val id: String = UUID.randomUUID().toString(),
    val type: ActionType = ActionType.TAP,
    var x: Float,
    var y: Float,
    var endX: Float = x,
    var endY: Float = y,
    var delayAfterMs: Long = 200L,
    var durationMs: Long = 50L,
    var repeatCount: Int = 1
) {
    fun deepCopy(): ClickAction = copy()
}

/**
 * Complete preset configuration containing a sequence of actions and execution rules.
 */
data class ClickConfig(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    val actions: MutableList<ClickAction> = mutableListOf(),
    var stopCondition: StopCondition = StopCondition.INFINITE,
    var targetCycles: Int = 10,
    var targetDurationSec: Int = 60,
    var randomOffsetPx: Int = 0,
    var randomDelayMs: Long = 0L
) {
    fun deepCopy(): ClickConfig = ClickConfig(
        id = id,
        name = name,
        actions = actions.map { it.deepCopy() }.toMutableList(),
        stopCondition = stopCondition,
        targetCycles = targetCycles,
        targetDurationSec = targetDurationSec,
        randomOffsetPx = randomOffsetPx,
        randomDelayMs = randomDelayMs
    )
}
