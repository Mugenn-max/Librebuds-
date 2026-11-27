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
    val deviceModel: String?,
    val firmware: FirmwareVersions?,
    val supportsDeviceDetails: Boolean,
    val lowLatency: Boolean?,
    val connectionHint: String,
    val pairedDevices: List<Pair<String, () -> Unit>>,
    val requestPermission: (() -> Unit)?,
    val showBluetoothSettings: Boolean,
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
    private val setLowLatency: (Boolean) -> Unit,
    private val rename: () -> Unit,
    private val openCustomEq: () -> Unit,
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
    private var gestureSide = Earbud.LEFT
    private var ancExpanded = false
    private var customExpanded = false
    private var renderedDevice: String? = null
    private var repaintControls: () -> Unit = {}

    init {
        orientation = VERTICAL
        setBackgroundColor(surface)
        column().apply {
            setPadding(dp(20), dp(12), dp(20), dp(8))
            addView(label(context.getString(R.string.app_name), 13, accent, bold = true))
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
        repaintControls = { render(section, state, setGesture) }
        if (state.deviceName != renderedDevice) {
            renderedDevice = state.deviceName
            ancExpanded = false
            customExpanded = false
        }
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
            Section.HOME -> home(state) { render(section, state, setGesture) }
            Section.SOUND -> sound(state)
            Section.GESTURES -> gestures(state, setGesture) { render(section, state, setGesture) }
            Section.DEVICE -> device(state)
        }
        // Keep the user's place when a setting is refreshed.
        scroll.post { scroll.scrollTo(0, previousScroll) }
    }

    private fun home(state: ScreenState, redraw: () -> Unit) {
        card("Earbuds") {
            addView(label(state.deviceName ?: "No earbuds selected", 22, bold = true))
            addView(label(state.connectionHint, 14, muted))
            if (state.deviceName == null) addView(control("Open Device") { navigate(Section.DEVICE) })
        }
        card("Battery · Last reported") {
            val battery = state.batteries
            val meterRow = row().apply { gravity = Gravity.TOP }
            listOf("Left" to battery.left, "Case" to battery.case, "Right" to battery.right)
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
                    0, 2 -> {
                        ancExpanded = false
                        customExpanded = false
                        val mode = if (index == 0) NoiseMode.NORMAL else NoiseMode.TRANSPARENCY
                        choices.firstOrNull { it.state.mode == mode }?.let(setNoise)
                    }
                    1 -> {
                        if (reported?.mode == NoiseMode.ANC) {
                            ancExpanded = !ancExpanded
                        } else {
                            ancExpanded = true
                            val previous = state.lastAncSetting
                            if (previous != null) setNoise(previous) else redraw()
                            return@segments
                        }
                        redraw()
                    }
                }
            })
            if (ancExpanded || reported?.mode == NoiseMode.ANC) {
                addAncProfiles(state, redraw)
            }
        }
    }

    private fun LinearLayout.addAncProfiles(state: ScreenState, redraw: () -> Unit) {
        val reported = state.batteries.noise
        val profiles = state.noiseSettings.filter { (it.state.ancParameter ?: 0) in 0x65..0x68 }
        val levels = state.noiseSettings.filter { (it.state.ancParameter ?: 0) in 1..5 }
        if (profiles.isEmpty() && levels.isEmpty()) return
        val custom = levels.firstOrNull { it.state == reported }
        val names = profiles.map { it.label } + if (levels.isEmpty()) emptyList() else listOf("Customizable")
        val selected = if (customExpanded || custom != null) profiles.size
            else profiles.indexOfFirst { it.state == reported }
        addView(control("ANC profile · ${names.getOrNull(selected) ?: "Choose"}", enabled = !state.busy) {
            menu("ANC profile", names, -1) { index ->
                customExpanded = index == profiles.size
                if (customExpanded) redraw() else setNoise(profiles[index])
            }
        })
        if (selected != profiles.size || levels.isEmpty()) return
        var draft = custom ?: levels.first()
        fun intensityLabel(): String {
            val level = draft.state.ancParameter
            val active = custom?.state?.ancParameter
            return when {
                active == level -> "Active level $level"
                active != null -> "Selected level $level · Active level $active"
                else -> "Selected level $level"
            }
        }
        val value = label(intensityLabel(), 14, muted)
        val apply = control("Apply intensity", enabled = !state.busy && draft != custom) { setNoise(draft) }
        addView(value)
        addView(SeekBar(context).apply {
            min = 1
            max = 5
            progress = draft.state.ancParameter ?: 1
            isEnabled = !state.busy
            contentDescription = "Customizable ANC intensity"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    draft = levels.firstOrNull { it.state.ancParameter == progress } ?: return
                    value.text = intensityLabel()
                    apply.isEnabled = draft != custom
                }
            })
        }, LayoutParams(MATCH_PARENT, dp(48)))
        addView(apply)
    }

    private fun sound(state: ScreenState) {
        val ready = state.deviceName != null && !state.busy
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
            addView(control("Customizable EQ", enabled = !state.busy, action = openCustomEq))
        }
        card("Spatial audio") {
            addView(label(state.spatialMode?.label ?: "Unavailable", 19, bold = true))
            if (state.spatialModes.isNotEmpty()) {
                addView(segments(
                    state.spatialModes.map { it.label },
                    state.spatialModes.indexOf(state.spatialMode),
                    state.spatialModes.map { ready && (state.ldac != true || it == SpatialMode.NORMAL) },
                    listOf(R.drawable.ic_spatial_normal, R.drawable.ic_spatial_music, R.drawable.ic_spatial_cinema),
                ) { setSpatial(state.spatialModes[it]) })
            }
            if (state.ldac == true) addView(label("Turn off LDAC to select Music or Cinema.", 14, muted))
        }
        if (state.supportsDeviceDetails) card("Low Latency Mode") {
            val enabled = state.lowLatency
            if (enabled == null) addView(label("Unavailable", 14, muted))
            else addView(Switch(context).apply {
                text = if (enabled) "On" else "Off"
                contentDescription = "Low Latency Mode"
                minHeight = dp(48)
                isChecked = enabled
                isEnabled = ready && state.ldac == false
                setOnCheckedChangeListener { _, checked -> setLowLatency(checked) }
            }, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(label(
                if (state.ldac == true) "Turn off LDAC to use Low Latency Mode."
                else "Reduces audio delay for better audio and video synchronization.",
                14, muted,
            ))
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
                setOnCheckedChangeListener { _, checked ->
                    setOnCheckedChangeListener(null)
                    isChecked = enabled
                    AlertDialog.Builder(context)
                        .setTitle(if (checked) "Enable LDAC?" else "Disable LDAC?")
                        .setMessage(if (checked) {
                            "The earbuds will restart. LDAC disables dual-device connection, spatial audio and Low Latency Mode, and may change the available ANC controls. It can reduce battery life or cause audio stuttering."
                        } else {
                            "The earbuds will restart. Dual-device connection will be available again."
                        })
                        .setPositiveButton("Continue") { _, _ -> setLdac(checked) }
                        .setNegativeButton("Cancel") { _, _ -> repaintControls() }
                        .setOnCancelListener { repaintControls() }
                        .show()
                }
            }, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(label("Earbud setting. Audio codec use depends on your phone.", 13, muted))
        }
    }

    private fun gestures(
        state: ScreenState, setGesture: (GestureSelection) -> Unit, redraw: () -> Unit,
    ) {
        content.addView(segments(Earbud.entries.map { it.label }, gestureSide.ordinal,
            listOf(true, true)) {
            gestureSide = Earbud.entries[it]
            redraw()
        })
        val ear = gestureSide
        card("${ear.label} earbud") {
            for (gesture in listOf(Gesture.SINGLE_TAP, Gesture.DOUBLE_TAP, Gesture.TRIPLE_TAP, Gesture.HOLD)) {
                val slot = GestureSlot(ear, gesture)
                val id = state.assignments[ear]?.get(gesture)
                val current = GestureAction.entries.firstOrNull { it.id == id }
                val choices = state.gestureChoices[slot].orEmpty()
                val action = current?.label ?: id?.let { "Unknown action ($it)" } ?: "Unavailable"
                if (id != null && choices.isNotEmpty()) {
                    addView(control("${gesture.label}\n$action  ▾", enabled = !state.busy) {
                        menu("${ear.label} · ${gesture.label}", choices.map { it.label }, choices.indexOf(current)) {
                            if (choices[it] != current) setGesture(GestureSelection(slot, choices[it]))
                        }
                    }.apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START; setPadding(dp(12), 0, dp(12), 0) })
                } else {
                    addView(label(gesture.label, 15, bold = true))
                    addView(label(if (id == null) action else "$action · Read-only", 14, muted))
                }
            }
            addView(control("Refresh assignments",
                enabled = state.deviceName != null && !state.busy && state.gestureChoices.isNotEmpty(),
                action = readGestures))
        }
        card("Call controls") {
            addView(label("Double-tap · Answer / End a call", 15))
            addView(label("Tap and hold · Decline a call", 15))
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
                addView(control("Forget in LibreBuds", enabled = !state.busy) {
                    AlertDialog.Builder(context).setTitle("Forget in LibreBuds?")
                        .setMessage("Android will keep the earbuds paired.")
                        .setPositiveButton("Forget") { _, _ -> clearSelection() }
                        .setNegativeButton("Cancel", null).show()
                })
            }
            if (state.deviceName == null) {
                addView(control("Refresh paired devices", enabled = !state.busy, action = refreshDevices))
            }
            if (state.showBluetoothSettings) {
                addView(control("Android Bluetooth settings", enabled = !state.busy, action = openBluetooth))
            }
        }
        card("Device information") {
            if (state.deviceModel != state.deviceName || state.deviceModel == null) {
                addView(label(state.deviceModel ?: "Unavailable", 17))
            }
            if (state.deviceModel != null) {
                val firmware = state.firmware
                addView(label(when {
                    firmware == null -> "Firmware · Unavailable"
                    firmware.left == firmware.right -> "Firmware · ${firmware.left}"
                    else -> "Firmware · Left ${firmware.left} / Right ${firmware.right}"
                }, 14, muted))
                addView(control("Rename in LibreBuds", enabled = !state.busy, action = rename))
            }
        }
        card("Dual-device connection") {
            addView(control("How to connect two devices") {
                AlertDialog.Builder(context)
                    .setTitle("Dual-device connection")
                    .setMessage(
                        "1. Pair the earbuds with your first device.\n" +
                        "2. With both earbuds out of the case, hold both touch controls for three seconds.\n" +
                        "3. Pair the second device.\n" +
                        "4. Reconnect the first device in its Bluetooth settings.\n\n" +
                        "Paired devices can reconnect automatically. Only one can play audio at a time. " +
                        "Calls take priority. Pause playback on the first device before playing media on the second.\n\n" +
                        "LDAC disables dual-device connection. Turning LDAC off restores it."
                    )
                    .setPositiveButton("Done", null).show()
            })
        }
        card("Application settings") {
            addView(label("Appearance · Follows system", 16))
        }
    }

    private fun card(title: String, body: LinearLayout.() -> Unit) {
        val card = column().apply {
            background = shape(elevated, 22)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            addView(label(title, 17, bold = true).apply { isAccessibilityHeading = true })
            body()
            for (index in 1 until childCount) {
                val child = getChildAt(index)
                if (child is Button) {
                    val layout = child.layoutParams as LayoutParams
                    layout.topMargin = dp(4)
                    child.layoutParams = layout
                }
            }
        }
        content.addView(card, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    private fun segments(labels: List<String>, selected: Int?, enabled: List<Boolean>, icons: List<Int> = emptyList(), action: (Int) -> Unit) =
        row().apply {
            setPadding(0, dp(5), 0, 0)
            labels.forEachIndexed { index, text ->
                addView(control(text, index == selected, enabled[index]) { action(index) }.apply {
                    icons.getOrNull(index)?.let { icon ->
                        val drawable = context.getDrawable(icon)?.mutate()
                        drawable?.setTint(currentTextColor)
                        drawable?.setBounds(0, 0, dp(16), dp(16))
                        setCompoundDrawables(null, drawable, null, null)
                    }
                }, weight())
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
            stateListAnimator = null
            elevation = 0f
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
