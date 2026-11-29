package com.karan.strata

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

sealed class Row {
    data class Header(val letter: Char) : Row()
    data class App(val app: AppInfo) : Row()
    class Action(val text: String, val run: () -> Unit) : Row()
}

class AppListAdapter(
    private val large: Boolean,
    private val onClick: (AppInfo, View) -> Unit,
    private val onLongClick: (AppInfo, View) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    var rows: List<Row> = emptyList()
        private set

    var showIcons: Boolean = true
        @SuppressLint("NotifyDataSetChanged")
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    @SuppressLint("NotifyDataSetChanged")
    fun submit(newRows: List<Row>) {
        rows = newRows
        notifyDataSetChanged()
    }

    fun firstApp(): AppInfo? = rows.firstNotNullOfOrNull { (it as? Row.App)?.app }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.Header -> TYPE_HEADER
        is Row.App -> TYPE_APP
        is Row.Action -> TYPE_ACTION
    }

    class AppHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.icon)
        val label: TextView = view.findViewById(R.id.label)
    }

    class TextHolder(val text: TextView) : RecyclerView.ViewHolder(text)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_APP -> AppHolder(inflater.inflate(R.layout.item_app, parent, false))
            TYPE_HEADER -> TextHolder(inflater.inflate(R.layout.item_header, parent, false) as TextView)
            else -> TextHolder(inflater.inflate(R.layout.item_action, parent, false) as TextView)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.App -> {
                val h = holder as AppHolder
                val app = row.app
                h.label.text = app.label
                h.label.textSize = if (large) 24f else 20f
                h.icon.visibility = if (showIcons) View.VISIBLE else View.GONE
                h.icon.setImageDrawable(if (showIcons) app.icon else null)
                h.itemView.setOnClickListener { onClick(app, it) }
                h.itemView.setOnLongClickListener {
                    onLongClick(app, it)
                    true
                }
            }
            is Row.Header -> (holder as TextHolder).text.text = row.letter.toString()
            is Row.Action -> {
                val h = holder as TextHolder
                h.text.text = row.text
                h.text.setOnClickListener { row.run() }
            }
        }
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_APP = 1
        const val TYPE_ACTION = 2
    }
}
