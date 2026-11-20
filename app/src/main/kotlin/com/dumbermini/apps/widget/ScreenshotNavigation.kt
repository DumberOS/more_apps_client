package com.dumbermini.apps.widget

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.dumbermini.apps.R
import com.google.android.material.button.MaterialButton
import com.google.android.material.elevation.SurfaceColors
import com.stfalcon.imageviewer.StfalconImageViewer

/** Explicit controls for the otherwise gesture-only full-screen screenshot viewer. */
fun <T> StfalconImageViewer.Builder<T>.showWithNavigation(context: Context, count: Int) {
    lateinit var viewer: StfalconImageViewer<T>
    val controls = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        setBackgroundColor(SurfaceColors.SURFACE_2.getColor(context))
    }
    fun button(label: Int, action: () -> Unit) = MaterialButton(context).apply {
        setText(label)
        setOnClickListener { action() }
        controls.addView(this, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
    val previous = button(R.string.previous_screenshot) {
        viewer.setCurrentPosition((viewer.currentPosition() - 1).coerceAtLeast(0))
    }
    val close = button(R.string.close_screenshots) { viewer.close() }
    val next = button(R.string.next_screenshot) {
        viewer.setCurrentPosition((viewer.currentPosition() + 1).coerceAtMost(count - 1))
    }
    fun update(position: Int) {
        previous.isEnabled = position > 0
        next.isEnabled = position < count - 1
        if ((!previous.isEnabled && previous.hasFocus()) || (!next.isEnabled && next.hasFocus())) {
            close.requestFocus()
        }
    }
    val overlay = FrameLayout(context).apply {
        addView(controls, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM,
        ))
    }
    DpadNavigation.install(overlay)
    viewer = withOverlayView(overlay).withImageChangeListener(::update).build()
    update(viewer.currentPosition())
    viewer.show()
    overlay.post { if (!overlay.isInTouchMode) close.requestFocus() }
}
