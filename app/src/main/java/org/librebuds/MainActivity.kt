package org.librebuds

import androidx.activity.ComponentActivity
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowInsets
import java.io.IOException
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    // Only fixed operation names and app-generated results. Never record a device
    // address, user alias, raw exception, packet, or imported file.
    private val recentEvents = ArrayDeque<String>()
    private val sessionStart = android.os.SystemClock.elapsedRealtime()
    private fun record(event: String) {
        if (recentEvents.size == 12) recentEvents.removeFirst()
        val seconds = (android.os.SystemClock.elapsedRealtime() - sessionStart) / 1000
        recentEvents.addLast("+${seconds}s  $event")
    }

    private fun diagnostics(): String = buildString {
        val state = backend.availability()
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        appendLine("LibreBuds $version · Android API ${Build.VERSION.SDK_INT}")
        appendLine("Nearby devices: " + if (state.needsPermission) "not allowed" else "available")
        appendLine("Bluetooth: " + when {
            state.needsPermission -> "unknown"
            state.enabled -> "on"
            else -> "off"
        })
        appendLine("Model: ${selected?.profile?.displayName ?: "none selected"}")
        appendLine("Firmware: ${firmware?.let { "${it.left} / ${it.right}" } ?: "unknown"}")
        appendLine("Reporting sides: ${snapshot.reportingSides.joinToString { it.label }.ifEmpty { "none" }}")
        appendLine("Recent events")
        append(recentEvents.joinToString("\n").ifEmpty { "No connection attempts yet." })
    }

    private var connection: DeviceLink? = null
    private var timeout: Runnable? = null
    private var detailTimeout: Runnable? = null
    private var started = false
    private var discovery = 0
    private var pendingAudio: String? = null
    private var promptedBluetooth = false
    private val enableBluetooth = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { if (started) restoreAndSync() }
    private fun requestBluetooth() {
        promptedBluetooth = true
        try {
            enableBluetooth.launch(android.content.Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } catch (_: android.content.ActivityNotFoundException) {
            backend.openSystemSettings()
        } catch (_: SecurityException) {
            renderDevices()
        }
    }
    private var selected: DeviceTarget? = null
    private var snapshot = EarbudSettings()
    private var lastAncSetting: NoiseSetting? = null
    private var equalizerIndex: Int? = null
    private var spatialMode: SpatialMode? = null
    private var ldacEnabled: Boolean? = null
    private var lowLatency: Boolean? = null
    private var firmware: FirmwareVersions? = null
    private val gestureAssignments = mutableMapOf<Earbud, Map<Gesture, Int>>()

    private data class LdacVerification(val requested: Boolean, val acknowledged: Boolean)
    private var pendingGestureRead = false
    private var syncOnResume = true
    private val preferences by lazy { getPreferences(MODE_PRIVATE) }

    private val backend by lazy { createBackend(this) }
    private lateinit var screen: SettingsScreen
    private val back = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            section = Section.HOME
            scheduleProbe()
            renderDevices()
        }
    }
    private var section = Section.HOME
        set(value) {
            field = value
            back.isEnabled = value != Section.HOME
        }
    private val library by lazy { CustomEqLibrary(preferences) }
    private var observer: java.io.Closeable? = null
    private var documentOpen = false
    private var exportText: String? = null
    private val exporter = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        documentOpen = false
        val content = exportText
        exportText = null
        if (uri != null && content != null) thread(name = "eq-export") {
            val success = runCatching {
                contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(content) }
            }.isSuccess
            runOnUiThread { library.exportStatus = if (success) "Wavelet file saved" else "Couldn’t save file" }
        }
    }
    private val picker = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        documentOpen = false
        if (uri != null) thread(name = "eq-import") {
            val result = runCatching {
                contentResolver.openInputStream(uri)!!.bufferedReader().use { reader ->
                    val buffer = CharArray(524289)
                    var count = 0
                    while (count < buffer.size) {
                        val n = reader.read(buffer, count, buffer.size - count)
                        if (n < 0) break
                        count += n
                    }
                    require(count < buffer.size)
                    importCurve(String(buffer, 0, count))
                }
            }
            runOnUiThread { library.pending = result }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        section = Section.entries.getOrNull(savedInstanceState?.getInt("section") ?: 0) ?: Section.HOME
        promptedBluetooth = savedInstanceState?.getBoolean("promptedBluetooth") ?: false
        exportText = savedInstanceState?.getString("exportText")
        onBackPressedDispatcher.addCallback(this, back)
        screen = SettingsScreen(
            this,
            navigate = {
                section = it
                if (it == Section.HOME) scheduleProbe() else stopProbe()
                pendingGestureRead = it == Section.GESTURES
                renderDevices()
                readMissingGestures()
            },
            setNoise = { value -> selected?.let { runOperation(it, setting = value) } },
            setEq = { value -> selected?.let { runOperation(it, preset = value) } },
            setSpatial = { value -> selected?.let { runOperation(it, spatial = value) } },
            setLdac = { value -> selected?.let { runOperation(it, ldac = value) } },
            setLowLatency = { value ->
                selected?.let { runOperation(it, latency = value) }
            },
            rename = ::renameAlias,
            eqLibrary = library,
            exportEq = { name, curve ->
                exportText = graphicEq(curve)
                library.exportStatus = ""
                documentOpen = true
                exporter.launch(name.ifBlank { "LibreBuds" } + ".txt")
            },
            importEq = {
                documentOpen = true
                picker.launch(arrayOf("*/*"))
            },
            checkFirmware = { selected?.let { runOperation(it, firmwareOnly = true) } },
            readGestures = { selected?.let { runOperation(it, readGestures = true) } },
            refreshDevices = ::restoreAndSync,
            clearSelection = {
                discovery++
                pendingAudio = null
                stopProbe()
                selected = null
                firmware = null
                snapshot = EarbudSettings()
                recentEvents.clear()
                preferences.edit().remove("selected_earbuds").apply()
                lastAncSetting = null
                gestureAssignments.clear()
                screen.statusText = ""
                renderDevices()
            },
            openBluetooth = backend::openSystemSettings,
            diagnostics = ::diagnostics,
            cancel = {
                pendingGestureRead = false
                pendingAudio = null
                cancelConnection()
                record("Canceled")
                screen.statusText = "Canceled. Refresh to check the settings on the earbuds."
                renderDevices()
            },
        )
        screen.setOnApplyWindowInsetsListener { view, insets ->
            val edges = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            } else {
                @Suppress("DEPRECATION")
                android.graphics.Insets.of(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            view.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            insets
        }
        setContentView(screen)
        if (!preferences.getBoolean("nearby_prompted", false) && backend.availability().needsPermission) {
            preferences.edit().putBoolean("nearby_prompted", true).apply()
            backend.requestPermission()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("promptedBluetooth", promptedBluetooth)
        outState.putString("exportText", exportText)
        outState.putInt("section", section.ordinal)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        if (syncOnResume) {
            syncOnResume = false
            restoreAndSync()
        } else if (connection == null) {
            renderDevices()
        }
    }

    override fun onStart() {
        super.onStart()
        started = true
        observer = backend.observeConnections { id ->
            if (started && !documentOpen && backend.availability().targets.any { it.id == id }) {
                record("Audio connected")
                pendingAudio = id
                drainReconnect()
            }
        }
    }

    private fun drainReconnect() {
        val id = pendingAudio ?: return
        if (connection != null || !started || documentOpen) return
        pendingAudio = null
        val target = backend.availability().targets.firstOrNull { it.id == id } ?: return
        selectAndRead(target)
    }

    private fun selectAndRead(target: DeviceTarget) {
        discovery++
        preferences.edit().putString("selected_earbuds", target.id).apply()
        pendingGestureRead = section == Section.GESTURES
        runOperation(target)
    }

    override fun onStop() {
        started = false
        discovery++
        pendingAudio = null
        stopProbe()
        observer?.close()
        observer = null
        // The system file picker pauses this activity. Keep a completed session intact.
        syncOnResume = !documentOpen || connection != null
        pendingGestureRead = false
        if (syncOnResume) gestureAssignments.clear()
        cancelConnection()
        super.onStop()
    }

    @Deprecated("Uses the platform permission callback")
    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<String>, grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1) restoreAndSync()
    }

    private fun restoreAndSync() {
        if (!started || connection != null || documentOpen) return
        val state = backend.availability()
        if (state.needsPermission || !state.enabled) {
            renderDevices()
            if (!state.needsPermission && !promptedBluetooth && backend.supportsSystemSettings) requestBluetooth()
            return
        }
        renderDevices()
        val ticket = ++discovery
        val remembered = preferences.getString("selected_earbuds", null)
        fun found(ids: Set<String>) {
            if (ticket != discovery || !started || documentOpen || connection != null) return
            discovery++
            val targets = backend.availability().targets
            val connected = targets.filter { it.id in ids }
            val match = connected.firstOrNull { it.id == remembered } ?: connected.singleOrNull()
                ?: targets.firstOrNull { connected.isEmpty() && it.id == remembered }
            if (match != null) selectAndRead(match)
        }
        backend.findConnected(::found)
        // Some Android stacks never deliver a profile proxy when Bluetooth is turning on.
        if (ticket == discovery) handler.postDelayed({ found(emptySet()) }, 1500)
    }

    // A dock/undock need not trigger A2DP. Only sample while the dashboard is
    // visible. User commands always preempt this read-only session.
    private var probe: DeviceLink? = null
    private val poll = Runnable { pollBattery() }
    private val probeTimeout = Runnable { record("Battery refresh timed out"); stopProbe(); scheduleProbe() }
    private fun stopProbe() {
        handler.removeCallbacks(poll)
        handler.removeCallbacks(probeTimeout)
        val old = probe
        probe = null
        try { old?.close() } catch (_: IOException) {}
    }

    private fun scheduleProbe() {
        handler.removeCallbacks(poll)
        if (started && selected != null && connection == null && snapshot.noise != null &&
            section == Section.HOME && !documentOpen) handler.postDelayed(poll, 10_000)
    }

    private fun pollBattery() {
        val target = selected ?: return
        if (!started || connection != null || documentOpen || section != Section.HOME) return
        val link = try { backend.open(target) } catch (_: IOException) { return } catch (_: SecurityException) { return }
        probe = link
        handler.postDelayed(probeTimeout, 3500)
        thread(name = "librebuds-battery") {
            val readings = try {
                link.connect()
                link.protocol(target.profile).readSettings {}
            } catch (_: IOException) { null } catch (_: SecurityException) { null }
            handler.post {
                if (probe !== link) return@post
                stopProbe()
                if (readings == null) record("Battery refresh failed")
                if (readings != null) {
                    gestureAssignments.keys.retainAll(readings.reportingSides.toSet())
                    displaySettings(readings)
                    renderDevices()
                }
                scheduleProbe()
            }
        }
    }

    private fun renameAlias() {
        val (device, profile) = selected ?: return
        val key = "alias_${device}"
        screen.editName(preferences.getString(key, "").orEmpty(), profile.displayName) { value ->
            val alias = value.trim().take(40)
            preferences.edit().apply {
                if (alias.isEmpty()) remove(key) else putString(key, alias)
            }.apply()
            renderDevices()
        }
    }

    private fun renderDevices() {
        val (needsPermission, enabled, matches) = backend.availability()
        val active = selected?.takeIf { it in matches }?.profile
        val hint = when {
            needsPermission -> "Allow Nearby devices to use Bluetooth."
            !enabled -> "Bluetooth is off."
            matches.isEmpty() -> "Pair your earbuds in Android Bluetooth settings."
            active == null -> "Choose paired earbuds in Device."
            connection != null -> "Bluetooth session in progress."
            else -> "Paired · Connects when reading or changing settings"
        }
        val counts = matches.groupingBy { it.profile }.eachCount()
        val listed = mutableMapOf<DeviceProfile, Int>()
        val pairedDevices = matches.map { target ->
            val profile = target.profile
            val index = listed.getOrDefault(profile, 0) + 1
            listed[profile] = index
            val label = when {
                selected == target -> "Refresh settings"
                counts.getValue(profile) > 1 -> "${profile.displayName} ($index)"
                else -> profile.displayName
            }
            label to {
                pendingAudio = null
                section = Section.HOME
                screen.revealBatteries()
                selectAndRead(target)
            }
        }
        val permission = if (needsPermission) backend::requestPermission else null
        screen.render(section, ScreenState(
            deviceName = active?.let { profile ->
                val device = selected?.id
                if (device == null) profile.displayName
                else preferences.getString("alias_${device}", profile.displayName)
            },
            deviceModel = active?.displayName,
            firmware = firmware.takeIf { active != null },
            supportsDeviceDetails = active?.supportsDeviceDetails == true,
            lowLatency = lowLatency.takeIf { active != null },
            connectionHint = hint,
            pairedDevices = pairedDevices,
            requestPermission = permission,
            enableBluetooth = if (!needsPermission && !enabled && backend.supportsSystemSettings) ::requestBluetooth else null,
            showBluetoothSettings = backend.supportsSystemSettings,
            busy = connection != null,
            batteries = if (active != null) snapshot else EarbudSettings(),
            noiseSettings = active?.noiseSettings.orEmpty(),
            lastAncSetting = lastAncSetting,
            eqPresets = active?.eqPresets.orEmpty(),
            equalizerIndex = equalizerIndex.takeIf { active != null },
            spatialModes = active?.spatialModes.orEmpty(),
            spatialMode = spatialMode.takeIf { active != null },
            ldac = ldacEnabled.takeIf { active != null },
            gestureChoices = active?.gestureChoices.orEmpty(),
            assignments = if (active != null) gestureAssignments.toMap() else emptyMap(),
        )) { value ->
            selected?.let { runOperation(it, gesture = value) }
        }
    }

    private fun runOperation(
        target: DeviceTarget, setting: NoiseSetting? = null,
        preset: EqPreset? = null, spatial: SpatialMode? = null,
        ldac: Boolean? = null, verifyLdac: LdacVerification? = null,
        readGestures: Boolean = false, gesture: GestureSelection? = null,
        firmwareOnly: Boolean = false, retryRead: Boolean = true, latency: Boolean? = null, allowDisableSpatial: Boolean = false,
    ) {
        discovery++
        stopProbe()
        cancelConnection()
        record(when {
            firmwareOnly -> "Check firmware"
            readGestures -> "Read gestures"
            gesture != null -> "Set gesture"
            setting != null -> "Set noise mode"
            preset != null -> "Set EQ preset"
            spatial != null -> "Set spatial audio"
            ldac != null || verifyLdac != null -> "LDAC"
            latency != null -> "Set latency"
            else -> "Read settings"
        })
        val profile = target.profile
        val link = try {
            backend.open(target)
        } catch (_: IOException) {
            record("Socket open failed")
            screen.statusText = "Couldn’t open a Bluetooth connection."
            return
        } catch (_: SecurityException) {
            renderDevices()
            return
        }
        if (selected != target) {
            lastAncSetting = null
            firmware = null
        }
        val isSettingsSync = !firmwareOnly && setting == null && preset == null && spatial == null && ldac == null &&
            verifyLdac == null && gesture == null && latency == null
        if (selected != target || (isSettingsSync && !readGestures)) gestureAssignments.clear()
        gesture?.let { gestureAssignments.remove(it.slot.earbud) }
        selected = target
        val changeLabel = setting?.label ?: preset?.label ?: spatial?.let { "Spatial audio · ${it.label}" }
            ?: gesture?.let { "gesture · ${it.action.label}" }
            ?: latency?.let { "Low Latency Mode" }
            ?: if (ldac != null || verifyLdac != null) "LDAC" else null
        if (isSettingsSync && !readGestures) equalizerIndex = null
        if ((isSettingsSync && !readGestures) || latency != null || ldac != null) lowLatency = null
        if ((isSettingsSync && !readGestures) || spatial != null || ldac != null) {
            spatialMode = null
            ldacEnabled = null
        }
        displaySettings(when {
            ldac != null -> snapshot.copy(noise = null)
            changeLabel != null || readGestures || firmwareOnly -> snapshot
            else -> EarbudSettings()
        })
        connection = link
        screen.statusText = if (firmwareOnly) "Checking firmware…"
            else if (readGestures) "Reading gesture assignments…"
            else if (changeLabel == null) "Connecting and reading earbud settings…"
            else "Applying and verifying $changeLabel…"
        renderDevices()
        val deadline = Runnable {
            val message = if (firmwareOnly) "Firmware check timed out. Other controls are available."
            else if (changeLabel == null) {
                "Read timed out. Make sure the earbuds are awake and nearby."
            } else {
                "The change could not be verified. Refresh to check the setting on the earbuds."
            }
            finishCheck(link, message)
        }
        timeout = deadline
        handler.postDelayed(deadline, if (readGestures || firmwareOnly) 5_000 else 12_000)
        val reporting = snapshot.reportingSides
        thread(name = "librebuds-rfcomm") {
            var connected = false
            val message = try {
                link.connect()
                connected = true
                val protocol = link.protocol(profile)
                if (firmwareOnly) {
                    val versions = protocol.readFirmware()
                    handler.post { if (connection === link) firmware = versions }
                    "Firmware checked."
                } else if (latency != null) {
                    val result = protocol.setLowLatency(latency)
                    handler.post {
                        if (connection === link) lowLatency = result.reported
                    }
                    when {
                        result.outcome == LowLatencyOutcome.BLOCKED_BY_LDAC ->
                            "Turn off LDAC before enabling Low Latency Mode."
                        result.outcome == LowLatencyOutcome.REJECTED ->
                            "The earbuds rejected the Low Latency Mode change."
                        result.reported != latency ->
                            "The earbuds reported a different Low Latency Mode setting."
                        else -> if (latency) "Low Latency Mode is on." else "Low Latency Mode is off."
                    }
                } else if (gesture != null) {
                    val result = protocol.setGesture(gesture)
                    handler.post {
                        if (connection === link) {
                            gestureAssignments[gesture.slot.earbud] = result.assignments
                        }
                    }
                    when {
                        !result.acknowledged -> "The earbuds rejected the gesture change."
                        result.assignments[gesture.slot.gesture] != gesture.action.id ->
                            "The earbuds reported a different gesture assignment."
                        else -> "Verified gesture: ${gesture.action.label}."
                    }
                } else if (readGestures) {
                    val sides = reporting.ifEmpty { Earbud.entries.toList() }
                    for (side in sides) readSide(link, protocol, side)
                    if (sides.size == 2) "Gesture assignments read from both earbuds."
                    else "Gesture assignments read from the ${sides.first().label.lowercase()} earbud."
                } else if (ldac != null) {
                    val acknowledged = protocol.requestLdac(ldac)
                    try {
                        link.close()
                    } catch (_: IOException) {
                        // The earbuds may already have closed the link.
                    }
                    handler.post {
                        if (connection === link) {
                            screen.statusText = "Reconnecting to verify LDAC…"
                            handler.postDelayed({
                                if (connection === link) {
                                    runOperation(target,
                                        verifyLdac = LdacVerification(ldac, acknowledged))
                                }
                            }, 1_500)
                        }
                    }
                    return@thread
                } else if (verifyLdac != null) {
                    val reported = protocol.readLdac()
                    handler.post {
                        if (connection === link) {
                            ldacEnabled = reported
                        }
                    }
                    val verification = when {
                        !verifyLdac.acknowledged -> "The earbuds rejected the LDAC change."
                        reported != verifyLdac.requested -> "The earbuds reported a different LDAC setting."
                        else -> if (reported) "Verified LDAC on." else "Verified LDAC off."
                    }
                    try {
                        syncSettings(link, profile, protocol)
                        verification
                    } catch (_: IOException) {
                        "$verification Some settings could not be refreshed."
                    }
                } else if (spatial != null) {
                    val result = protocol.setSpatial(spatial)
                    handler.post {
                        if (connection === link) {
                            spatialMode = result.reported
                            ldacEnabled = result.ldacEnabled
                        }
                    }
                    if (result.outcome != SpatialOutcome.BLOCKED_BY_LDAC && profile.eqPresets.isNotEmpty()) {
                        handler.post { if (connection === link) equalizerIndex = null }
                        val reportedEq = protocol.readEqualizer()
                        handler.post { if (connection === link) equalizerIndex = reportedEq }
                    }
                    when {
                        result.outcome == SpatialOutcome.BLOCKED_BY_LDAC ->
                            "Turn off LDAC to select Music or Cinema."
                        result.outcome == SpatialOutcome.REJECTED ->
                            "The earbuds rejected the spatial audio change."
                        result.reported != spatial -> "The earbuds reported a different spatial audio mode."
                        else -> "Verified spatial audio: ${spatial.label}."
                    }
                } else if (preset != null) {
                    when (val result = protocol.applyEqualizer(preset, allowDisableSpatial)) {
                        is EqApplication.ConfirmationRequired -> {
                            handler.post {
                                if (connection === link) {
                                    spatialMode = result.spatial
                                    finishCheck(link, "")
                                    screen.confirm("Spatial audio is on",
                                        "Turn off spatial audio to apply ${preset.label}?", "Turn off and apply") {
                                        runOperation(target, preset = preset, allowDisableSpatial = true)
                                    }
                                }
                            }
                            return@thread
                        }
                        is EqApplication.SpatialChangeFailed -> {
                            handler.post { if (connection === link) spatialMode = result.spatial }
                            "Couldn’t verify that spatial audio was off. EQ was not applied."
                        }
                        is EqApplication.Applied -> {
                            handler.post {
                                if (connection === link) {
                                    equalizerIndex = result.change.reportedIndex
                                    spatialMode = result.spatial
                                }
                            }
                            when {
                                !result.change.accepted -> "The earbuds rejected the EQ change."
                                result.change.reportedIndex != preset.index ->
                                    "The earbuds reported a different EQ preset."
                                else -> "Verified on the earbuds: ${preset.label}."
                            }
                        }
                    }
                } else if (setting == null) {
                    syncSettings(link, profile, protocol, boundDetails = true)
                    "Settings read from the earbuds."
                } else {
                    val result = protocol.setNoise(setting)
                    handler.post {
                        if (connection === link) displaySettings(snapshot.copy(noise = result.reported))
                    }
                    when {
                        !result.accepted -> "The earbuds rejected the change. Current setting shown below."
                        result.reported != setting.state ->
                            "The earbuds reported a different setting. Current setting shown below."
                        else -> "Verified on the earbuds: ${setting.label}."
                    }
                }
            } catch (_: IOException) {
                if (!connected && isSettingsSync && retryRead) {
                    handler.post {
                        if (connection === link) {
                            record("Connection failed, retrying")
                            screen.statusText = "Retrying the Bluetooth connection…"
                            handler.postDelayed({
                                if (connection === link) {
                                    runOperation(target, readGestures = readGestures, retryRead = false)
                                }
                            }, 750)
                        }
                    }
                    return@thread
                }
                if (changeLabel == null) {
                    if (connected) "Some settings could not be read. Refresh to try again."
                    else "Couldn’t connect. Close the Baseus app and try again."
                } else {
                    "The change could not be verified. Refresh to check the setting on the earbuds."
                }
            } catch (_: SecurityException) {
                "Bluetooth permission was unavailable."
            }
            handler.post { finishCheck(link, message) }
        }
    }

    private fun syncSettings(
        link: DeviceLink, profile: DeviceProfile, protocol: DeviceProtocol, boundDetails: Boolean = false,
    ) {
        // Keep the overall deadline. Once noise is known, a silent optional query
        // should not lock every control for the remainder of the session.
        fun progress(next: String, update: () -> Unit = {}) {
            handler.post {
                if (connection !== link) return@post
                update()
                if (boundDetails) {
                    detailTimeout?.let(handler::removeCallbacks)
                    val deadline = Runnable {
                        finishCheck(link, "$next did not respond. Earlier readings are shown.")
                    }
                    detailTimeout = deadline
                    handler.postDelayed(deadline, 2_500)
                }
                renderDevices()
            }
        }
        val readings = protocol.readSettings { settings ->
            if (settings.noise != null) progress("Startup") { displaySettings(settings) }
            else handler.post { if (connection === link) { displaySettings(settings); renderDevices() } }
        }
        if (profile.eqPresets.isNotEmpty()) {
            progress("Equalizer")
            val index = protocol.readEqualizer()
            progress("Spatial audio") { equalizerIndex = index }
        }
        if (profile.spatialModes.isNotEmpty()) {
            val spatial = protocol.readSpatial()
            progress("LDAC") { spatialMode = spatial }
            val ldac = protocol.readLdac()
            progress("Low latency") { ldacEnabled = ldac }
        }
        if (profile.supportsDeviceDetails) {
            val latency = protocol.readLowLatency()
            val versions = protocol.startupFirmware
            progress("Gestures") {
                lowLatency = latency
                if (versions != null) firmware = versions
            }
        }
        if (profile.gestureChoices.isNotEmpty()) {
            // Prioritize the reporting side. Missing sides remain available for a manual retry.
            val sides = readings.reportingSides
            for (ear in sides) {
                progress("${ear.label} earbud gestures")
                readSide(link, protocol, ear)
            }
        }
    }

    private fun readSide(link: DeviceLink, protocol: DeviceProtocol, earbud: Earbud) {
        val assignments = protocol.readGestures(earbud)
        handler.post {
            if (connection === link) {
                gestureAssignments[earbud] = assignments
                renderDevices()
            }
        }
    }

    private fun displaySettings(settings: EarbudSettings) {
        snapshot = settings
        if (settings.noise?.mode == NoiseMode.ANC) {
            selected?.profile?.noiseSettings?.firstOrNull { it.state == settings.noise }?.let {
                lastAncSetting = it
            }
        }
    }

    private fun finishCheck(link: DeviceLink, message: String) {
        if (connection !== link) return
        cancelConnection()
        renderDevices()
        record(message.ifEmpty { "Waiting for confirmation" })
        screen.statusText = message
        drainReconnect()
        readMissingGestures()
        scheduleProbe()
    }

    // One dedicated read if the longer settings session ended before both sides replied.
    private fun readMissingGestures() {
        if (!pendingGestureRead || connection != null) return
        pendingGestureRead = false
        val target = selected ?: return
        val missing = snapshot.reportingSides.ifEmpty { Earbud.entries.toList() }.any { it !in gestureAssignments }
        if (section == Section.GESTURES && target.profile.gestureChoices.isNotEmpty() &&
            missing && target in backend.availability().targets) {
            runOperation(target, readGestures = true)
        }
    }

    private fun cancelConnection() {
        detailTimeout?.let(handler::removeCallbacks)
        detailTimeout = null
        timeout?.let(handler::removeCallbacks)
        timeout = null
        val link = connection
        connection = null
        try {
            link?.close()
        } catch (_: IOException) {
            // The socket may already have been closed by the system.
        }
    }

}
