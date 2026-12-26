package com.example.liangyiliang.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentFavoritesBinding
import com.example.liangyiliang.databinding.ItemFavoriteEditBinding
import kotlinx.coroutines.launch
import java.io.IOException

/** 编辑期间只改草稿，返回或取消都不会写 DataStore。 */
class FavoritesFragment : Fragment(R.layout.fragment_favorites) {
    private var draft = emptyList<ModuleType>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentFavoritesBinding.bind(view)
        draft = FavoriteTools.decode((savedInstanceState ?: requireArguments()).getString(DRAFT))
        val catalog = ModuleCatalog.build(requireContext()).associateBy { it.type }
        val adapter = EditorAdapter(catalog) { draft = it }
        binding.editorList.layoutManager = LinearLayoutManager(requireContext())
        binding.editorList.adapter = adapter
        adapter.submit(draft)
        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun getDragDirs(list: RecyclerView, holder: RecyclerView.ViewHolder): Int =
                if (holder.bindingAdapterPosition in 1..draft.size) super.getDragDirs(list, holder) else 0

            override fun onMove(list: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder) =
                adapter.move(from.bindingAdapterPosition, to.bindingAdapterPosition)

            override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) = Unit
        }).attachToRecyclerView(binding.editorList)
        binding.reset.setOnClickListener { adapter.submit(FavoriteTools.defaults) }
        binding.cancel.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.save.setOnClickListener {
            binding.save.isEnabled = false
            val value = FavoriteTools.encode(draft)
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    LiangApp.instance.prefs.setFavoriteTools(value)
                    if (!parentFragmentManager.isStateSaved) parentFragmentManager.popBackStack()
                } catch (_: IOException) {
                    Toast.makeText(requireContext(), R.string.favorites_failed, Toast.LENGTH_SHORT).show()
                } finally {
                    binding.save.isEnabled = true
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(DRAFT, FavoriteTools.encode(draft))
    }

    companion object {
        private const val DRAFT = "draft"
        fun newInstance(tools: List<ModuleType>) = FavoritesFragment().apply {
            arguments = bundleOf(DRAFT to FavoriteTools.encode(tools))
        }
    }
}

private class EditorAdapter(
    private val catalog: Map<ModuleType, ModuleItem>,
    private val changed: (List<ModuleType>) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private data class Row(val tool: ModuleType?, val selected: Boolean, val count: Int = 0)
    private class Heading(val label: TextView) : RecyclerView.ViewHolder(label)
    private class Tool(val binding: ItemFavoriteEditBinding) : RecyclerView.ViewHolder(binding.root)
    private var rows = emptyList<Row>()
    private var selected = emptyList<ModuleType>()

    fun submit(tools: List<ModuleType>) {
        selected = tools.distinct().take(FavoriteTools.LIMIT)
        changed(selected)
        val before = rows
        rows = buildList {
            add(Row(null, true, selected.size))
            selected.forEach { add(Row(it, true)) }
            if (selected.size < catalog.size) {
                add(Row(null, false))
                catalog.keys.filterNot { it in selected }.forEach { add(Row(it, false)) }
            }
        }
        DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = before.size
            override fun getNewListSize() = rows.size
            override fun areItemsTheSame(old: Int, new: Int) = before[old].tool == rows[new].tool &&
                (rows[new].tool != null || before[old].selected == rows[new].selected)
            override fun areContentsTheSame(old: Int, new: Int) = before[old] == rows[new]
        }).dispatchUpdatesTo(this)
    }

    fun move(from: Int, to: Int): Boolean {
        if (from !in 1..selected.size || to !in 1..selected.size || from == to) return false
        selected = selected.toMutableList().apply { add(to - 1, removeAt(from - 1)) }
        rows = rows.toMutableList().apply { add(to, removeAt(from)) }
        changed(selected)
        notifyItemMoved(from, to)
        return true
    }

    override fun getItemCount() = rows.size
    override fun getItemViewType(position: Int) = if (rows[position].tool == null) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        if (viewType == 0) return Heading(TextView(parent.context).apply {
            setTextAppearance(R.style.Text_Section)
            val pad = resources.getDimensionPixelSize(R.dimen.space_12)
            setPadding(0, pad, 0, pad)
        })
        return Tool(ItemFavoriteEditBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val row = rows[position]
        val context = holder.itemView.context
        if (holder is Heading) {
            holder.label.text = if (row.selected) context.getString(R.string.favorites_count, row.count, FavoriteTools.LIMIT)
                else context.getString(R.string.favorites_add)
            return
        }
        val tool = catalog.getValue(requireNotNull(row.tool))
        val b = (holder as Tool).binding
        b.icon.type = tool.type
        b.name.text = tool.title
        b.drag.isVisible = row.selected
        b.change.setImageResource(if (row.selected) R.drawable.ic_remove_tool else R.drawable.ic_add_tool)
        b.change.setColorFilter(context.getColor(if (row.selected) R.color.danger else R.color.accent))
        b.change.contentDescription = context.getString(
            if (row.selected) R.string.favorites_remove else R.string.favorites_include, tool.title
        )
        b.change.setOnClickListener {
            when {
                tool.type in selected -> submit(selected - tool.type)
                selected.size < FavoriteTools.LIMIT -> submit(selected + tool.type)
                else -> Toast.makeText(context, context.getString(R.string.favorites_limit, FavoriteTools.LIMIT), Toast.LENGTH_SHORT).show()
            }
        }
        b.root.setOnClickListener { b.change.performClick() }
        if (row.selected) {
            ViewCompat.addAccessibilityAction(b.drag, context.getString(R.string.favorite_up)) { _, _ ->
                move(holder.bindingAdapterPosition, holder.bindingAdapterPosition - 1)
            }
            ViewCompat.addAccessibilityAction(b.drag, context.getString(R.string.favorite_down)) { _, _ ->
                move(holder.bindingAdapterPosition, holder.bindingAdapterPosition + 1)
            }
        }
    }
}
