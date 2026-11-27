package org.librebuds

import android.content.Context
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    private val eqLibrary: CustomEqLibrary,
    private val readGestures: () -> Unit,
    private val refreshDevices: () -> Unit,
    private val clearSelection: () -> Unit,
    private val openBluetooth: () -> Unit,
    private val cancel: () -> Unit,
) : FrameLayout(context) {
    var statusText by mutableStateOf("")
    private var section by mutableStateOf(Section.HOME)
    private var state by mutableStateOf<ScreenState?>(null)
    private var setGesture: (GestureSelection) -> Unit = {}
    private var overlay by mutableStateOf<Overlay?>(null)
    private var eqOpen by mutableStateOf(false)

    init {
        id = android.R.id.custom
        addView(ComposeView(context).apply {
            id = ViewId
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { LibreTheme { state?.let { App(it) } } }
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun render(section: Section, state: ScreenState, setGesture: (GestureSelection) -> Unit) {
        this.section = section
        this.setGesture = setGesture
        this.state = state
    }

    fun confirm(title: String, message: String, action: String, confirm: () -> Unit) {
        overlay = Overlay.Confirm(title, message, action, confirm)
    }

    fun editName(initial: String, fallback: String, save: (String) -> Unit) {
        overlay = Overlay.Name(initial, fallback, save)
    }

    private fun choices(title: String, items: List<String>, active: Int, select: (Int) -> Unit) {
        overlay = Overlay.Choices(title, items, active, select)
    }

    @Composable
    private fun App(data: ScreenState) {
        val scrollPositions = Section.entries.map { rememberScrollState() }
        var side by rememberSaveable { mutableIntStateOf(0) }
        var ancExpanded by remember(data.deviceName) { mutableStateOf(false) }
        var customExpanded by remember(data.deviceName) { mutableStateOf(false) }
        val palette = MaterialTheme.colorScheme
        Column(Modifier.fillMaxSize().background(palette.background)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Mark("brand", Modifier.size(22.dp), palette.primary)
                    Text(context.getString(R.string.app_name), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                if (data.busy) QuietAction("Cancel", action = cancel)
                else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (statusText == "Settings read from the earbuds.") {
                        Text("Synced", color = palette.onSurfaceVariant, fontSize = 11.sp,
                            modifier = Modifier.clearAndSetSemantics {
                                contentDescription = statusText
                                liveRegion = LiveRegionMode.Polite
                            })
                    }
                    if (data.deviceName != null && section != Section.DEVICE) {
                        CompactIcon("device", "Device settings") { navigate(Section.DEVICE) }
                    }
                }
            }
            if (statusText.isNotBlank() && statusText != "Settings read from the earbuds.") {
                Text(
                    statusText, color = palette.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val gutter = if (maxWidth < 370.dp) 18.dp else 24.dp
                key(section) {
                    Column(
                        Modifier.align(Alignment.TopCenter).widthIn(max = 560.dp).fillMaxWidth()
                            .verticalScroll(scrollPositions[section.ordinal])
                            .padding(start = gutter, end = gutter, bottom = 22.dp),
                    ) {
                        when (section) {
                            Section.HOME -> Home(data, ancExpanded, customExpanded,
                                changeAnc = { ancExpanded = it }, changeCustom = { customExpanded = it })
                            Section.SOUND -> Sound(data)
                            Section.GESTURES -> Gestures(data, side) { side = it }
                            Section.DEVICE -> Device(data)
                        }
                    }
                }
            }
            HorizontalDivider(color = palette.outlineVariant)
            Row(
                Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 9.dp).selectableGroup(),
            ) {
                for (tab in Section.entries) {
                    val active = tab == section
                    val color = if (active) palette.primary else palette.onSurfaceVariant
                    Column(
                        Modifier.weight(1f).heightIn(min = 61.dp)
                            .selectable(active, role = Role.Tab, onClick = { navigate(tab) })
                            .padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Mark(tab.name.lowercase(), Modifier.size(20.dp), color)
                        Text(tab.title, color = color, fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                        if (active) Box(Modifier.size(3.dp).background(color, CircleShape))
                    }
                }
            }
        }

        if (eqOpen) {
            EqWorkspace(eqLibrary) { eqOpen = false }
        }
        when (val popup = overlay) {
            null -> Unit
            is Overlay.Confirm -> StudioDialog(popup.title, dismiss = { overlay = null }) {
                Text(popup.message, color = palette.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                DialogActions(popup.action, dismiss = { overlay = null }) {
                    overlay = null
                    popup.confirm()
                }
            }
            is Overlay.Choices -> StudioDialog(popup.title, dismiss = { overlay = null }) {
                Column(Modifier.heightIn(max = 370.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
                    popup.items.forEachIndexed { index, item ->
                        val selected = popup.active == index
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 49.dp)
                                .selectable(selected, role = Role.RadioButton, onClick = {
                                    overlay = null
                                    popup.select(index)
                                }),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(item, Modifier.weight(1f), fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                            if (selected) Mark("check", Modifier.size(18.dp), palette.primary)
                        }
                        HorizontalDivider(color = palette.outlineVariant)
                    }
                }
                QuietAction("Cancel") { overlay = null }
            }
            is Overlay.Name -> {
                var value by remember(popup) { mutableStateOf(popup.initial) }
                StudioDialog("Rename earbuds", dismiss = { overlay = null }) {
                    Text("This name is saved on this phone.", color = palette.onSurfaceVariant, fontSize = 14.sp)
                    OutlinedTextField(value, { value = it.take(40) }, singleLine = true,
                        label = { Text("Earbud name") }, placeholder = { Text(popup.fallback) },
                        modifier = Modifier.fillMaxWidth())
                    DialogActions("Save", dismiss = { overlay = null }) {
                        overlay = null
                        popup.save(value)
                    }
                }
            }
        }
    }

    @Composable
    private fun Home(
        data: ScreenState, ancExpanded: Boolean, customExpanded: Boolean,
        changeAnc: (Boolean) -> Unit, changeCustom: (Boolean) -> Unit,
    ) {
        val palette = MaterialTheme.colorScheme
        val reported = data.batteries.noise
        Heading(data.deviceName ?: "Your earbuds")
        Row(
            Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.size(5.dp).background(
                if (data.deviceName != null) palette.primary else palette.outline, CircleShape))
            Text(if (data.deviceName != null && !data.busy) "Paired" else data.connectionHint,
                color = palette.onSurfaceVariant, fontSize = 13.sp)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            EarbudPortrait(Modifier.fillMaxWidth().height(if (maxWidth < 340.dp) 132.dp else 184.dp)
                .padding(top = 8.dp))
        }
        if (data.deviceName == null) {
            PrimaryAction("Open Device", Modifier.fillMaxWidth()) { navigate(Section.DEVICE) }
        } else {
            Row(Modifier.fillMaxWidth().padding(bottom = 23.dp)) {
                Battery("Left", data.batteries.left, Modifier.weight(1f))
                Battery("Case", data.batteries.case, Modifier.weight(1f))
                Battery("Right", data.batteries.right, Modifier.weight(1f))
            }
            GroupTitle("Noise control", if (reported == null) "Unavailable" else null)
            val modes = listOf(NoiseMode.NORMAL, NoiseMode.ANC, NoiseMode.TRANSPARENCY)
            Selector(listOf("Normal", "ANC", "Transparency"), modes.indexOf(reported?.mode),
                listOf("normal", "wave", "ambient"), modes.map { mode ->
                    !data.busy && data.noiseSettings.any { it.state.mode == mode }
                }) { index ->
                if (index == 1) {
                    if (reported?.mode == NoiseMode.ANC) changeAnc(!ancExpanded)
                    else {
                        changeAnc(true)
                        data.lastAncSetting?.let(setNoise)
                    }
                } else {
                    changeAnc(false)
                    changeCustom(false)
                    data.noiseSettings.firstOrNull { it.state.mode == modes[index] }?.let(setNoise)
                }
            }
            if (ancExpanded || reported?.mode == NoiseMode.ANC) {
                AncProfiles(data, customExpanded, changeCustom)
            }
        }
    }

    @Composable
    private fun AncProfiles(data: ScreenState, customExpanded: Boolean, changeCustom: (Boolean) -> Unit) {
        val current = data.batteries.noise
        val profiles = data.noiseSettings.filter { (it.state.ancParameter ?: 0) in 0x65..0x68 }
        val levels = data.noiseSettings.filter { (it.state.ancParameter ?: 0) in 1..5 }
        val activeLevel = levels.firstOrNull { it.state == current }
        val names = profiles.map { it.label } + if (levels.isEmpty()) emptyList() else listOf("Customizable")
        val chosen = if (customExpanded || activeLevel != null) profiles.size
            else profiles.indexOfFirst { it.state == current }
        SettingRow("ANC profile · ${names.getOrNull(chosen) ?: "Choose"}", "wave", enabled = !data.busy) {
            choices("ANC profile", names, chosen) { index ->
                changeCustom(index == profiles.size)
                if (index < profiles.size) setNoise(profiles[index])
            }
        }
        if (chosen == profiles.size && levels.isNotEmpty()) {
            var draft by remember(activeLevel, levels) { mutableIntStateOf(activeLevel?.state?.ancParameter ?: 1) }
            val active = activeLevel?.state?.ancParameter
            val text = when {
                draft == active -> "Active level $draft"
                active != null -> "Selected level $draft · Active level $active"
                else -> "Selected level $draft"
            }
            GroupTitle("ANC intensity", text)
            Slider(draft.toFloat(), { draft = kotlin.math.round(it).toInt() },
                valueRange = 1f..5f, steps = 3, enabled = !data.busy,
                modifier = Modifier.semantics { contentDescription = "Customizable ANC intensity" })
            QuietAction("Apply intensity", enabled = !data.busy && draft != active) {
                levels.firstOrNull { it.state.ancParameter == draft }?.let(setNoise)
            }
        }
    }

    @Composable
    private fun Sound(data: ScreenState) {
        Heading("Sound")
        Spacer(Modifier.height(19.dp))
        val ready = data.deviceName != null && !data.busy
        val preset = data.eqPresets.firstOrNull { it.index == data.equalizerIndex }
        GroupTitle("Equalizer")
        SettingRow("Choose preset", "eq", preset?.label
            ?: data.equalizerIndex?.let { "Unknown preset ($it)" } ?: "Unavailable",
            enabled = ready && data.eqPresets.isNotEmpty()) {
            choices("Equalizer preset", data.eqPresets.map { it.label }, data.eqPresets.indexOf(preset)) {
                if (data.eqPresets[it] != preset) setEq(data.eqPresets[it])
            }
        }
        SettingRow("Customizable EQ", "curve", "Profiles saved on this phone", enabled = !data.busy) { eqOpen = true }
        Spacer(Modifier.height(19.dp))
        GroupTitle("Spatial audio", if (data.spatialMode == null && data.spatialModes.isNotEmpty()) "Unavailable" else null)
        if (data.spatialModes.isNotEmpty()) Selector(
            data.spatialModes.map { it.label }, data.spatialModes.indexOf(data.spatialMode),
            listOf("normal", "music", "cinema"), data.spatialModes.map { ready && (data.ldac != true || it == SpatialMode.NORMAL) },
        ) { setSpatial(data.spatialModes[it]) }
        else Caption("Unavailable")
        if (data.ldac == true) Caption("Turn off LDAC to select Music or Cinema.")
        Spacer(Modifier.height(21.dp))
        GroupTitle("Playback")
        if (data.supportsDeviceDetails) {
            ToggleRow("Low Latency Mode", "latency",
                if (data.ldac == true) "Turn off LDAC to use this setting." else "Reduces delay for videos and games.",
                data.lowLatency, ready && data.ldac == false, setLowLatency)
        }
        ToggleRow("LDAC", "wave", "High-quality audio codec setting", data.ldac, ready) { checked ->
            val message = if (checked) {
                "The earbuds will restart. LDAC disables dual-device connection, spatial audio and Low Latency Mode. It can affect ANC options, battery life and playback stability."
            } else "The earbuds will restart. Dual-device connection will be available again."
            confirm(if (checked) "Enable LDAC?" else "Disable LDAC?", message, "Continue") {
                setLdac(checked)
            }
        }
    }

    @Composable
    private fun Gestures(data: ScreenState, side: Int, selectSide: (Int) -> Unit) {
        Heading("Gestures")
        Spacer(Modifier.height(17.dp))
        Selector(listOf("Left", "Right"), side) { selectSide(it) }
        val ear = Earbud.entries[side]
        Spacer(Modifier.height(16.dp))
        GroupTitle("${ear.label} earbud")
        for (gesture in listOf(Gesture.SINGLE_TAP, Gesture.DOUBLE_TAP, Gesture.TRIPLE_TAP, Gesture.HOLD)) {
            val slot = GestureSlot(ear, gesture)
            val id = data.assignments[ear]?.get(gesture)
            val current = GestureAction.entries.firstOrNull { it.id == id }
            val action = current?.label ?: id?.let { "Unknown action ($it)" } ?: "Unavailable"
            val options = data.gestureChoices[slot].orEmpty()
            val editable = id != null && options.isNotEmpty()
            val icon = if (gesture == Gesture.HOLD) "hold" else "tap"
            // Keep the full accessibility label on one actionable node.
            if (editable) SettingRow(gesture.label, icon, action, enabled = !data.busy,
                semanticLabel = "${gesture.label}\n$action  ▾") {
                choices("${ear.label} · ${gesture.label}", options.map { it.label }, options.indexOf(current)) {
                    if (options[it] != current) setGesture(GestureSelection(slot, options[it]))
                }
            } else SettingRow(gesture.label, icon, if (id != null) "$action · Read-only" else action)
        }
        QuietAction("Refresh assignments", enabled = data.deviceName != null && !data.busy &&
            data.gestureChoices.isNotEmpty(), action = readGestures)
        Spacer(Modifier.height(18.dp))
        GroupTitle("Call controls")
        SettingRow("Double-tap", "call", "Answer / End a call")
        SettingRow("Tap and hold", "hold", "Decline a call")
    }

    @Composable
    private fun Device(data: ScreenState) {
        Heading("Device")
        Spacer(Modifier.height(17.dp))
        GroupTitle("Connection")
        Caption(data.connectionHint)
        data.requestPermission?.let { SettingRow("Allow Nearby devices", "device", action = it) }
        for ((label, connect) in data.pairedDevices) {
            SettingRow(label, if (label == "Refresh settings") "refresh" else "device",
                enabled = !data.busy, action = connect)
        }
        if (data.deviceName == null) SettingRow("Refresh paired devices", "refresh",
            enabled = !data.busy, action = refreshDevices)
        if (data.showBluetoothSettings) SettingRow("Android Bluetooth settings", "device",
            enabled = !data.busy, action = openBluetooth)
        if (data.deviceName != null) {
            Spacer(Modifier.height(17.dp))
            GroupTitle("About earbuds")
            data.deviceModel?.let { SettingRow("Model", "device", it) }
            val firmware = data.firmware
            val value = when {
                firmware == null -> "Unavailable"
                firmware.left == firmware.right -> firmware.left
                else -> "Left ${firmware.left} / Right ${firmware.right}"
            }
            SettingRow("Firmware · $value", "info")
            SettingRow("Rename in LibreBuds", "edit", enabled = !data.busy, action = rename)
            SettingRow("How to connect two devices", "pair") {
                confirm("Dual-device connection",
                    "1. Pair the earbuds with your first device.\n2. Take both earbuds out of the case and hold both touch controls for three seconds.\n3. Pair the second device.\n4. Reconnect the first device in its Bluetooth settings.\n\nPaired devices can reconnect automatically. Only one device can play audio at a time. Calls take priority. Pause media on one device before playing on the other. Turn off LDAC to use dual-device connection.",
                    "Done") {}
            }
            SettingRow("Forget in LibreBuds", "remove", enabled = !data.busy) {
                confirm("Forget in LibreBuds?", "Android will keep the earbuds paired.", "Forget", clearSelection)
            }
        }
        Spacer(Modifier.height(17.dp))
        GroupTitle("App")
        SettingRow("Appearance", "theme", "Follows system")
    }

    private sealed interface Overlay {
        data class Choices(val title: String, val items: List<String>, val active: Int, val select: (Int) -> Unit) : Overlay
        data class Confirm(val title: String, val message: String, val action: String, val confirm: () -> Unit) : Overlay
        data class Name(val initial: String, val fallback: String, val save: (String) -> Unit) : Overlay
    }

    private companion object {
        val ViewId = android.view.View.generateViewId()
    }
}
