package com.dumbermini.apps.widget

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.EditText
import android.widget.TextView
import androidx.compose.ui.platform.AbstractComposeView
import androidx.recyclerview.widget.RecyclerView
import com.dumbermini.apps.R
import com.google.android.material.tabs.TabLayout
import com.google.android.material.card.MaterialCardView
import com.google.android.material.button.MaterialButton
import com.dumbermini.apps.utility.common.extension.getColorFromAttr
import java.util.WeakHashMap

/** Shared keyboard focus treatment for the view UI, including dynamically bound rows. */
object DpadNavigation {
    fun exclude(view: View) {
        view.setTag(R.id.dpad_focus_excluded, true)
        view.isFocusableInTouchMode = false
        view.isFocusable = false
    }

    private val styledRipples = WeakHashMap<RippleDrawable, Boolean>()

    /** A ripple may draw a focus/hover state layer even when its view has our outline. */
    private fun suppressFocusFill(view: View, drawable: Drawable?) {
        if (drawable is RippleDrawable && styledRipples.put(drawable, true) == null) {
            val colors = when (view) {
                is MaterialButton -> view.rippleColor
                is MaterialCardView -> view.rippleColor
                else -> null
            } ?: view.context.getColorFromAttr(android.R.attr.colorControlHighlight)
            drawable.setColor(pressedOnlyColors(colors))
            drawable.jumpToCurrentState()
        }
        when (drawable) {
            is LayerDrawable -> for (index in 0 until drawable.numberOfLayers) {
                suppressFocusFill(view, drawable.getDrawable(index))
            }
            is DrawableWrapper -> suppressFocusFill(view, drawable.drawable)
        }
    }

    internal fun pressedOnlyColors(colors: ColorStateList): ColorStateList {
        val states = arrayOf(
            intArrayOf(android.R.attr.state_enabled, android.R.attr.state_pressed, android.R.attr.state_checked),
            intArrayOf(android.R.attr.state_enabled, android.R.attr.state_pressed, android.R.attr.state_selected),
            intArrayOf(android.R.attr.state_enabled, android.R.attr.state_pressed),
            intArrayOf(),
        )
        return ColorStateList(states, IntArray(states.size) { index ->
            if (index == states.lastIndex) Color.TRANSPARENT
            else colors.getColorForState(states[index], colors.defaultColor)
        })
    }

    /** Spatial focus search cannot enter an action entirely inside a focusable row. */
    fun linkRowAction(row: View, action: View) {
        if (row.id == View.NO_ID) row.id = View.generateViewId()
        if (action.id == View.NO_ID) action.id = View.generateViewId()
        if (row.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            row.nextFocusLeftId = action.id
            action.nextFocusRightId = row.id
        } else {
            row.nextFocusRightId = action.id
            action.nextFocusLeftId = row.id
        }
        row.nextFocusForwardId = action.id
    }

    fun install(root: View) {
        if (root.getTag(R.id.dpad_navigation_installed) != null) return
        root.setTag(R.id.dpad_navigation_installed, true)
        prepare(root)
        // Rebinding can change which controls are actionable without adding new views.
        root.viewTreeObserver.addOnGlobalLayoutListener { prepare(root) }
    }

    fun prepare(view: View) {
        view.defaultFocusHighlightEnabled = false
        if (view.getTag(R.id.dpad_focus_excluded) == true) {
            exclude(view)
            return
        }
        // Compose owns its focus targets and draws the same outline with dpadFocusOutline.
        if (view is AbstractComposeView) return
        if (view is ViewGroup) {
            // Toolbar sets this in its constructor, even on a phone with a hardware d-pad.
            // It otherwise rejects focus from the list unless the button also takes touch focus.
            view.touchscreenBlocksFocus = false
        }
        // Include non-clickable children whose drawable state is duplicated from a focused row.
        suppressFocusFill(view, view.background)
        suppressFocusFill(view, view.foreground)
        if (view is AbsListView) {
            if (view.getTag(R.id.dpad_focus_styled) == null) {
                view.setSelector(R.drawable.dpad_focus_outline)
                view.setTag(R.id.dpad_focus_styled, true)
            }
            // ListView uses selection, not individually focusable children, for key input.
            return
        }
        if (view.isClickable || view.isLongClickable || view is EditText || view is TabLayout.TabView ||
            (view is TextView && view.movementMethod != null)
        ) {
            if (view !is EditText && !(view is TextView && view.isTextSelectable)) {
                // Focusable-in-touch-mode buttons consume the first tap to gain focus.
                view.isFocusableInTouchMode = false
            }
            view.isFocusable = true
            if (view.getTag(R.id.dpad_focus_styled) == null) {
                // CardView otherwise clips the shared outline to its own larger corner radius.
                if (view is MaterialCardView) view.clipToOutline = false
                val outline = view.context.getDrawable(R.drawable.dpad_focus_foreground)!!
                view.foreground = view.foreground?.let { LayerDrawable(arrayOf(it, outline)) }
                    ?: outline
                view.setTag(R.id.dpad_focus_styled, true)
            }
        }
        if (view is RecyclerView && view.getTag(R.id.dpad_recycler_installed) == null) {
            view.isFocusable = false
            view.setTag(R.id.dpad_recycler_installed, true)
            view.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(child: View) = prepare(child)
                override fun onChildViewDetachedFromWindow(child: View) = Unit
            })
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) prepare(view.getChildAt(index))
        }
    }
}
