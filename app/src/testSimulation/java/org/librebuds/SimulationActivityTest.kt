package org.librebuds

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SimulationActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun restoresSelectionAndGestureStateWhenTheActivityIsRecreated() {
        connect()
        text("Gestures").activate()
        text("Right").activate()
        compose.onNodeWithContentDescription("Single tap\nNone  ▾").activate()
        text("Play / pause").activate()
        awaitText("Verified gesture: Play / pause.")
        compose.activityRule.scenario.recreate()
        awaitSync()
        compose.onNodeWithText("Home").activate()
        text("80%").assertExists()
        text("Gestures").activate()
        text("Right").activate()
        compose.onNodeWithContentDescription("Single tap\nPlay / pause  ▾").assertExists()
    }

    @Test
    fun cancellingEqConflictLeavesCinemaAndThePresetSelected() {
        connect()
        text("Sound").activate()
        text("Cinema").activate()
        awaitText("Verified spatial audio: Cinema.")
        text("Choose preset").activate()
        text("Deep Bass").activate()
        awaitText("Spatial audio is on")
        text("Cancel").activate()
        text("Baseus Classic").assertExists()
        compose.onNode(hasText("Cinema") and isSelected()).assertExists()
    }

    @Test
    fun customIntensityAppearsOnlyAfterChoosingTheCustomizableProfile() {
        connect()
        text("Home").activate()
        text("ANC").activate()
        text("ANC profile · Choose").activate()
        text("Adaptive").activate()
        awaitText("Verified on the earbuds: Adaptive.")
        text("Apply intensity").assertDoesNotExist()
        text("ANC profile · Adaptive").activate()
        text("Customizable").activate()
        text("Apply intensity").activate()
        awaitText("Verified on the earbuds: Custom 1.")
        text("Apply intensity").assertIsNotEnabled()
    }

    @Test
    fun localEqProfileCanBeSavedAndReopened() {
        text("Sound").activate()
        text("Customizable EQ").activate()
        text("New profile").activate()
        compose.onNode(hasSetTextAction()).performTextInput("Studio curve")
        text("Save").activate()
        text("Studio curve").assertExists()
        text("Close").activate()
        text("Customizable EQ").activate()
        text("Studio curve").activate()
        text("Edit curve").assertExists()
        text("Studio curve").assertExists()
    }

    private fun connect() {
        text("Device").activate()
        text("Baseus Bass EP10 Pro").activate()
        awaitSync()
    }

    private fun SemanticsNodeInteraction.activate() =
        performSemanticsAction(SemanticsActions.OnClick) { action -> action() }

    private fun text(value: String) = compose.onNodeWithText(value)

    private fun awaitSync() {
        compose.waitUntil(9000) {
            compose.onAllNodesWithContentDescription("Settings read from the earbuds.")
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun awaitText(value: String) {
        compose.waitUntil(9000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }
    }
}
