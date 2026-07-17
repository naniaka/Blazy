package com.blazy.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.blazy.app.R

class LogAdapter : RecyclerView.Adapter<LogAdapter.VH>() {
    private val lines = mutableListOf<String>()

    fun append(line: String) {
        lines.add(line)
        notifyItemInserted(lines.size - 1)
    }

    fun clear() {
        lines.clear()
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_log, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.tv.text = lines[position]
    }

    override fun getItemCount() = lines.size

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tv: TextView = v.findViewById(R.id.tv_log)
    }
}
