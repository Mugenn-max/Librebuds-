package org.librebuds

import androidx.compose.foundation.selection.selectable
import android.content.Context
import android.widget.FrameLayout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class Section(val title: String) {
    HOME("Home"), GESTURES("Gestures"), DEVICE("Device"), EQ("Equalizer"),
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
    val enableBluetooth: (() -> Unit)?,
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
    private val exportEq: (String, List<Int>) -> Unit,
    private val checkFirmware: () -> Unit,
    private val importEq: () -> Unit,
    private val eqLibrary: CustomEqLibrary,
    private val readGestures: () -> Unit,
    private val refreshDevices: () -> Unit,
    private val clearSelection: () -> Unit,
    private val openBluetooth: () -> Unit,
    private val diagnostics: () -> String,
    private val cancel: () -> Unit,
) : FrameLayout(context) {
    var statusText by mutableStateOf("")
    private var showTop by mutableStateOf(false)
    fun revealBatteries() { showTop = true }
    private var section by mutableStateOf(Section.HOME)
    private var state by mutableStateOf<ScreenState?>(null)
    private var setGesture: (GestureSelection) -> Unit = {}
    private var overlay by mutableStateOf<Overlay?>(null)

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
        val pages = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        LaunchedEffect(showTop, data.busy, section) {
            if (showTop && !data.busy && section == Section.HOME) {
                scrollPositions[Section.HOME.ordinal].scrollTo(0)
                showTop = false
            }
        }
        LaunchedEffect(statusText) {
            if (statusText.startsWith("Verified") || statusText == "Firmware checked." ||
                statusText == "Gesture assignments read from both earbuds.") {
                kotlinx.coroutines.delay(4000)
                statusText = ""
            }
        }
        var side by rememberSaveable { mutableIntStateOf(0) }
        LaunchedEffect(section, data.batteries.reportingSides) {
            if (section == Section.GESTURES) data.batteries.reportingSides.singleOrNull()?.let { side = it.ordinal }
        }
        var customExpanded by remember(data.deviceName) { mutableStateOf(false) }
        val palette = MaterialTheme.colorScheme
        val compact = LocalConfiguration.current.screenWidthDp < 360
        Column(Modifier.fillMaxSize().background(palette.background)) {
            Row(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp).fillMaxWidth()
                .heightIn(min = if (compact) 52.dp else 62.dp).padding(horizontal = DisplayTokens.gutter),
                verticalAlignment = Alignment.CenterVertically) {
                if (section != Section.HOME) CompactIcon("back", "Back") { navigate(Section.HOME) }
                Text("LibreBuds",
                    fontFamily = DisplayTokens.display, fontSize = if (compact) 23.sp else 28.sp,
                    lineHeight = 31.sp, modifier = Modifier.weight(1f))
                if (data.busy) QuietAction("Cancel", action = cancel)
                else if (section == Section.HOME) {
                    // This is the last sync result. The transport closes after every read.
                    val connected = data.deviceName != null && (data.batteries.left != null ||
                        data.batteries.right != null || data.batteries.noise != null) &&
                        !statusText.startsWith("Couldn’t connect") && !statusText.contains("timed out")
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(Modifier.size(7.dp).background(if (connected) palette.primary else palette.outline, CircleShape))
                        Text(if (connected) "Connected" else if (data.deviceName != null) "Paired" else "Disconnected",
                            style = DisplayTokens.small, color = if (connected) palette.onBackground else palette.onSurfaceVariant)
                    }
                }
            }
            if (statusText == "Settings read from the earbuds.") {
                Spacer(Modifier.size(1.dp).semantics {
                    contentDescription = statusText
                    liveRegion = LiveRegionMode.Polite
                })
            }
            if (statusText.isNotBlank() && statusText != "Settings read from the earbuds.") {
                Text(
                    if (data.eqPresets.any {
                        it.index == data.equalizerIndex && statusText == "Verified on the earbuds: ${it.label}."
                    }) "Applied to earbuds" else statusText,
                    color = palette.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().then(if (section == Section.EQ) Modifier.imePadding() else Modifier)) {
                val gutter = if (maxWidth < 370.dp) 18.dp else 24.dp
                pages.SaveableStateProvider(section.name) {
                    val page = Modifier.align(Alignment.TopCenter).widthIn(max = 560.dp).fillMaxWidth()
                    if (section == Section.HOME || section == Section.EQ) {
                        val minimum = (if (section == Section.EQ) 370.dp else 468.dp) * LocalDensity.current.fontScale.coerceAtLeast(1f)
                        val height = maxOf(maxHeight, minimum)
                        val sizing = if (height > maxHeight) page.verticalScroll(scrollPositions[0]) else page
                        Column(sizing.height(height).padding(horizontal = DisplayTokens.gutter).padding(bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(if (height < 570.dp) 8.dp else 20.dp)) {
                            if (section == Section.EQ) Sound(data) else {
                                Home(data, customExpanded) { customExpanded = it }
                                SoundLinks(data)
                            }
                        }
                    } else {
                        Column(page.imePadding().verticalScroll(scrollPositions[section.ordinal])
                            .padding(start = gutter, end = gutter, bottom = 36.dp)) {
                            if (section == Section.GESTURES) Gestures(data, side) { side = it }
                            else Device(data)
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { HomeTabs(section, navigate) }
            }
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
    private fun ColumnScope.Home(
        data: ScreenState, customExpanded: Boolean, changeCustom: (Boolean) -> Unit,
    ) {
        val reported = data.batteries.noise
        val paired = data.deviceName != null
        val active = when (reported?.mode) {
            NoiseMode.NORMAL -> 0
            NoiseMode.TRANSPARENCY -> 1
            NoiseMode.ANC -> if (reported == NoiseSetting.ADAPTIVE.state) 2 else 3
            null -> -1
        }
        if (paired) {
            EarbudOverview(data, Modifier.weight(.82f))
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().panel().padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("Connect earbuds", style = DisplayTokens.heading)
                Text(data.connectionHint, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = DisplayTokens.small, modifier = Modifier.padding(vertical = 6.dp))
                if (data.requestPermission != null) PrimaryAction("Allow Nearby devices", action = data.requestPermission)
                else if (data.enableBluetooth != null) PrimaryAction("Turn on Bluetooth", action = data.enableBluetooth)
                else PrimaryAction("Open Device") { navigate(Section.DEVICE) }
            }
        }
        val fixed = data.lastAncSetting?.takeIf { it != NoiseSetting.ADAPTIVE } ?: NoiseSetting.INDOOR
        val options = listOf(NoiseSetting.NORMAL, NoiseSetting.TRANSPARENCY, NoiseSetting.ADAPTIVE, fixed)
        Column(Modifier.fillMaxWidth().panel().padding(vertical = if (LocalConfiguration.current.screenHeightDp < 720) 0.dp else 9.dp)) {
            HomeHeading("Noise control") {
                if (reported?.mode == NoiseMode.ANC) AncProfiles(data, customExpanded, changeCustom)
            }
            NoiseControl(active, options.map { !data.busy && it in data.noiseSettings }) { index ->
                changeCustom(false)
                if (index != active) setNoise(options[index])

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
        val profileName = names.getOrNull(chosen) ?: "Choose"
        OptionLink(profileName, "ANC profile · $profileName", !data.busy) {
            choices("ANC profile", names, chosen) { index ->
                changeCustom(index == profiles.size)
                if (index < profiles.size) setNoise(profiles[index])
            }
        }
        if (customExpanded && levels.isNotEmpty()) StudioDialog("Custom ANC", dismiss = { changeCustom(false) }) {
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
                changeCustom(false)
            }
        }
    }

    @Composable
    private fun SoundLinks(data: ScreenState) {
        var playback by rememberSaveable { mutableStateOf(false) }
        val preset = data.eqPresets.firstOrNull { it.index == data.equalizerIndex }
        Column(Modifier.fillMaxWidth().panel()) {
            SoundLink("Equalizer", "eq", preset?.label) { navigate(Section.EQ) }
            if (data.deviceName != null) {
                HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = DisplayTokens.stroke,
                    color = MaterialTheme.colorScheme.outlineVariant)
                SoundLink("Playback", "wave", data.spatialMode?.label) { playback = true }
            }
        }
        if (playback) StudioDialog("Playback", dismiss = { playback = false }) {
            Playback(data, !data.busy && data.deviceName != null)
            QuietAction("Done") { playback = false }
        }
    }

    @Composable
    private fun SoundLink(title: String, icon: String, value: String?, action: () -> Unit) {
        val colors = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(role = Role.Button, onClick = action)
            .padding(horizontal = 17.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Mark(icon, Modifier.size(21.dp), colors.primary)
            Text(title, fontFamily = DisplayTokens.display, fontSize = 20.sp, lineHeight = 24.sp)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (value != null) Text(value, style = DisplayTokens.small, color = colors.onSurfaceVariant,
                    maxLines = 2, textAlign = TextAlign.End)
            }
            Mark("chevron", Modifier.size(16.dp), colors.onSurfaceVariant)
        }
    }

    @Composable
    private fun ColumnScope.Sound(data: ScreenState) {
        val ready = data.deviceName != null && !data.busy
        val preset = data.eqPresets.firstOrNull { it.index == data.equalizerIndex }
        Column(Modifier.fillMaxWidth().weight(1f).panel().padding(vertical = 10.dp)) {
            HomeHeading("Equalizer") {
                if (data.deviceName != null) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        OptionLink(when (preset?.label) {
                            "Baseus Classic", "Deep Bass" -> "All presets"
                            else -> preset?.label ?: data.equalizerIndex?.let { "Preset $it" } ?: "Choose preset"
                        },
                            "Choose preset", ready && data.eqPresets.isNotEmpty()) {
                            choices("Equalizer preset", data.eqPresets.map { it.label }, data.eqPresets.indexOf(preset)) {
                                if (data.eqPresets[it] != preset) setEq(data.eqPresets[it])
                            }
                        }
                    }

                }
            }
            Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                EqWorkspace(eqLibrary, preset, data.eqPresets, ready, setEq, importEq, exportEq)
            }
        }

    }

    @Composable
    private fun Playback(data: ScreenState, ready: Boolean) {
        val spatialOptions = data.spatialModes.filter { data.ldac != true || it == SpatialMode.NORMAL }
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .clickable(enabled = ready && spatialOptions.isNotEmpty(), role = Role.Button) {
                choices("Spatial audio", spatialOptions.map { it.label }, spatialOptions.indexOf(data.spatialMode)) {
                    if (data.spatialMode != spatialOptions[it]) setSpatial(spatialOptions[it])
                }
            }, verticalAlignment = Alignment.CenterVertically) {
            Text("Spatial audio", Modifier.weight(1f), fontSize = 16.sp)
            Text(data.spatialMode?.label ?: "Unavailable", color = MaterialTheme.colorScheme.primary)
        }
        HorizontalDivider(thickness = DisplayTokens.stroke, color = MaterialTheme.colorScheme.outlineVariant)
        if (data.ldac == true) Caption("Turn off LDAC to select Music or Cinema.")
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
        Column(Modifier.fillMaxWidth().panel().padding(14.dp)) {
            GroupTitle("${ear.label} earbud")
            if (data.deviceName == null) {
                Caption("Choose your paired earbuds to read touch controls.")
                PrimaryAction("Open Device", Modifier.fillMaxWidth()) { navigate(Section.DEVICE) }
            } else if (data.gestureChoices.isEmpty()) {
                Caption("This model does not support gesture editing.")
            } else if (data.batteries.inCase(ear)) {
                Caption("In case. Take this earbud out to edit gestures.")
            } else if (data.assignments[ear] == null) {
                Caption(if (data.busy) "Waiting for the earbud to report its controls…"
                    else "No response from the ${ear.label.lowercase()} earbud. Wake both earbuds, close the Baseus app and retry.")
            } else for (gesture in listOf(Gesture.SINGLE_TAP, Gesture.DOUBLE_TAP, Gesture.TRIPLE_TAP, Gesture.HOLD)) {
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
            if (data.deviceName != null && data.gestureChoices.isNotEmpty() && !data.batteries.inCase(ear)) {
                QuietAction(if (data.assignments[ear] == null) "Retry gesture read" else "Refresh assignments",
                    enabled = !data.busy, action = readGestures)
            }
        }
        Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth().panel().padding(14.dp)) {
            GroupTitle("Call controls")
            SettingRow("Double-tap", "call", "Answer / End a call")
            SettingRow("Tap and hold", "hold", "Decline a call")
        }
    }

    @Composable
    private fun Device(data: ScreenState) {
        Heading("Device")
        Spacer(Modifier.height(17.dp))
        Column(Modifier.fillMaxWidth().panel().padding(14.dp)) {
            GroupTitle("Connection")
            Caption(data.connectionHint)
            data.requestPermission?.let { SettingRow("Allow Nearby devices", "device", action = it) }
            data.enableBluetooth?.let { SettingRow("Turn on Bluetooth", "device", action = it) }
            for ((label, connect) in data.pairedDevices) {
                SettingRow(label, if (label == "Refresh settings") "refresh" else "device",
                    enabled = !data.busy, action = connect)
            }
            if (data.deviceName == null) SettingRow("Refresh paired devices", "refresh",
                enabled = !data.busy, action = refreshDevices)
            if (data.showBluetoothSettings) SettingRow("Android Bluetooth settings", "device",
                enabled = !data.busy, action = openBluetooth)
        }
        if (data.deviceName != null) {
            Spacer(Modifier.height(17.dp))
            Column(Modifier.fillMaxWidth().panel().padding(14.dp)) {
                GroupTitle("About earbuds")
                data.deviceModel?.let { SettingRow("Model", "device", it) }
                val firmware = data.firmware
                val value = when {
                    firmware == null -> "Unavailable"
                    firmware.left == firmware.right -> firmware.left
                    else -> "Left ${firmware.left} / Right ${firmware.right}"
                }
                SettingRow("Firmware · $value", "info", "Check firmware", enabled = !data.busy, action = checkFirmware)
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
        }
        Spacer(Modifier.height(17.dp))
        Column(Modifier.fillMaxWidth().panel().padding(14.dp)) {
            GroupTitle("App")
            SettingRow("Connection diagnostics", "info") {
                val report = diagnostics()
                confirm("Connection diagnostics", report, "Copy report") {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("LibreBuds diagnostics", report))
                    if (android.os.Build.VERSION.SDK_INT < 33) {
                        android.widget.Toast.makeText(context, "Report copied", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            SettingRow("Appearance", "theme", "Dark")
        }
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
