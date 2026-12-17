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
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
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
        compose.onNodeWithContentDescription("Back").activate()
        text("80%").assertExists()
        text("Gestures").activate()
        text("Right").activate()
        compose.onNodeWithContentDescription("Single tap\nPlay / pause  ▾").assertExists()
    }

    @Test
    fun cancellingEqConflictLeavesCinemaAndThePresetSelected() {
        connect()
        text("Playback").activate()
        text("Spatial audio").activate()
        text("Cinema").activate()
        awaitText("Verified spatial audio: Cinema.")
        text("Done").activate()
        text("Equalizer").activate()
        compose.onNodeWithContentDescription("Choose preset").activate()
        text("Deep Bass").activate()
        awaitText("Spatial audio is on")
        text("Cancel").activate()
        text("Baseus Classic").assertExists()
        text("Home").activate()
        text("Cinema").assertExists()
    }

    @Test
    fun customIntensityAppearsOnlyAfterChoosingTheCustomizableProfile() {
        connect()
        text("Adaptive").activate()
        awaitText("Verified on the earbuds: Adaptive.")
        text("Apply intensity").assertDoesNotExist()
        compose.onNodeWithContentDescription("ANC profile · Adaptive").activate()
        text("Customizable").activate()
        text("Apply intensity").activate()
        awaitText("Verified on the earbuds: Custom 1.")
        text("Apply intensity").assertDoesNotExist()
    }

    @Test fun localEqProfileCanBeSavedAndReopened() {
        text("Equalizer").activate()
        text("New").activate()
        text("Save").activate()
        compose.onNode(hasSetTextAction()).performTextInput("Studio curve")
        saveProfile()
        text("New").activate()
        text("Profiles").activate()
        text("Studio curve").activate()
        text("Save").activate()
        text("Studio curve").assertExists()
    }

    private fun saveProfile() {
        text("Save").activate()
        text("Saved on this phone").assertExists()
        text("Done").activate()
    }

    @Test fun unsavedEqEditsSurviveActivityRecreation() {
        text("Equalizer").activate()
        text("Save").activate()
        compose.onNode(hasSetTextAction()).performTextInput("Original")
        saveProfile()
        compose.onNodeWithContentDescription("Band gain in decibels")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(4f) }
        text("Save").activate()
        compose.onNode(hasSetTextAction()).performTextReplacement("Renamed")
        compose.activityRule.scenario.recreate()
        text("Renamed").assertExists()
        saveProfile()
        text("+4 dB").assertExists()
        text("New").activate()
        text("Profiles").activate()
        text("Original").assertDoesNotExist()
        text("Renamed").activate()
        text("+4 dB").assertExists()
    }

    @Test fun presetAdjustmentsAndImportsStayLocal() {
        connect()
        text("Equalizer").activate()
        text("Profiles").activate()
        text("Start from Baseus Classic").activate()
        text("Save").activate()
        text("Baseus Classic copy").assertExists()
        saveProfile()
        text("New").activate()
        text("Profiles").activate()
        text("Baseus Classic copy").activate()
        text("Save").activate()
        text("Adjustments from Baseus Classic · 0 dB keeps the preset unchanged.").assertExists()
        text("Home").activate()
        text("Baseus Classic").assertExists()
    }

    @Test fun alreadyConnectedPairIsSelectedOnStartup() {
        compose.activity.intent.putExtra("scenario", "PRECONNECTED")
        compose.activityRule.scenario.recreate()
        awaitSync()
        text("80%").assertIsDisplayed()
        text("90%").assertIsDisplayed()
        text("Save").assertDoesNotExist()
    }

    @Test fun dockingAndUndockingWithoutLeavingHome() {
        connect()
        for ((scenario, level) in listOf("LEFT_DOCKED" to "90%", "RIGHT_DOCKED" to "80%", "STANDARD" to "90%")) {
            compose.activity.intent.putExtra("scenario", scenario)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(11, java.util.concurrent.TimeUnit.SECONDS)
            awaitText(level)
            if (scenario == "STANDARD") text("In case").assertDoesNotExist() else {
                awaitText("In case")
                text("0%").assertDoesNotExist()
            }
            text("ANC").assertIsEnabled()
        }
    }

    @Test fun dockedLeftDoesNotBlockRightGesturesOrModeChanges() {
        compose.activity.intent.putExtra("scenario", "LEFT_DOCKED")
        text("Open Device").activate()
        text("Baseus Bass EP10 Pro").activate()
        awaitSync()
        text("In case").assertIsDisplayed()
        text("Transparency").activate()
        awaitText("Verified on the earbuds: Transparency.")
        text("Gestures").activate()
        text("Right earbud").assertExists()
        compose.onNodeWithContentDescription("Single tap\nNone  ▾").assertIsEnabled()
        text("Refresh assignments").activate()
        awaitText("Gesture assignments read from the right earbud.")
    }

    @Test
    fun readsEasyEffectsAndWavelet() {
        val json = """{"output":{"equalizer#0":{"left":{"band0":{"frequency":100,"gain":-9},"band1":{"frequency":400,"gain":9},"band2":{"type":"Off"}}}}}"""
        val curve = importCurve(json)
        org.junit.Assert.assertEquals(listOf(-6,0,6,6,6,6,6,6), curve)
        org.junit.Assert.assertEquals(curve, importCurve("GraphicEQ: 100 -9; 400 9;"))
        org.junit.Assert.assertEquals(curve, importCurve("Preamp: -1 dB\r\nGraphicEQ : 100 -9;\r\n400 9; # comment"))
        org.junit.Assert.assertEquals(curve, importCurve(graphicEq(curve)))
        org.junit.Assert.assertTrue(runCatching { importCurve("GraphicEQ: 0 NaN") }.isFailure)
    }

    @Test
    fun gesturesWithoutAPairOfferDeviceSelection() {
        text("Gestures").activate()
        text("Unavailable").assertDoesNotExist()
        text("Open Device").activate()
        text("Baseus Bass EP10 Pro").activate()
        awaitSync()
        text("Gestures").activate()
        compose.onNodeWithContentDescription("Single tap\nNone  ▾").assertExists()
        text("Refresh assignments").activate()
        awaitText("Gesture assignments read from both earbuds.")
    }

    @Test
    fun openingGesturesRecoversFromInterruptedSettingsSync() {
        compose.activityRule.scenario.onActivity { it.intent.putExtra("scenario", "INTERRUPTED_SYNC") }
        text("Open Device").activate()
        text("Baseus Bass EP10 Pro").activate()
        awaitText("Some settings could not be read. Refresh to try again.")
        text("Gestures").activate()
        awaitText("Gesture assignments read from both earbuds.")
        compose.onNodeWithContentDescription("Single tap\nNone  ▾").assertExists()
        text("Right").activate()
        compose.onNodeWithContentDescription("Single tap\nNone  ▾").assertExists()
    }

    @Test
    fun rightEarbudAloneDoesNotBlockAncOrEq() {
        compose.activityRule.scenario.onActivity { it.intent.putExtra("scenario", "RIGHT_ONLY") }
        text("Open Device").activate()
        text("Baseus Bass EP10 Pro").activate()
        awaitSync()
        text("90%").assertExists()
        text("80%").assertDoesNotExist()
        text("Adaptive").activate()
        awaitText("Verified on the earbuds: Adaptive.")
        text("ANC").activate()
        compose.waitUntil(6000) { compose.onAllNodes(hasText("ANC") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        text("Equalizer").activate()
        text("Bass boost").activate()
        awaitText("Applied to earbuds")
        text("Gestures").activate()
        text("Right").activate()
        compose.onNodeWithContentDescription("Single tap\nNone  ▾").assertIsEnabled()
    }

    @Test
    fun silentFirmwareQueryReleasesControlsAndKeepsReadings() {
        compose.activityRule.scenario.onActivity { it.intent.putExtra("scenario", "STALLED_FIRMWARE") }
        text("Open Device").activate()
        text("Baseus Bass EP10 Pro").activate()
        awaitSync()
        text("Device").activate()
        text("Firmware · 1.2.23").assertExists()
        text("Check firmware").activate()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(6, java.util.concurrent.TimeUnit.SECONDS)
        awaitText("Firmware check timed out. Other controls are available.")
        compose.onNodeWithContentDescription("Back").activate()
        text("80%").assertExists()
        text("Baseus Classic").assertExists()
        text("Transparency").activate()
        awaitText("Verified on the earbuds: Transparency.")
    }

    @Test
    fun waveletPickerPreservesReadingsWithoutReconnecting() {
        connect()
        val activity = compose.activity
        activity.intent.putExtra("scenario", "CONNECTION_FAILURE")
        val file = java.io.File(activity.cacheDir, "test-eq.txt")
        file.writeText("\uFEFFGraphicEQ: 20 4; 100 2; 1000 0; 20000 -3;")
        text("Equalizer").activate()
        text("Import").activate()
        val request = org.robolectric.Shadows.shadowOf(activity).nextStartedActivityForResult
        org.junit.Assert.assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, request.intent.action)
        val scenario = compose.activityRule.scenario
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        scenario.onActivity {
            org.robolectric.Shadows.shadowOf(it).receiveResult(request.intent, android.app.Activity.RESULT_OK,
                android.content.Intent().setData(android.net.Uri.fromFile(file)))
        }
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        awaitText("Imported 8 bands. Save to keep this curve.")
        text("Done").activate()
        text("+2 dB").assertExists()
        compose.onNodeWithContentDescription("Choose preset").assertIsEnabled()
        text("Save").activate()
        text("Save").activate()
        text("Saved on this phone").assertExists()
        text("Done").activate()
        text("Home").activate()
        text("80%").assertExists()
    }

    @Test fun diagnosticReportShowsFailureWithoutDeviceIdentifier() {
        compose.activity.intent.putExtra("scenario", "INTERRUPTED_SYNC")
        text("Open Device").activate()
        text("Baseus Bass EP10 Pro").activate()
        awaitText("Some settings could not be read. Refresh to try again.")
        text("Device").activate()
        text("Connection diagnostics").activate()
        compose.onNode(hasText("Recent events", substring = true) and
            hasText("Some settings could not be read", substring = true)).assertExists()
        compose.onNode(hasText("ep10-pro-simulation", substring = true)).assertDoesNotExist()
        text("Copy report").assertIsEnabled()
    }

    private fun connect() {
        text("Open Device").activate()
        text("Baseus Bass EP10 Pro").activate()
        awaitSync()
        text("80%").assertExists()
        text("Equalizer").assertIsEnabled()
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
