package com.example.liangyiliang.ui.home

import android.animation.TimeInterpolator
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.ItemModuleCardBinding

class ModuleAdapter(
    private val items: List<ModuleItem>,
    private val onClick: (ModuleItem) -> Unit
) : RecyclerView.Adapter<ModuleAdapter.CardHolder>() {

    private val animated = HashSet<Int>()

    class CardHolder(val binding: ItemModuleCardBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardHolder {
        val binding = ItemModuleCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return CardHolder(binding)
    }

    override fun onBindViewHolder(holder: CardHolder, position: Int) {
        val item = items[position]
        val binding = holder.binding
        binding.title.text = item.title
        binding.icon.type = item.type
        binding.icon.active = item.available
        binding.title.setTextColor(
            androidx.core.content.ContextCompat.getColor(
                binding.root.context,
                if (item.available) R.color.text_primary else R.color.text_tertiary
            )
        )
        binding.desc.text = item.reason ?: item.desc
        binding.root.alpha = if (item.available) 1f else 0.55f
        binding.root.setOnClickListener { onClick(item) }

        if (animated.add(position)) {
            val view = binding.root
            view.alpha = 0f
            view.scaleX = 0.94f
            view.scaleY = 0.94f
            view.translationY = 26f
            view.animate()
                .alpha(if (item.available) 1f else 0.55f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setStartDelay(position * 45L)
                .setDuration(300L)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        }
    }

    override fun getItemCount(): Int = items.size
}
