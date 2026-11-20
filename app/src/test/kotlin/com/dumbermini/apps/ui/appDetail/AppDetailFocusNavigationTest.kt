package com.dumbermini.apps.ui.appDetail

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.KeyEvent
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.children
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dumbermini.apps.R
import com.dumbermini.apps.widget.DpadNavigation
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppDetailFocusNavigationTest {
    @Test
    fun `primary action starts focused and skips long text to reach Links in one press`() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get().apply { setTheme(R.style.Theme_Main_Light) }
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val toolbar = Toolbar(activity).apply {
            setNavigationIcon(android.R.drawable.ic_menu_revert)
            setNavigationOnClickListener {}
            menu.add(0, 6001, 0, "Link").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            menu.add(0, 6002, 0, "Share").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        }
        val list = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            itemAnimator = null
            adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                override fun getItemCount() = 5
                override fun getItemViewType(position: Int) = position
                override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                    val row = if (viewType == 2) TextView(activity).apply {
                        text = "Long description"
                        setTextIsSelectable(true)
                        DpadNavigation.exclude(this)
                    } else Button(activity).apply {
                        text = listOf("Heart", "Install", "", "Links", "Permissions")[viewType]
                        id = when (viewType) {
                            0 -> R.id.favourite
                            1 -> R.id.action
                            else -> View.generateViewId()
                        }
                        setOnClickListener {}
                    }
                    row.layoutParams = RecyclerView.LayoutParams(-1, if (viewType == 2) 1200 else 100)
                    return object : RecyclerView.ViewHolder(row) {}
                }
                override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
            }
        }
        root.addView(toolbar, LinearLayout.LayoutParams(-1, 80))
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        activity.setContentView(root)
        DpadNavigation.install(root)
        val navigation = AppDetailFocusNavigation(list, toolbar, 6001, 6002, {
            when (it) {
                AppDetailFocusNavigation.Target.PRIMARY -> 1
                AppDetailFocusNavigation.Target.FAVOURITE -> 0
                AppDetailFocusNavigation.Target.LINKS -> 3
                else -> -1
            }
        }, focusInitially = true)
        fun layout() {
            repeat(3) {
                root.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY))
                root.layout(0, 0, 480, 640)
                DpadNavigation.prepare(root)
                navigation.onGlobalLayout()
                shadowOf(Looper.getMainLooper()).idle()
            }
        }
        fun key(code: Int) {
            val focused = requireNotNull(root.findFocus())
            focused.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            focused.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            layout()
        }
        layout()
        assertEquals(R.id.action, root.findFocus()?.id)
        assertFalse(toolbar.children.filterIsInstance<ImageButton>().first().isFocusable)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("Links", (root.findFocus() as TextView).text.toString())
        key(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(R.id.action, root.findFocus()?.id)
        key(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(R.id.favourite, root.findFocus()?.id)
        key(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(6001, root.findFocus()?.id)
        toolbar.findViewById<View>(6002).requestFocus()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(R.id.favourite, root.findFocus()?.id)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(R.id.action, root.findFocus()?.id)
        navigation.dispose()
        controller.pause().stop().destroy()
    }
}
