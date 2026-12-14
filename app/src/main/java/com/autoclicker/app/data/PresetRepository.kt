package com.autoclicker.app.data

import android.content.Context
import android.content.SharedPreferences
import com.autoclicker.app.model.ActionType
import com.autoclicker.app.model.ClickAction
import com.autoclicker.app.model.ClickConfig
import com.autoclicker.app.model.StopCondition
import org.json.JSONArray
import org.json.JSONObject

/**
 * Serializes and deserializes [ClickConfig] objects to/from JSON.
 */
object ConfigSerializer {

    fun toJson(configs: List<ClickConfig>): String {
        val array = JSONArray()
        for (config in configs) {
            array.put(configToJsonObject(config))
        }
        return array.toString()
    }

    fun fromJson(raw: String): List<ClickConfig> {
        if (raw.isBlank()) return emptyList()
        val array = JSONArray(raw)
        val result = ArrayList<ClickConfig>(array.length())
        for (i in 0 until array.length()) {
            result.add(jsonObjectToConfig(array.getJSONObject(i)))
        }
        return result
    }

    fun configToJsonObject(config: ClickConfig): JSONObject {
        val actionsArray = JSONArray()
        for (action in config.actions) {
            actionsArray.put(
                JSONObject().apply {
                    put("id", action.id)
                    put("type", action.type.name)
                    put("x", action.x.toDouble())
                    put("y", action.y.toDouble())
                    put("endX", action.endX.toDouble())
                    put("endY", action.endY.toDouble())
                    put("delayAfterMs", action.delayAfterMs)
                    put("durationMs", action.durationMs)
                    put("repeatCount", action.repeatCount)
                }
            )
        }
        return JSONObject().apply {
            put("id", config.id)
            put("name", config.name)
            put("stopCondition", config.stopCondition.name)
            put("targetCycles", config.targetCycles)
            put("targetDurationSec", config.targetDurationSec)
            put("randomOffsetPx", config.randomOffsetPx)
            put("randomDelayMs", config.randomDelayMs)
            put("actions", actionsArray)
        }
    }

    fun jsonObjectToConfig(obj: JSONObject): ClickConfig {
        val actionsArray = obj.optJSONArray("actions") ?: JSONArray()
        val actions = ArrayList<ClickAction>(actionsArray.length())
        for (i in 0 until actionsArray.length()) {
            val aObj = actionsArray.getJSONObject(i)
            val type = runCatching {
                ActionType.valueOf(aObj.optString("type", ActionType.TAP.name))
            }.getOrDefault(ActionType.TAP)
            val x = aObj.optDouble("x", 500.0).toFloat()
            val y = aObj.optDouble("y", 800.0).toFloat()
            actions.add(
                ClickAction(
                    id = aObj.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    type = type,
                    x = x,
                    y = y,
                    endX = aObj.optDouble("endX", x.toDouble()).toFloat(),
                    endY = aObj.optDouble("endY", y.toDouble()).toFloat(),
                    delayAfterMs = aObj.optLong("delayAfterMs", 200L).coerceAtLeast(10L),
                    durationMs = aObj.optLong("durationMs", 50L).coerceAtLeast(10L),
                    repeatCount = aObj.optInt("repeatCount", 1).coerceAtLeast(1)
                )
            )
        }
        val stopCondition = runCatching {
            StopCondition.valueOf(obj.optString("stopCondition", StopCondition.INFINITE.name))
        }.getOrDefault(StopCondition.INFINITE)

        return ClickConfig(
            id = obj.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
            name = obj.optString("name", "Пресет"),
            actions = actions,
            stopCondition = stopCondition,
            targetCycles = obj.optInt("targetCycles", 10).coerceAtLeast(1),
            targetDurationSec = obj.optInt("targetDurationSec", 60).coerceAtLeast(1),
            randomOffsetPx = obj.optInt("randomOffsetPx", 0).coerceAtLeast(0),
            randomDelayMs = obj.optLong("randomDelayMs", 0L).coerceAtLeast(0L)
        )
    }
}

/**
 * Local storage for auto-clicker presets and active configuration selection.
 */
class PresetRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getAllPresets(): MutableList<ClickConfig> {
        val raw = prefs.getString(KEY_PRESETS, null)
        val parsed = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { ConfigSerializer.fromJson(raw) }.getOrDefault(emptyList())
        }
        if (parsed.isEmpty()) {
            val defaultPreset = createDefaultPreset()
            saveAllPresets(listOf(defaultPreset))
            setActivePresetId(defaultPreset.id)
            return mutableListOf(defaultPreset)
        }
        return parsed.toMutableList()
    }

    fun saveAllPresets(presets: List<ClickConfig>) {
        prefs.edit().putString(KEY_PRESETS, ConfigSerializer.toJson(presets)).apply()
    }

    fun upsertPreset(config: ClickConfig) {
        val list = getAllPresets()
        val index = list.indexOfFirst { it.id == config.id }
        val copy = config.deepCopy()
        if (index >= 0) {
            list[index] = copy
        } else {
            list.add(0, copy)
        }
        saveAllPresets(list)
    }

    fun deletePreset(id: String) {
        val list = getAllPresets().filterNot { it.id == id }
        saveAllPresets(list)
        if (getActivePresetId() == id) {
            val next = list.firstOrNull() ?: createDefaultPreset().also { saveAllPresets(listOf(it)) }
            setActivePresetId(next.id)
        }
    }

    fun getActivePresetId(): String? = prefs.getString(KEY_ACTIVE_ID, null)

    fun setActivePresetId(id: String) {
        prefs.edit().putString(KEY_ACTIVE_ID, id).apply()
    }

    fun getActivePreset(): ClickConfig {
        val presets = getAllPresets()
        val activeId = getActivePresetId()
        return (presets.firstOrNull { it.id == activeId } ?: presets.first()).deepCopy()
    }

    companion object {
        private const val PREFS_NAME = "autoclicker_presets"
        private const val KEY_PRESETS = "presets_json"
        private const val KEY_ACTIVE_ID = "active_preset_id"

        fun createDefaultPreset(name: String = "Быстрый тап"): ClickConfig {
            return ClickConfig(
                name = name,
                actions = mutableListOf(
                    ClickAction(
                        type = ActionType.TAP,
                        x = 540f,
                        y = 960f,
                        delayAfterMs = 300L,
                        durationMs = 50L,
                        repeatCount = 1
                    )
                )
            )
        }
    }
}
