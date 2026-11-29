package com.shiyin.feature.about

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.shiyin.feature.about.databinding.ItemLicenseBinding

/**
 * 经典 RecyclerView + ViewBinding 写法。
 *
 * 用 ListAdapter 而不是裸 Adapter：DiffUtil 让「刷新列表」变成提交新列表即可，
 * 不需要手工算 notifyItemRangeChanged。
 */
class LicenseAdapter : ListAdapter<License, LicenseAdapter.LicenseViewHolder>(Diff) {

    class LicenseViewHolder(val binding: ItemLicenseBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LicenseViewHolder {
        val binding = ItemLicenseBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return LicenseViewHolder(binding)
    }

    override fun onBindViewHolder(holder: LicenseViewHolder, position: Int) {
        val item = getItem(position)
        holder.binding.licenseName.text = item.name
        holder.binding.licenseUrl.text = if (item.license.isBlank()) {
            item.url
        } else {
            "${item.license} · ${item.url}"
        }
    }

    private object Diff : DiffUtil.ItemCallback<License>() {
        override fun areItemsTheSame(oldItem: License, newItem: License): Boolean = oldItem.name == newItem.name
        override fun areContentsTheSame(oldItem: License, newItem: License): Boolean = oldItem == newItem
    }
}
