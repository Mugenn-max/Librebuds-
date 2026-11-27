package org.librebuds

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

internal enum class Section(val title: String) {
    HOME("Home"), SOUND("Sound"), GESTURES("Gestures"), DEVICE("Device"),
}

internal data class ScreenState(
    val deviceName: String?,
    val connectionHint: String,
    val pairedDevices: List<Pair<String, () -> Unit>>,
    val requestPermission: (() -> Unit)?,
    val busy: Boolean,
    val batteries: EarbudSettings,
    val noiseSettings: List<NoiseSetting>,
    val lastAncSetting: NoiseSetting?,
    val eqPresets: List<EqPreset>,
    val equalizerIndex: Int?,
    val spatialModes: List<SpatialMode>,
    val spatialMode: SpatialMode?,
    val ldac: Boolean?,
    val gestureChoices: Map<GestureSlot, List<GestureAction>>,
    val assignments: Map<Earbud, Map<Gesture, Int>>,
)

internal class SettingsScreen(
    context: Context,
    private val navigate: (Section) -> Unit,
    private val setNoise: (NoiseSetting) -> Unit,
    private val setEq: (EqPreset) -> Unit,
    private val setSpatial: (SpatialMode) -> Unit,
    private val setLdac: (Boolean) -> Unit,
    private val readGestures: () -> Unit,
    private val refreshDevices: () -> Unit,
    private val clearSelection: () -> Unit,
    private val openBluetooth: () -> Unit,
    private val cancel: () -> Unit,
) : LinearLayout(context) {
    private val ink = context.getColor(R.color.ink)
    private val muted = context.getColor(R.color.muted)
    private val surface = context.getColor(R.color.surface)
    private val elevated = context.getColor(R.color.elevated)
    private val accent = context.getColor(R.color.primary)
    private val selectedSurface = context.getColor(R.color.selected_surface)
    private val selectedInk = context.getColor(R.color.selected_ink)
    private val scroll = ScrollView(context).apply { isFillViewport = true }
    private val content = column()
    private val navigation = row()
    private val title = label("", 30, bold = true).apply { isAccessibilityHeading = true }
    val status = label("", 14, muted).apply {
        accessibilityLiveRegion = TextView.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val cancelButton = control("Cancel", action = cancel)
    private var lastSection: Section? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(surface)
        column().apply {
            setPadding(dp(20), dp(12), dp(20), dp(8))
            addView(label("LibreBuds", 13, accent, bold = true))
            addView(title)
            addView(status)
            addView(cancelButton)
            this@SettingsScreen.addView(this)
        }
        content.setPadding(dp(16), dp(4), dp(16), dp(20))
        scroll.addView(content, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(scroll, LayoutParams(MATCH_PARENT, 0, 1f))
        navigation.setPadding(dp(5), dp(4), dp(5), dp(4))
        navigation.setBackgroundColor(elevated)
        addView(navigation)
    }

    fun render(section: Section, state: ScreenState, setGesture: (GestureSelection) -> Unit) {
        val sectionChanged = section != lastSection
        if (sectionChanged) {
            lastSection = section
            title.text = section.title
            navigation.removeAllViews()
            Section.entries.forEach { item ->
                navigation.addView(control(item.title, item == section) { navigate(item) }, weight())
            }
        }
        cancelButton.visibility = if (state.busy) VISIBLE else GONE

        val previousScroll = if (sectionChanged) 0 else scroll.scrollY
        content.removeAllViews()
        when (section) {
            Section.HOME -> home(state)
            Section.SOUND -> sound(state)
            Section.GESTURES -> gestures(state, setGesture)
            Section.DEVICE -> device(state)
        }
        // Keep the user's place when a setting is refreshed.
        scroll.post { scroll.scrollTo(0, previousScroll) }
    }

    private fun home(state: ScreenState) {
        card("Earbuds") {
            addView(label(state.deviceName ?: "No earbuds selected", 22, bold = true))
            addView(label(state.connectionHint, 14, muted))
            if (state.deviceName == null) addView(control("Open Device") { navigate(Section.DEVICE) })
        }
        card("Battery · Last reported") {
            val battery = state.batteries
            val meterRow = row()
            listOf("Left" to battery.left, "Right" to battery.right, "Case" to battery.case)
                .forEach { (name, value) ->
                    meterRow.addView(column().apply {
                        setPadding(dp(4), dp(4), dp(4), dp(4))
                        addView(label(name, 14, muted))
                        addView(label(value?.let { "$it%" } ?: "—", 22, bold = true))
                        if (value != null) addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                            max = 100
                            progress = value
                            progressTintList = ColorStateList.valueOf(accent)
                            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                        }, LayoutParams(MATCH_PARENT, dp(10)))
                        else addView(label("Unavailable", 12, muted))
                    }, weight())
                }
            addView(meterRow)
        }
        card("Noise control") {
            val reported = state.batteries.noise
            addView(label(reported?.label ?: "Unavailable", 20, bold = true))
            val choices = state.noiseSettings
            addView(segments(
                listOf("Normal", "ANC", "Transparency"),
                reported?.mode?.let { listOf(NoiseMode.NORMAL, NoiseMode.ANC, NoiseMode.TRANSPARENCY).indexOf(it) },
                listOf(NoiseMode.NORMAL, NoiseMode.ANC, NoiseMode.TRANSPARENCY).map { mode ->
                    !state.busy && choices.any { it.state.mode == mode }
                },
            ) { index ->
                when (index) {
                    0 -> choices.firstOrNull { it.state.mode == NoiseMode.NORMAL }?.let(setNoise)
                    1 -> {
                        val previous = state.lastAncSetting
                        if (previous == null) navigate(Section.SOUND)
                        else if (reported != previous.state) setNoise(previous)
                    }
                    2 -> choices.firstOrNull { it.state.mode == NoiseMode.TRANSPARENCY }?.let(setNoise)
                }
            })
        }
    }

    private fun sound(state: ScreenState) {
        val ready = state.deviceName != null && !state.busy
        val reported = state.batteries.noise
        card("ANC profiles") {
            addView(label(reported?.label ?: "Unavailable", 19, bold = true))
            val profiles = state.noiseSettings.filter { it.state.ancParameter?.let { value -> value in 0x65..0x68 } == true }
            if (profiles.isNotEmpty()) addView(segments(
                profiles.map { it.label },
                profiles.indexOfFirst { it.state == reported },
                List(profiles.size) { ready },
            ) { setNoise(profiles[it]) })
        }
        card("Custom ANC intensity") {
            val levels = state.noiseSettings.filter { it.state.ancParameter?.let { value -> value in 1..5 } == true }
            val current = levels.firstOrNull { it.state == reported }
            val currentLabel = when {
                current != null -> "Active level ${current.state.ancParameter}"
                reported == null -> "Unavailable"
                else -> "No active custom level"
            }
            addView(label(currentLabel, 16, muted))
            if (levels.isNotEmpty()) {
                var draft = current
                val value = label("Choose level 1–5", 14, muted)
                val apply = control("Apply intensity") { draft?.let(setNoise) }.apply { isEnabled = false }
                val slider = SeekBar(context).apply {
                    min = 1
                    max = 5
                    progress = current?.state?.ancParameter ?: 1
                    isEnabled = ready
                    contentDescription = "Custom ANC intensity, level 1 to 5"
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onStartTrackingTouch(bar: SeekBar) = Unit
                        override fun onStopTrackingTouch(bar: SeekBar) = Unit
                        override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                            if (!fromUser) return
                            draft = levels.firstOrNull { it.state.ancParameter == progress }
                            value.text = "Selected level $progress"
                            apply.isEnabled = ready && draft != null && draft != current
                        }
                    })
                }
                // Let a user deliberately choose the minimum even when the thumb already starts there.
                if (current == null) {
                    draft = levels.firstOrNull { it.state.ancParameter == 1 }
                    value.text = "Selected level 1"
                    apply.isEnabled = ready && draft != null
                } else {
                    value.text = "Selected level ${current.state.ancParameter}"
                }
                addView(value)
                addView(slider, LayoutParams(MATCH_PARENT, dp(48)))
                addView(apply)
            }
        }
        card("Equalizer") {
            val active = state.equalizerIndex?.let { index ->
                state.eqPresets.firstOrNull { it.index == index }?.label ?: "Unknown preset ($index)"
            }
            addView(label(active ?: "Unavailable", 19, bold = true))
            addView(control("Choose preset", enabled = ready && state.eqPresets.isNotEmpty()) {
                menu("Equalizer preset", state.eqPresets.map { it.label },
                    state.eqPresets.indexOfFirst { it.index == state.equalizerIndex }) {
                    setEq(state.eqPresets[it])
                }
            })
            addView(label("Custom EQ · Unsupported in this build", 14, muted))
        }
        card("Spatial audio") {
            addView(label(state.spatialMode?.label ?: "Unavailable", 19, bold = true))
            if (state.spatialModes.isNotEmpty()) {
                addView(segments(
                    state.spatialModes.map { it.label },
                    state.spatialModes.indexOf(state.spatialMode),
                    state.spatialModes.map { ready && (state.ldac != true || it == SpatialMode.NORMAL) },
                ) { setSpatial(state.spatialModes[it]) })
            }
            if (state.ldac == true) addView(label("Turn off LDAC to select Music or Cinema.", 14, muted))
        }
        card("Dynamic Sound") {
            addView(label("Dynamic Sound, Bass Boost and Dynamic Balance · Unsupported in this build", 14, muted))
        }
        card("LDAC") {
            val enabled = state.ldac
            if (enabled == null) addView(label("Unavailable", 16, muted))
            else addView(Switch(context).apply {
                text = if (enabled) "On" else "Off"
                contentDescription = "LDAC"
                minHeight = dp(48)
                isChecked = enabled
                isEnabled = ready
                setOnCheckedChangeListener { _, checked -> setLdac(checked) }
            }, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private fun gestures(state: ScreenState, setGesture: (GestureSelection) -> Unit) {
        content.addView(control("Read both earbuds’ gestures",
            enabled = state.deviceName != null && !state.busy && state.gestureChoices.isNotEmpty(),
            action = readGestures))
        for (ear in Earbud.entries) card("${ear.label} earbud") {
            for (gesture in listOf(Gesture.SINGLE_TAP, Gesture.DOUBLE_TAP, Gesture.TRIPLE_TAP, Gesture.HOLD)) {
                val slot = GestureSlot(ear, gesture)
                val id = state.assignments[ear]?.get(gesture)
                val current = GestureAction.entries.firstOrNull { it.id == id }
                val choices = state.gestureChoices[slot].orEmpty()
                val action = current?.label ?: id?.let { "Unknown action ($it)" } ?: "Unavailable"
                addView(label(gesture.label, 15, bold = true))
                if (current != null && current in choices) {
                    addView(control("$action  ▾", enabled = !state.busy) {
                        menu("${ear.label} · ${gesture.label}", choices.map { it.label }, choices.indexOf(current)) {
                            if (choices[it] != current) setGesture(GestureSelection(slot, choices[it]))
                        }
                    })
                } else {
                    addView(label(if (id == null) action else "$action · Read-only", 15, muted).apply {
                        setPadding(0, dp(3), 0, dp(12))
                    })
                }
            }
        }
    }

    private fun device(state: ScreenState) {
        card("Connection") {
            addView(label(state.deviceName ?: "No earbuds selected", 20, bold = true))
            addView(label(state.connectionHint, 14, muted))
            state.requestPermission?.let { addView(control("Allow Nearby devices", action = it)) }
            state.pairedDevices.forEach { (label, connect) ->
                addView(control(label, enabled = !state.busy, action = connect))
            }
            if (state.deviceName != null) {
                addView(control("Clear selection", enabled = !state.busy, action = clearSelection))
            }
            addView(control("Refresh paired devices", enabled = !state.busy, action = refreshDevices))
            addView(control("Android Bluetooth settings", enabled = !state.busy, action = openBluetooth))
        }
        card("Find Device") {
            addView(label("Unsupported in this build", 14, muted))
        }
        card("Device information") {
            addView(label(state.deviceName ?: "Unavailable", 17))
            if (state.deviceName != null) addView(label("Control connection · Bluetooth Classic", 14, muted))
        }
        card("Application settings") {
            addView(label("Appearance · Follows system", 16))
            addView(label("Bluetooth controls work offline.", 14, muted))
        }
    }

    private fun card(title: String, body: LinearLayout.() -> Unit) {
        val card = column().apply {
            background = shape(elevated, 22)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(label(title, 17, bold = true).apply { isAccessibilityHeading = true })
            body()
        }
        content.addView(card, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
    }

    private fun segments(labels: List<String>, selected: Int?, enabled: List<Boolean>, action: (Int) -> Unit) =
        row().apply {
            setPadding(0, dp(5), 0, 0)
            labels.forEachIndexed { index, text ->
                addView(control(text, index == selected, enabled[index]) { action(index) }, weight())
            }
        }

    private fun menu(title: String, items: List<String>, selected: Int, action: (Int) -> Unit) {
        AlertDialog.Builder(context)
            .setTitle(title)
            .setSingleChoiceItems(items.toTypedArray(), selected) { dialog, index ->
                dialog.dismiss()
                if (index != selected) action(index)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun control(text: String, active: Boolean = false, enabled: Boolean = true, action: () -> Unit) =
        Button(context).apply {
            this.text = text
            textSize = 13f
            isAllCaps = false
            minHeight = dp(48)
            minimumHeight = dp(48)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(3), dp(4), dp(3), dp(4))
            setTextColor(if (!enabled) muted else if (active) selectedInk else ink)
            background = RippleDrawable(ColorStateList.valueOf(accent and 0x33ffffff),
                shape(if (active) selectedSurface else surface, 16), null)
            isSelected = active
            isEnabled = enabled
            setOnClickListener { action() }
        }

    private fun label(text: String, size: Int, color: Int = ink, bold: Boolean = false) =
        TextView(context).apply {
            this.text = text
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, dp(3), 0, dp(3))
        }

    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    private fun row() = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun weight() = LayoutParams(0, WRAP_CONTENT, 1f).apply {
        marginStart = dp(2)
        marginEnd = dp(2)
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
