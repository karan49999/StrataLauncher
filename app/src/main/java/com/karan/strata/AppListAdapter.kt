package com.karan.strata

import android.annotation.SuppressLint
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView

sealed class Row {
    abstract val key: String

    /** Clock, date and suggestions: the first row, so they scroll with the apps. */
    object HomeHeader : Row() {
        override val key get() = "home-header"
    }

    data class Header(val title: String) : Row() {
        override val key get() = "h:$title"
    }

    data class App(val app: AppInfo) : Row() {
        override val key get() = "a:${app.key}"
    }

    class FolderRow(val id: String, val name: String, val apps: List<AppInfo>, icons: List<Drawable?>) : Row() {
        val icon: Drawable = FolderIconDrawable(icons)
        override val key get() = "f:$id"
        val signature: String = name + "|" + apps.joinToString(",") { it.key }
    }

    class Contact(val hit: ContactHit) : Row() {
        override val key get() = "c:${hit.id}"
    }

    class Action(val text: String, val run: () -> Unit) : Row() {
        override val key get() = "x:$text"
    }
}

private object RowDiff : DiffUtil.ItemCallback<Row>() {
    override fun areItemsTheSame(oldItem: Row, newItem: Row) = oldItem.key == newItem.key

    @SuppressLint("DiffUtilEquals")
    override fun areContentsTheSame(oldItem: Row, newItem: Row): Boolean = when {
        oldItem is Row.App && newItem is Row.App -> oldItem.app.label == newItem.app.label && oldItem.app.icon === newItem.app.icon
        oldItem is Row.FolderRow && newItem is Row.FolderRow -> oldItem.signature == newItem.signature
        oldItem is Row.Header && newItem is Row.Header -> true
        oldItem is Row.HomeHeader && newItem is Row.HomeHeader -> true
        else -> false
    }
}

class AppListAdapter(
    private val large: Boolean,
    private val onClick: (AppInfo, View) -> Unit,
    private val onLongClick: (AppInfo, View) -> Unit,
    private val onFolderClick: (Row.FolderRow, View) -> Unit = { _, _ -> },
    private val onFolderLongClick: (Row.FolderRow, View) -> Unit = { _, _ -> },
    private val onContactClick: (ContactHit) -> Unit = {},
    private val onContactCall: (ContactHit) -> Unit = {},
) : ListAdapter<Row, RecyclerView.ViewHolder>(RowDiff) {

    var look: Look = Look(0xFFFFFFFF.toInt(), Prefs.DEFAULT_ACCENT, 1f, true)
        set(value) {
            if (field == value) return
            field = value
            notifyItemRangeChanged(0, itemCount)
        }

    /** The pre-built home header view (clock, date, suggestions). */
    var headerView: View? = null

    val rows: List<Row> get() = currentList

    fun firstApp(): AppInfo? = currentList.firstNotNullOfOrNull { (it as? Row.App)?.app }
    fun firstContact(): ContactHit? = currentList.firstNotNullOfOrNull { (it as? Row.Contact)?.hit }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is Row.Header -> TYPE_HEADER
        is Row.App -> TYPE_APP
        is Row.FolderRow -> TYPE_FOLDER
        is Row.Contact -> TYPE_CONTACT
        is Row.Action -> TYPE_ACTION
        is Row.HomeHeader -> TYPE_HOME_HEADER
    }

    class AppHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.icon)
        val label: TextView = view.findViewById(R.id.label)
        val count: TextView = view.findViewById(R.id.count)
    }

    class ContactHolder(view: View) : RecyclerView.ViewHolder(view) {
        val avatar: ImageView = view.findViewById(R.id.avatar)
        val initial: TextView = view.findViewById(R.id.initial)
        val name: TextView = view.findViewById(R.id.name)
        val number: TextView = view.findViewById(R.id.number)
        val call: TextView = view.findViewById(R.id.call)
    }

    class TextHolder(val text: TextView) : RecyclerView.ViewHolder(text)

    class HeaderHolder(val frame: android.widget.FrameLayout) : RecyclerView.ViewHolder(frame)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_APP, TYPE_FOLDER -> AppHolder(inflater.inflate(R.layout.item_app, parent, false))
            TYPE_CONTACT -> ContactHolder(inflater.inflate(R.layout.item_contact, parent, false))
            TYPE_HOME_HEADER -> HeaderHolder(android.widget.FrameLayout(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            TYPE_HEADER -> TextHolder(inflater.inflate(R.layout.item_header, parent, false) as TextView)
            else -> TextHolder(inflater.inflate(R.layout.item_action, parent, false) as TextView)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val l = look
        val labelSize = (if (large) 24f else 20f) * l.scale
        when (val row = getItem(position)) {
            is Row.HomeHeader -> attachHeader(holder as HeaderHolder)
            is Row.App -> {
                val h = holder as AppHolder
                val app = row.app
                styleLabel(h.label, labelSize, l)
                h.label.text = app.label
                h.count.visibility = View.GONE
                bindIcon(h.icon, Icons.forApp(app, l), labelSize, l.showIcons)
                h.itemView.setOnClickListener { onClick(app, it) }
                h.itemView.setOnLongClickListener {
                    onLongClick(app, it)
                    true
                }
            }
            is Row.FolderRow -> {
                val h = holder as AppHolder
                styleLabel(h.label, labelSize, l)
                h.label.text = row.name
                h.count.visibility = View.VISIBLE
                h.count.text = row.apps.size.toString()
                h.count.setTextColor(l.accent)
                h.count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * l.scale)
                bindIcon(h.icon, row.icon, labelSize, true)
                h.itemView.setOnClickListener { onFolderClick(row, it) }
                h.itemView.setOnLongClickListener {
                    onFolderLongClick(row, it)
                    true
                }
            }
            is Row.Contact -> {
                val h = holder as ContactHolder
                val hit = row.hit
                h.name.text = hit.name
                h.name.setTextColor(l.textColor)
                h.number.text = hit.number ?: "Contact"
                h.number.setTextColor(l.secondaryColor)
                h.call.visibility = if (hit.number != null) View.VISIBLE else View.GONE
                h.call.setTextColor(l.accent)
                if (hit.photo != null) {
                    h.avatar.setImageURI(Uri.parse(hit.photo))
                    h.initial.visibility = View.GONE
                } else {
                    h.avatar.setImageDrawable(GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Look.withAlpha(l.accent, 0x55))
                    })
                    h.initial.visibility = View.VISIBLE
                    h.initial.text = hit.name.firstOrNull()?.uppercase() ?: "?"
                }
                h.itemView.setOnClickListener { onContactClick(hit) }
                h.call.setOnClickListener { onContactCall(hit) }
            }
            is Row.Header -> {
                val t = (holder as TextHolder).text
                t.text = row.title
                t.setTextColor(l.accent)
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * l.scale)
                t.setShadowLayer(6f, 0f, 1f, l.shadowColor)
            }
            is Row.Action -> {
                val t = (holder as TextHolder).text
                t.text = row.text
                t.setTextColor(l.accent)
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f * l.scale)
                t.setOnClickListener { row.run() }
            }
        }
    }

    private fun attachHeader(holder: HeaderHolder) {
        val v = headerView ?: return
        if (v.parent === holder.frame) return
        (v.parent as? ViewGroup)?.removeView(v)
        holder.frame.removeAllViews()
        holder.frame.addView(v, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    override fun onViewAttachedToWindow(holder: RecyclerView.ViewHolder) {
        super.onViewAttachedToWindow(holder)
        if (holder is HeaderHolder) attachHeader(holder)
    }

    private fun styleLabel(label: TextView, size: Float, l: Look) {
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        label.setTextColor(l.textColor)
        label.setShadowLayer(6f, 0f, 1f, l.shadowColor)
    }

    private fun bindIcon(view: ImageView, drawable: Drawable?, labelSp: Float, show: Boolean) {
        if (!show) {
            view.visibility = View.GONE
            view.setImageDrawable(null)
            return
        }
        view.visibility = View.VISIBLE
        val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, labelSp * 1.4f, view.resources.displayMetrics).toInt()
        val lp = view.layoutParams
        if (lp.width != px) {
            lp.width = px
            lp.height = px
            view.layoutParams = lp
        }
        view.setImageDrawable(drawable)
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_APP = 1
        const val TYPE_ACTION = 2
        const val TYPE_FOLDER = 3
        const val TYPE_CONTACT = 4
        const val TYPE_HOME_HEADER = 5
    }
}
