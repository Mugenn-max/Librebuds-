package org.librebuds

import android.app.AlertDialog
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.PAUSED)
class SimulationActivityTest {
    @Test
    fun restoresSelectionAndGestureStateWhenTheActivityIsRecreated() {
        withActivity { controller ->
            val activity = controller.get()
            connect(activity)
            click(activity, "Gestures")
            click(activity, "Right")
            click(activity, "Single tap\nNone  ▾")
            latestDialog().listView.performItemClick(null, 1, 1)
            await(activity, "Verified gesture: Play / pause.")
        }
        withActivity { controller ->
            val activity = controller.get()
            await(activity, "Settings read from the earbuds.")
            assertNotNull(find(activity, "80%"))
            click(activity, "Gestures")
            click(activity, "Right")
            assertNotNull(find(activity, "Single tap\nPlay / pause  ▾"))
        }
    }

    @Test
    fun cancellingEqConflictLeavesCinemaAndThePresetSelected() {
        withActivity { controller ->
            val activity = controller.get()
            connect(activity)
            click(activity, "Sound")
            click(activity, "Cinema")
            await(activity, "Verified spatial audio: Cinema.")
            click(activity, "Choose preset")
            latestDialog().listView.performItemClick(null, 1, 1)
            awaitDialog("Spatial audio is on")
                .getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            assertNotNull(find(activity, "Baseus Classic"))
            assertTrue(await(activity, "Cinema", selected = true).isSelected)
        }
    }

    @Test
    fun customIntensityAppearsOnlyAfterChoosingTheCustomizableProfile() {
        withActivity { controller ->
            val activity = controller.get()
            connect(activity)
            click(activity, "Home")
            click(activity, "ANC")
            click(activity, "ANC profile · Choose")
            latestDialog().listView.performItemClick(null, 0, 0)
            await(activity, "Verified on the earbuds: Adaptive.")
            assertEquals(null, find(activity, "Apply intensity"))
            click(activity, "ANC profile · Adaptive")
            latestDialog().listView.performItemClick(null, 4, 4)
            click(activity, "Apply intensity")
            await(activity, "Verified on the earbuds: Custom 1.")
            assertFalse(await(activity, "Apply intensity").isEnabled)
        }
    }

    private fun connect(activity: MainActivity) {
        click(activity, "Device")
        click(activity, "Baseus Bass EP10 Pro")
        await(activity, "Settings read from the earbuds.")
    }

    private fun withActivity(test: (ActivityController<MainActivity>) -> Unit) {
        val intent = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java)
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        try {
            test(controller)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun click(activity: MainActivity, text: String) {
        assertTrue("Disabled control $text", await(activity, text).isEnabled)
        assertTrue(await(activity, text).performClick())
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun await(activity: MainActivity, text: String, selected: Boolean? = null): View =
        awaitValue("Expected $text") { find(activity, text, selected) }

    private fun latestDialog(): AlertDialog = checkNotNull(ShadowAlertDialog.getLatestAlertDialog())

    private fun awaitDialog(title: String): AlertDialog = awaitValue("Expected dialog $title") {
        ShadowAlertDialog.getLatestAlertDialog()?.takeIf { it.isShowing && shadowOf(it).title == title }
    }

    private fun <T : Any> awaitValue(message: String, get: () -> T?): T {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            get()?.let { return it }
            Thread.sleep(5)
        }
        throw AssertionError(message)
    }

    private fun find(activity: MainActivity, text: String, selected: Boolean? = null): View? {
        fun visit(view: View): View? {
            if (view is TextView && view.text.toString() == text &&
                (selected == null || view.isSelected == selected)) return view
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) visit(view.getChildAt(index))?.let { return it }
            }
            return null
        }
        return visit(activity.window.decorView)
    }
}
