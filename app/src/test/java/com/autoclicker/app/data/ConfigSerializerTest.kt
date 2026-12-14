package com.autoclicker.app.data

import com.autoclicker.app.model.ActionType
import com.autoclicker.app.model.ClickAction
import com.autoclicker.app.model.ClickConfig
import com.autoclicker.app.model.StopCondition
import org.junit.Assert.assertEquals
import org.junit.Test

class ConfigSerializerTest {

    @Test
    fun roundTripSerializationPreservesAllFields() {
        val original = listOf(
            ClickConfig(
                id = "preset-1",
                name = "Фарм",
                actions = mutableListOf(
                    ClickAction(
                        id = "a1",
                        type = ActionType.TAP,
                        x = 120f,
                        y = 340f,
                        delayAfterMs = 250L,
                        durationMs = 60L,
                        repeatCount = 2
                    ),
                    ClickAction(
                        id = "a2",
                        type = ActionType.SWIPE,
                        x = 200f,
                        y = 800f,
                        endX = 200f,
                        endY = 300f,
                        delayAfterMs = 400L,
                        durationMs = 350L,
                        repeatCount = 1
                    )
                ),
                stopCondition = StopCondition.BY_COUNT,
                targetCycles = 15,
                targetDurationSec = 120,
                randomOffsetPx = 8,
                randomDelayMs = 45L
            )
        )

        val json = ConfigSerializer.toJson(original)
        val restored = ConfigSerializer.fromJson(json)

        assertEquals(1, restored.size)
        val cfg = restored.first()
        assertEquals("preset-1", cfg.id)
        assertEquals("Фарм", cfg.name)
        assertEquals(StopCondition.BY_COUNT, cfg.stopCondition)
        assertEquals(15, cfg.targetCycles)
        assertEquals(8, cfg.randomOffsetPx)
        assertEquals(45L, cfg.randomDelayMs)
        assertEquals(2, cfg.actions.size)
        assertEquals(ActionType.SWIPE, cfg.actions[1].type)
        assertEquals(300f, cfg.actions[1].endY, 0.01f)
    }
}
