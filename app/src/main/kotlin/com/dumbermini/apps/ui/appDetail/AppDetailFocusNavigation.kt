package com.dumbermini.apps.ui.appDetail

import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.widget.ImageButton
import androidx.appcompat.widget.Toolbar
import androidx.core.view.children
import androidx.recyclerview.widget.RecyclerView
import com.dumbermini.apps.R
import com.dumbermini.apps.widget.DpadNavigation

/** Main vertical path: toolbar actions <-> favourite <-> primary action <-> Links. */
internal class AppDetailFocusNavigation(
    private val list: RecyclerView,
    private val toolbar: Toolbar,
    private val sourceId: Int,
    private val shareId: Int,
    private val positionOf: (Target) -> Int,
    focusInitially: Boolean,
) : ViewTreeObserver.OnGlobalLayoutListener {
    enum class Target { PRIMARY, FAVOURITE, LINKS, TOOLBAR }

    private var pending: Target? = if (focusInitially) Target.PRIMARY else null

    init {
        toolbar.children.filterIsInstance<ImageButton>().forEach(DpadNavigation::exclude)
        list.viewTreeObserver.addOnGlobalLayoutListener(this)
    }

    private fun targetView(target: Target): View? = when (target) {
        Target.TOOLBAR -> listOf(sourceId, shareId).firstNotNullOfOrNull { id ->
            toolbar.findViewById<View>(id)?.takeIf { it.isShown && it.isEnabled }
        }
        else -> list.findViewHolderForAdapterPosition(positionOf(target))?.itemView?.let { row ->
            when (target) {
                Target.PRIMARY -> row.findViewById(R.id.action)
                Target.FAVOURITE -> row.findViewById(R.id.favourite)
                else -> row
            }
        }
    }

    private fun bind(view: View?, up: Target? = null, down: Target? = null) {
        view?.setOnKeyListener { _, keyCode, event ->
            val target = when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> up
                KeyEvent.KEYCODE_DPAD_DOWN -> down
                else -> null
            }
            if (target == null) false else {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    pending = target
                    moveFocus()
                }
                true
            }
        }
    }

    override fun onGlobalLayout() {
        bind(targetView(Target.PRIMARY), up = Target.FAVOURITE, down = Target.LINKS)
        bind(targetView(Target.FAVOURITE), up = Target.TOOLBAR, down = Target.PRIMARY)
        bind(targetView(Target.LINKS), up = Target.PRIMARY)
        listOf(sourceId, shareId).forEach { id ->
            bind(toolbar.findViewById(id), down = Target.FAVOURITE)
        }
        moveFocus()
    }

    private fun moveFocus() {
        val target = pending ?: return
        val view = targetView(target)
        if (view != null && view.isShown && view.isEnabled) {
            // Do not make buttons focusable in touch mode: the next touch must still click once.
            val focused = if (view.isInTouchMode) view.requestFocusFromTouch() else view.requestFocus()
            if (focused) pending = null
        } else if (target != Target.TOOLBAR) {
            val position = positionOf(target)
            if (position >= 0 && view == null) list.scrollToPosition(position)
        }
    }

    fun dispose() {
        list.viewTreeObserver.removeOnGlobalLayoutListener(this)
    }
}
