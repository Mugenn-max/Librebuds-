package org.librebuds

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowInsets
import android.provider.Settings
import java.io.IOException
import java.security.MessageDigest
import kotlin.concurrent.thread

@SuppressLint("MissingPermission") // renderDevices checks the runtime permission before Bluetooth access.
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var connection: RfcommConnection? = null
    private var timeout: Runnable? = null
    private var selected: Pair<BluetoothDevice, DeviceProfile>? = null
    private var snapshot = EarbudSettings()
    private var lastAncSetting: NoiseSetting? = null
    private var equalizerIndex: Int? = null
    private var spatialMode: SpatialMode? = null
    private var ldacEnabled: Boolean? = null
    private var lowLatency: Boolean? = null
    private var firmware: FirmwareVersions? = null
    private val gestureAssignments = mutableMapOf<Earbud, Map<Gesture, Int>>()

    private data class LdacVerification(val requested: Boolean, val acknowledged: Boolean)
    private var syncOnResume = true
    private val preferences by lazy { getPreferences(MODE_PRIVATE) }

    private data class PairedDevices(
        val needsPermission: Boolean,
        val bluetoothEnabled: Boolean,
        val matches: List<Pair<BluetoothDevice, DeviceProfile>>,
    )
    private lateinit var screen: SettingsScreen
    private var section = Section.HOME
    private val status get() = screen.status

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        section = Section.entries.getOrNull(savedInstanceState?.getInt("section") ?: 0) ?: Section.HOME
        screen = SettingsScreen(
            this,
            navigate = { section = it; renderDevices() },
            setNoise = { value -> selected?.let { (device, profile) -> runOperation(device, profile, setting = value) } },
            setEq = { value -> selected?.let { (device, profile) -> runOperation(device, profile, preset = value) } },
            setSpatial = { value -> selected?.let { (device, profile) -> runOperation(device, profile, spatial = value) } },
            setLdac = { value -> selected?.let { (device, profile) -> runOperation(device, profile, ldac = value) } },
            setLowLatency = { value ->
                selected?.let { (device, profile) -> runOperation(device, profile, latency = value) }
            },
            rename = ::renameAlias,
            openCustomEq = { CustomEqLibrary(this, preferences).open() },
            readGestures = { selected?.let { (device, profile) -> runOperation(device, profile, readGestures = true) } },
            refreshDevices = ::restoreAndSync,
            clearSelection = {
                selected = null
                preferences.edit().remove("selected_earbuds").apply()
                lastAncSetting = null
                gestureAssignments.clear()
                status.text = ""
                renderDevices()
            },
            openBluetooth = { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            cancel = {
                cancelConnection()
                status.text = "Canceled. Refresh to check the settings on the earbuds."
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
    }

    override fun onSaveInstanceState(outState: Bundle) {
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

    override fun onStop() {
        syncOnResume = true
        gestureAssignments.clear()
        cancelConnection()
        super.onStop()
    }

    @Deprecated("Uses the platform permission callback")
    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1) restoreAndSync()
    }

    private fun restoreAndSync() {
        if (connection != null) return
        val remembered = preferences.getString("selected_earbuds", null)
        val match = if (remembered == null) null else pairedDevices().matches.firstOrNull {
            deviceKey(it.first) == remembered
        }
        if (match == null) renderDevices() else runOperation(match.first, match.second)
    }

    private fun deviceKey(device: BluetoothDevice): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(device.address.toByteArray(Charsets.UTF_8))
        return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    }

    private fun renameAlias() {
        val (device, profile) = selected ?: return
        val key = "alias_${deviceKey(device)}"
        val name = android.widget.EditText(this).apply {
            setSingleLine()
            setText(preferences.getString(key, ""))
            hint = profile.displayName
        }
        AlertDialog.Builder(this)
            .setTitle("Rename in LibreBuds")
            .setMessage("This name is saved on this phone.")
            .setView(name)
            .setPositiveButton("Save") { _, _ ->
                val alias = name.text.toString().trim().take(40)
                preferences.edit().apply {
                    if (alias.isEmpty()) remove(key) else putString(key, alias)
                }.apply()
                renderDevices()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pairedDevices(): PairedDevices {
        val needsPermission = Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        val adapter = if (needsPermission) null else getSystemService(BluetoothManager::class.java)?.adapter
        val enabled = adapter?.isEnabled == true
        val matches = if (enabled) {
            adapter!!.bondedDevices.mapNotNull { device ->
                supportedProfiles.firstOrNull { it.matches(device.name) }?.let { device to it }
            }
        } else emptyList()
        return PairedDevices(needsPermission, enabled, matches)
    }

    private fun renderDevices() {
        val (needsPermission, enabled, matches) = pairedDevices()
        val active = selected?.takeIf { it in matches }?.second
        val hint = when {
            needsPermission -> "Allow Nearby devices to use Bluetooth."
            !enabled -> "Bluetooth is off."
            matches.isEmpty() -> "Pair your earbuds in Android Bluetooth settings."
            active == null -> "Choose paired earbuds in Device."
            connection != null -> "Bluetooth session in progress."
            else -> "Paired · Connects when reading or changing settings"
        }
        val counts = matches.groupingBy { it.second }.eachCount()
        val listed = mutableMapOf<DeviceProfile, Int>()
        val pairedDevices = matches.map { target ->
            val (device, profile) = target
            val index = listed.getOrDefault(profile, 0) + 1
            listed[profile] = index
            val label = when {
                selected == target -> "Refresh settings"
                counts.getValue(profile) > 1 -> "${profile.displayName} ($index)"
                else -> profile.displayName
            }
            label to {
                preferences.edit().putString("selected_earbuds", deviceKey(device)).apply()
                runOperation(device, profile)
            }
        }
        val permission = if (needsPermission) {
            { requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1) }
        } else null
        screen.render(section, ScreenState(
            deviceName = active?.let { profile ->
                val device = selected?.first
                if (device == null) profile.displayName
                else preferences.getString("alias_${deviceKey(device)}", profile.displayName)
            },
            deviceModel = active?.displayName,
            firmware = firmware.takeIf { active != null },
            supportsDeviceDetails = active?.supportsDeviceDetails == true,
            lowLatency = lowLatency.takeIf { active != null },
            connectionHint = hint,
            pairedDevices = pairedDevices,
            requestPermission = permission,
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
            assignments = if (active != null) gestureAssignments else emptyMap(),
        )) { value ->
            selected?.let { (device, profile) -> runOperation(device, profile, gesture = value) }
        }
    }

    private fun runOperation(
        device: BluetoothDevice, profile: DeviceProfile, setting: NoiseSetting? = null,
        preset: EqPreset? = null, spatial: SpatialMode? = null,
        ldac: Boolean? = null, verifyLdac: LdacVerification? = null,
        readGestures: Boolean = false, gesture: GestureSelection? = null,
        retryRead: Boolean = true, latency: Boolean? = null, allowDisableSpatial: Boolean = false,
    ) {
        cancelConnection()
        val link = try {
            when (val endpoint = profile.endpoint) {
                is Endpoint.Rfcomm -> RfcommConnection(device, endpoint)
            }
        } catch (_: IOException) {
            status.text = "Couldn’t open a Bluetooth connection."
            return
        } catch (_: SecurityException) {
            renderDevices()
            return
        }
        if (selected != (device to profile)) {
            lastAncSetting = null
            firmware = null
        }
        val isSettingsSync = setting == null && preset == null && spatial == null && ldac == null &&
            verifyLdac == null && gesture == null && latency == null
        if (selected != (device to profile) || isSettingsSync) gestureAssignments.clear()
        gesture?.let { gestureAssignments.remove(it.slot.earbud) }
        selected = device to profile
        val changeLabel = setting?.label ?: preset?.label ?: spatial?.let { "Spatial audio · ${it.label}" }
            ?: gesture?.let { "gesture · ${it.action.label}" }
            ?: latency?.let { "Low Latency Mode" }
            ?: if (ldac != null || verifyLdac != null) "LDAC" else null
        if (changeLabel == null && !readGestures) equalizerIndex = null
        if ((isSettingsSync && !readGestures) || latency != null || ldac != null) lowLatency = null
        if ((changeLabel == null && !readGestures) || spatial != null || ldac != null) {
            spatialMode = null
            ldacEnabled = null
        }
        displaySettings(when {
            setting != null || ldac != null -> snapshot.copy(noise = null)
            changeLabel != null || readGestures -> snapshot
            else -> EarbudSettings()
        })
        connection = link
        status.text = if (changeLabel == null) "Connecting and reading earbud settings…"
            else "Applying and verifying $changeLabel…"
        renderDevices()
        val deadline = Runnable {
            val message = if (changeLabel == null) {
                "Read timed out. Make sure the earbuds are awake and nearby."
            } else {
                "The change could not be verified. Refresh to check the setting on the earbuds."
            }
            finishCheck(link, message)
        }
        timeout = deadline
        handler.postDelayed(deadline, 12_000)
        thread(name = "librebuds-rfcomm") {
            var connected = false
            val message = try {
                link.connect()
                connected = true
                val protocol = link.protocol(profile)
                if (latency != null) {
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
                    syncGestures(link, protocol)
                    "Gesture assignments read from both earbuds."
                } else if (ldac != null) {
                    val acknowledged = protocol.requestLdac(ldac)
                    try {
                        link.close()
                    } catch (_: IOException) {
                        // The earbuds may already have closed the link.
                    }
                    handler.post {
                        if (connection === link) {
                            status.text = "Reconnecting to verify LDAC…"
                            handler.postDelayed({
                                if (connection === link) {
                                    runOperation(device, profile,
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
                                    AlertDialog.Builder(this)
                                        .setTitle("Spatial audio is on")
                                        .setMessage("Turn off spatial audio to apply ${preset.label}?")
                                        .setPositiveButton("Turn off and apply") { _, _ ->
                                            runOperation(device, profile, preset = preset,
                                                allowDisableSpatial = true)
                                        }
                                        .setNegativeButton("Cancel", null)
                                        .show()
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
                    syncSettings(link, profile, protocol)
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
                            status.text = "Retrying the Bluetooth connection…"
                            handler.postDelayed({
                                if (connection === link) {
                                    runOperation(device, profile, readGestures = readGestures, retryRead = false)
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

    private fun syncSettings(link: RfcommConnection, profile: DeviceProfile, protocol: DeviceProtocol) {
        protocol.readSettings { settings ->
            handler.post { if (connection === link) displaySettings(settings) }
        }
        if (profile.eqPresets.isNotEmpty()) {
            val index = protocol.readEqualizer()
            handler.post { if (connection === link) equalizerIndex = index }
        }
        if (profile.spatialModes.isNotEmpty()) {
            val spatial = protocol.readSpatial()
            handler.post { if (connection === link) spatialMode = spatial }
            val ldac = protocol.readLdac()
            handler.post { if (connection === link) ldacEnabled = ldac }
        }
        if (profile.supportsDeviceDetails) {
            val versions = protocol.readFirmware()
            handler.post { if (connection === link) firmware = versions }
            val latency = protocol.readLowLatency()
            handler.post { if (connection === link) lowLatency = latency }
        }
        if (profile.gestureChoices.isNotEmpty()) syncGestures(link, protocol)
    }

    private fun syncGestures(link: RfcommConnection, protocol: DeviceProtocol) {
        for (earbud in Earbud.entries) {
            val assignments = protocol.readGestures(earbud)
            handler.post {
                if (connection === link) gestureAssignments[earbud] = assignments
            }
        }
    }

    private fun displaySettings(settings: EarbudSettings) {
        snapshot = settings
        if (settings.noise?.mode == NoiseMode.ANC) {
            selected?.second?.noiseSettings?.firstOrNull { it.state == settings.noise }?.let {
                lastAncSetting = it
            }
        }
    }

    private fun finishCheck(link: RfcommConnection, message: String) {
        if (connection !== link) return
        cancelConnection()
        renderDevices()
        status.text = message
    }

    private fun cancelConnection() {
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
