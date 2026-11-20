package com.dumbermini.apps.widget

import android.app.Activity
import android.app.Application
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Looper
import android.view.KeyEvent
import android.view.FocusFinder
import android.view.View
import android.view.MotionEvent
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.dumbermini.apps.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DpadNavigationTest {
    @Test
    fun `excluded clickable views stay outside keyboard focus after preparation`() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get().apply { setTheme(R.style.Theme_Main_Light) }
        var clicks = 0
        val icon = Button(activity)
        DpadNavigation.exclude(icon)
        icon.setOnClickListener { clicks++ } // A subsequent adapter bind adds the touch action.
        activity.setContentView(icon)
        DpadNavigation.prepare(icon)
        assertFalse(icon.isFocusable)
        assertFalse(icon.isFocusableInTouchMode)
        assertTrue(icon.performClick())
        assertEquals(1, clicks)
        controller.pause().stop().destroy()
    }

    @Test
    fun `ripple fill is transparent before and after pressing a focused control`() {
        val colors = DpadNavigation.pressedOnlyColors(ColorStateList.valueOf(Color.GRAY))
        val focused = intArrayOf(android.R.attr.state_enabled, android.R.attr.state_focused)
        assertEquals(Color.TRANSPARENT, colors.getColorForState(focused, Color.RED))
        assertEquals(Color.GRAY, colors.getColorForState(focused + android.R.attr.state_pressed, Color.RED))
        assertEquals(Color.TRANSPARENT, colors.getColorForState(focused, Color.RED))
        assertEquals(Color.TRANSPARENT, colors.getColorForState(intArrayOf(android.R.attr.state_enabled), Color.RED))
        assertEquals(Color.TRANSPARENT, colors.getColorForState(
            intArrayOf(android.R.attr.state_enabled, android.R.attr.state_hovered), Color.RED,
        ))
    }

    @Test
    fun `right enters the action in the same row and left returns to that row`() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get().apply { setTheme(R.style.Theme_Main_Light) }
        val root = LinearLayout(activity)
        val rows = List(2) {
            LinearLayout(activity).apply {
                setOnClickListener {}
                val action = Button(activity).apply { id = R.id.repository_state }
                addView(action)
                DpadNavigation.linkRowAction(this, action)
                root.addView(this)
            }
        }
        activity.setContentView(root)
        DpadNavigation.prepare(root)
        for (row in rows) {
            val action = row.getChildAt(0)
            assertSame(action, FocusFinder.getInstance().findNextFocus(root, row, View.FOCUS_RIGHT))
            assertSame(row, FocusFinder.getInstance().findNextFocus(root, action, View.FOCUS_LEFT))
        }
        controller.pause().stop().destroy()
    }

    @Test
    fun `keyboard activation followed by a single touch invokes each click once`() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get().apply { setTheme(R.style.Theme_Main_Light) }
        var clicks = 0
        val button = Button(activity).apply {
            isFocusableInTouchMode = true // Reproduce the common double-tap regression.
            setOnClickListener { clicks++ }
        }
        activity.setContentView(button)
        DpadNavigation.prepare(button)
        assertFalse(button.defaultFocusHighlightEnabled)
        assertTrue(button.isFocusable)
        assertFalse(button.isFocusableInTouchMode)
        button.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        button.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, clicks)
        button.clearFocus()
        button.layout(0, 0, 200, 100)
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 10, action, 50f, 50f, 0)
            button.dispatchTouchEvent(event)
            event.recycle()
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(2, clicks)
        controller.pause().stop().destroy()
    }

    @Test
    fun `dynamic actions gain focus without turning labels and list choices into focus stops`() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get().apply { setTheme(R.style.Theme_Main_Light) }
        val root = LinearLayout(activity)
        root.touchscreenBlocksFocus = true
        val label = TextView(activity)
        val action = LinearLayout(activity).apply { setOnClickListener {} }
        val editor = EditText(activity)
        val list = ListView(activity)
        list.adapter = android.widget.ArrayAdapter(activity, android.R.layout.simple_list_item_1, listOf("Choice"))
        listOf(label, action, editor, list).forEach(root::addView)
        activity.setContentView(root)
        DpadNavigation.install(root)
        assertFalse(root.touchscreenBlocksFocus)
        assertFalse(label.isFocusable)
        assertTrue(action.isFocusable)
        assertFalse(action.isFocusableInTouchMode)
        assertTrue(editor.isFocusableInTouchMode)
        val foreground = action.foreground
        DpadNavigation.prepare(root)
        assertSame(foreground, action.foreground)
        assertNotNull(list.selector)
        assertFalse(list.adapter.getView(0, null, list).isFocusable)
        controller.pause().stop().destroy()
    }
}
