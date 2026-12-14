package com.autoclicker.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.autoclicker.app.databinding.ItemPresetBinding
import com.autoclicker.app.model.ActionType
import com.autoclicker.app.model.ClickConfig

/**
 * Adapter for displaying and managing saved auto-clicker presets.
 */
class PresetAdapter(
    private val onSelectPreset: (ClickConfig) -> Unit,
    private val onLaunchPreset: (ClickConfig) -> Unit,
    private val onDeletePreset: (ClickConfig) -> Unit
) : RecyclerView.Adapter<PresetAdapter.PresetViewHolder>() {

    private val items = mutableListOf<ClickConfig>()
    private var activeId: String? = null

    fun submitList(newItems: List<ClickConfig>, activePresetId: String?) {
        items.clear()
        items.addAll(newItems)
        activeId = activePresetId
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PresetViewHolder {
        val binding = ItemPresetBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return PresetViewHolder(binding)
    }

    override fun onBindViewHolder(holder: PresetViewHolder, position: Int) {
        holder.bind(items[position], items[position].id == activeId)
    }

    override fun getItemCount(): Int = items.size

    inner class PresetViewHolder(
        private val binding: ItemPresetBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(config: ClickConfig, isActive: Boolean) {
            val tapCount = config.actions.count { it.type == ActionType.TAP }
            val swipeCount = config.actions.count { it.type == ActionType.SWIPE }
            val modeText = MainActivity.formatStopCondition(config)

            binding.tvPresetName.text = config.name
            binding.tvPresetDetails.text =
                "Тапов: $tapCount • Свайпов: $swipeCount • $modeText"
            binding.tvActiveBadge.visibility = if (isActive) View.VISIBLE else View.GONE

            binding.root.setOnClickListener { onSelectPreset(config) }
            binding.btnLaunchPreset.setOnClickListener { onLaunchPreset(config) }
            binding.btnDeletePreset.setOnClickListener { onDeletePreset(config) }
        }
    }
}
