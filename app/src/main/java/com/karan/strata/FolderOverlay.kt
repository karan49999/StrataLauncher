package com.karan.strata

import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** The pop-up card that opens when you tap a folder. */
class FolderOverlay(
    private val activity: MainActivity,
    private val container: FrameLayout,
    private val onLaunch: (AppInfo, View) -> Unit,
    private val onAppLongPress: (String, AppInfo, View) -> Unit,
    private val onRename: (String) -> Unit,
) {
    private val ctx = activity
    private var folderId: String? = null

    private val title = TextView(ctx).apply {
        typeface = Fonts.medium
        textSize = 20f
        setTextColor(Look.POPUP_TEXT)
        setPadding(ctx.dp(8), 0, ctx.dp(8), ctx.dp(12))
        setOnClickListener { folderId?.let(onRename) }
    }

    private val grid = RecyclerView(ctx).apply {
        layoutManager = GridLayoutManager(ctx, 4)
        overScrollMode = View.OVER_SCROLL_NEVER
        itemAnimator = null
    }

    private val card = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ctx.dp(16), ctx.dp(20), ctx.dp(16), ctx.dp(16))
        background = GradientDrawable().apply {
            cornerRadius = ctx.dp(28).toFloat()
            setColor(Look.POPUP_BG)
        }
        elevation = ctx.dp(16).toFloat()
        isClickable = true
        addView(title)
        addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private var apps: List<AppInfo> = emptyList()

    init {
        container.setBackgroundColor(0x99000000.toInt())
        container.setOnClickListener { close() }
        container.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            marginStart = ctx.dp(20)
            marginEnd = ctx.dp(20)
        })
        grid.adapter = GridAdapter()
    }

    val isOpen: Boolean get() = container.visibility == View.VISIBLE

    @SuppressLint("NotifyDataSetChanged")
    fun open(id: String, name: String, folderApps: List<AppInfo>) {
        folderId = id
        title.text = name
        apps = folderApps
        grid.adapter?.notifyDataSetChanged()
        val maxH = (ctx.resources.displayMetrics.heightPixels * 0.55f).toInt()
        val rows = (apps.size + 3) / 4
        grid.layoutParams.height = minOf(rows * ctx.dp(96), maxH)
        grid.requestLayout()

        container.visibility = View.VISIBLE
        container.alpha = 0f
        container.animate().alpha(1f).setDuration(140).start()
        card.scaleX = 0.9f
        card.scaleY = 0.9f
        card.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(DecelerateInterpolator(1.6f)).start()
    }

    /** Refresh contents if the folder is still open after an edit. */
    fun update(id: String, name: String, folderApps: List<AppInfo>) {
        if (!isOpen || folderId != id) return
        if (folderApps.isEmpty()) {
            close()
            return
        }
        open(id, name, folderApps)
    }

    fun close() {
        if (!isOpen) return
        container.animate().alpha(0f).setDuration(120).withEndAction {
            container.visibility = View.GONE
        }.start()
        folderId = null
    }

    private inner class GridAdapter : RecyclerView.Adapter<GridAdapter.Holder>() {
        inner class Holder(v: View) : RecyclerView.ViewHolder(v) {
            val icon: ImageView = v.findViewById(R.id.icon)
            val label: TextView = v.findViewById(R.id.label)
        }

        override fun getItemCount() = apps.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_grid_app, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val app = apps[position]
            holder.icon.setImageDrawable(Icons.forApp(app, activity.currentLook(), Look.POPUP_TEXT))
            holder.label.text = app.label
            holder.itemView.setOnClickListener {
                close()
                onLaunch(app, it)
            }
            holder.itemView.setOnLongClickListener {
                folderId?.let { id -> onAppLongPress(id, app, it) }
                true
            }
        }
    }
}
