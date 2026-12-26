package com.example.liangyiliang.ui.home

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.ItemModuleCardBinding

class ModuleAdapter(
    private val items: List<ModuleItem>,
    private val onClick: (ModuleItem) -> Unit
) : RecyclerView.Adapter<ModuleAdapter.CardHolder>() {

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
        binding.desc.setTextAppearance(if (item.available) R.style.Text_Tag else R.style.Text_Tag_Warning)
        binding.root.setOnClickListener { onClick(item) }
    }

    override fun getItemCount(): Int = items.size
}
