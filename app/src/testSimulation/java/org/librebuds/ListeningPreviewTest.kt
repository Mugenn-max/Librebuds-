package org.librebuds

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ListeningPreviewTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun tap(label: String) {
        compose.onNodeWithText(label).performSemanticsAction(SemanticsActions.OnClick) { it() }
    }

    private fun snapshot(name: String) {
        compose.waitForIdle()
        compose.runOnIdle {
            val root = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            val dir = File("build/reports/listening").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-night-mdpi")
    fun compactNight() {
        tap("Open Device")
        tap("Baseus Bass EP10 Pro")
        compose.waitUntil(9000) { compose.onAllNodesWithContentDescription("Settings read from the earbuds.").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Transparency").performClick()
        compose.waitUntil(9000) { compose.onAllNodes(hasText("Transparency") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        compose.mainClock.advanceTimeBy(5000)
        snapshot("night")
    }

    @Test fun dashboard() {
        tap("Open Device")
        tap("Baseus Bass EP10 Pro")
        compose.waitUntil(9000) { compose.onAllNodesWithContentDescription("Settings read from the earbuds.").fetchSemanticsNodes().isNotEmpty() }
        snapshot("home")
        compose.onNodeWithText("80%").assertIsDisplayed()
        compose.onAllNodesWithText("Off").onFirst().performTouchInput {
            swipe(center, center.copy(x = center.x + 2 * width), 400)
        }
        compose.waitUntil(9000) { compose.onAllNodesWithText("Verified on the earbuds: Adaptive.").fetchSemanticsNodes().isNotEmpty() }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(5, java.util.concurrent.TimeUnit.SECONDS)
        compose.mainClock.advanceTimeBy(5000)
        snapshot("anc")
        tap("Equalizer")
        compose.onNodeWithText("Save").assertIsDisplayed()
        snapshot("equalizer")
    }
}
