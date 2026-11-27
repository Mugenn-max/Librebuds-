package org.librebuds

internal enum class Earbud(val id: Int, val label: String) {
    LEFT(0, "Left"), RIGHT(1, "Right"),
}

internal enum class Gesture(val id: Int, val label: String) {
    DOUBLE_TAP(0, "Double tap"), TRIPLE_TAP(1, "Triple tap"),
    HOLD(2, "Touch and hold"), SINGLE_TAP(3, "Single tap"),
}

internal enum class GestureAction(val id: Int, val label: String) {
    NONE(0, "None"), PLAY_PAUSE(1, "Play / pause"), PREVIOUS_TRACK(2, "Previous track"),
    NEXT_TRACK(3, "Next track"), NOISE_CONTROL(6, "Noise control"),
}

internal data class GestureSlot(val earbud: Earbud, val gesture: Gesture)

internal data class GestureSelection(val slot: GestureSlot, val action: GestureAction)

internal data class GestureChange(val assignments: Map<Gesture, Int>, val acknowledged: Boolean)

// Capture 3 covers both single-tap values, the left double-tap change and the
// left triple-tap change. The previous left double/triple values were observed
// in readback and are included so the user can restore those assignments.
internal val ep10GestureChoices = mapOf(
    GestureSlot(Earbud.LEFT, Gesture.SINGLE_TAP) to listOf(GestureAction.NONE, GestureAction.PLAY_PAUSE),
    GestureSlot(Earbud.RIGHT, Gesture.SINGLE_TAP) to listOf(GestureAction.NONE, GestureAction.PLAY_PAUSE),
    GestureSlot(Earbud.LEFT, Gesture.DOUBLE_TAP) to listOf(GestureAction.PLAY_PAUSE, GestureAction.PREVIOUS_TRACK),
    GestureSlot(Earbud.LEFT, Gesture.TRIPLE_TAP) to listOf(GestureAction.PREVIOUS_TRACK, GestureAction.PLAY_PAUSE),
)
