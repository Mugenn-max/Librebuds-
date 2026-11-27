package org.librebuds

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.IOException
import kotlin.concurrent.thread

@SuppressLint("MissingPermission") // renderDevices checks the runtime permission before Bluetooth access.
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var connection: RfcommConnection? = null
    private var timeout: Runnable? = null
    private var selected: Pair<BluetoothDevice, DeviceProfile>? = null
    private var snapshot = EarbudSettings()
    private var equalizerIndex: Int? = null
    private var spatialMode: SpatialMode? = null
    private var ldacEnabled: Boolean? = null
    private val gestureAssignments = mutableMapOf<Earbud, Map<Gesture, Int>>()

    private data class LdacVerification(val requested: Boolean, val acknowledged: Boolean)
    private var refreshOnResume = false
    private lateinit var panel: LinearLayout
    private lateinit var devices: LinearLayout
    private lateinit var status: TextView
    private lateinit var readback: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            addView(panel)
            setOnApplyWindowInsetsListener { view, insets ->
                val edges = if (Build.VERSION.SDK_INT >= 30) {
                    insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                } else {
                    @Suppress("DEPRECATION")
                    android.graphics.Insets.of(
                        insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                        insets.systemWindowInsetRight, insets.systemWindowInsetBottom,
                    )
                }
                view.setPadding(edges.left + dp(24), edges.top + dp(24),
                    edges.right + dp(24), edges.bottom + dp(24))
                insets
            }
        }
        setContentView(scroll)
        panel.addView(TextView(this).apply {
            text = "LibreBuds"
            textSize = 36f
            isAccessibilityHeading = true
        })
        panel.addView(TextView(this).apply {
            text = "EP10 Pro settings"
            textSize = 18f
            setPadding(0, 0, 0, dp(20))
        })
        status = TextView(this).apply {
            textSize = 16f
            accessibilityLiveRegion = TextView.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding(0, 0, 0, dp(16))
        }
        panel.addView(status)
        readback = TextView(this).apply {
            textSize = 18f
            setPadding(0, 0, 0, dp(16))
        }
        panel.addView(readback)
        devices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(devices)
    }

    override fun onResume() {
        super.onResume()
        if (refreshOnResume) {
            refreshOnResume = false
            selected?.let { (device, profile) ->
                runOperation(device, profile)
                return
            }
        }
        if (connection == null) renderDevices()
    }

    override fun onStop() {
        refreshOnResume = selected != null
        gestureAssignments.clear()
        cancelConnection()
        super.onStop()
    }

    @Deprecated("Uses the platform permission callback")
    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1) renderDevices()
    }

    private fun renderDevices() {
        devices.removeAllViews()
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            status.text = "Allow Nearby devices to see your paired earbuds."
            button("Allow Nearby devices") {
                requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
            }
            return
        }
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter?.isEnabled != true) {
            status.text = "Turn on Bluetooth in Android Settings, then refresh."
        } else {
            val matches = adapter.bondedDevices.mapNotNull { device ->
                val name = device.name
                supportedProfiles.firstOrNull { it.matches(name) }?.let { device to it }
            }
            val countsByProfile = matches.groupingBy { it.second }.eachCount()
            val listedByProfile = mutableMapOf<DeviceProfile, Int>()
            status.text = if (matches.isEmpty()) {
                "Pair your EP10 Pro in Android Settings, then refresh."
            } else {
                "Select your paired EP10 Pro to read its settings."
            }
            matches.forEach { (device, profile) ->
                val label = if (countsByProfile.getValue(profile) == 1) {
                    profile.displayName
                } else {
                    val number = listedByProfile.getOrDefault(profile, 0) + 1
                    listedByProfile[profile] = number
                    "${profile.displayName} ($number)"
                }
                button(if (selected == (device to profile)) "Refresh settings" else label) {
                    runOperation(device, profile)
                }
            }
            selected?.takeIf { it in matches }?.let { (device, profile) ->
                if (profile.gestureChoices.isNotEmpty()) {
                    heading("Gestures")
                    button("Read both earbuds’ gestures") { runOperation(device, profile, readGestures = true) }
                    addGestureControls(device, profile)
                }
                addNoiseControls(device, profile)
                if (profile.spatialModes.isNotEmpty()) {
                    heading("Spatial audio")
                    profile.spatialModes.forEach { mode ->
                        button(mode.label) { runOperation(device, profile, spatial = mode) }
                    }
                    heading("LDAC")
                    button("Enable LDAC") { runOperation(device, profile, ldac = true) }
                    button("Disable LDAC") { runOperation(device, profile, ldac = false) }
                }
                if (profile.eqPresets.isNotEmpty()) {
                    heading("Equalizer presets")
                    profile.eqPresets.forEach { preset ->
                        button(preset.label) { runOperation(device, profile, preset = preset) }
                    }
                }
            }
        }
        button("Refresh paired devices") { renderDevices() }
    }

    private fun addGestureControls(device: BluetoothDevice, profile: DeviceProfile) {
        for ((earbud, assignments) in gestureAssignments) {
            for ((gesture, actionId) in assignments) {
                val slot = GestureSlot(earbud, gesture)
                val current = GestureAction.entries.firstOrNull { it.id == actionId }
                val choices = profile.gestureChoices[slot].orEmpty()
                val label = "${earbud.label} ${gesture.label.lowercase()}: ${current?.label ?: "Unknown action ($actionId)"}"
                if (current != null && current in choices) {
                    button(label) {
                        AlertDialog.Builder(this)
                            .setTitle("${earbud.label} ${gesture.label.lowercase()}")
                            .setItems(choices.map { it.label }.toTypedArray()) { _, index ->
                                if (choices[index] != current) {
                                    runOperation(device, profile, gesture = GestureSelection(slot, choices[index]))
                                }
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                } else {
                    devices.addView(TextView(this).apply {
                        text = label
                        setPadding(dp(8), dp(6), dp(8), dp(6))
                    })
                }
            }
        }
    }

    private fun addNoiseControls(device: BluetoothDevice, profile: DeviceProfile) {
        profile.noiseSettings.filter { it.state.mode != NoiseMode.ANC }.forEach { setting ->
            button(setting.label) { runOperation(device, profile, setting) }
        }
        if (profile.noiseSettings.any { it.state.mode == NoiseMode.ANC }) {
            heading("Noise cancellation")
            profile.noiseSettings.filter { it.state.mode == NoiseMode.ANC }.forEach { setting ->
                button(setting.label) { runOperation(device, profile, setting) }
            }
        }
    }

    private fun heading(label: String) {
        devices.addView(TextView(this).apply {
            text = label
            isAccessibilityHeading = true
            textSize = 18f
            setPadding(0, dp(12), 0, 0)
        })
    }

    private fun runOperation(
        device: BluetoothDevice, profile: DeviceProfile, setting: NoiseSetting? = null,
        preset: EqPreset? = null, spatial: SpatialMode? = null,
        ldac: Boolean? = null, verifyLdac: LdacVerification? = null,
        readGestures: Boolean = false, gesture: GestureSelection? = null,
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
        if (selected != (device to profile) || readGestures) gestureAssignments.clear()
        gesture?.let { gestureAssignments.remove(it.slot.earbud) }
        selected = device to profile
        val changeLabel = setting?.label ?: preset?.label ?: spatial?.let { "Spatial audio · ${it.label}" }
            ?: gesture?.let { "gesture · ${it.action.label}" }
            ?: if (ldac != null || verifyLdac != null) "LDAC" else null
        if ((changeLabel == null && !readGestures) || preset != null) equalizerIndex = null
        if ((changeLabel == null && !readGestures) || spatial != null || ldac != null) {
            spatialMode = null
            ldacEnabled = null
        }
        displaySettings(when {
            setting != null -> snapshot.copy(noise = null)
            changeLabel != null || readGestures -> snapshot
            else -> EarbudSettings()
        })
        connection = link
        devices.removeAllViews()
        status.text = if (changeLabel == null) "Connecting and reading earbud settings…"
            else "Applying and verifying $changeLabel…"
        button("Cancel") {
            cancelConnection()
            renderDevices()
            status.text = if (changeLabel == null) "Settings read canceled."
                else "Canceled. Refresh to check the setting on the earbuds."
        }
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
            val message = try {
                link.connect()
                val protocol = link.protocol(profile)
                if (gesture != null) {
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
                    for (earbud in Earbud.entries) {
                        val assignments = protocol.readGestures(earbud)
                        handler.post {
                            if (connection === link) gestureAssignments[earbud] = assignments
                        }
                    }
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
                            displaySettings(snapshot)
                        }
                    }
                    when {
                        !verifyLdac.acknowledged -> "The earbuds rejected the LDAC change."
                        reported != verifyLdac.requested -> "The earbuds reported a different LDAC setting."
                        else -> if (reported) "Verified LDAC on." else "Verified LDAC off."
                    }
                } else if (spatial != null) {
                    val result = protocol.setSpatial(spatial)
                    handler.post {
                        if (connection === link) {
                            spatialMode = result.reported
                            ldacEnabled = result.ldacEnabled
                            displaySettings(snapshot)
                        }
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
                    val result = protocol.setEqualizer(preset)
                    handler.post {
                        if (connection === link) {
                            equalizerIndex = result.reportedIndex
                            displaySettings(snapshot)
                        }
                    }
                    when {
                        !result.accepted -> "The earbuds rejected the EQ change."
                        result.reportedIndex != preset.index ->
                            "The earbuds reported a different EQ preset."
                        else -> "Verified on the earbuds: ${preset.label}."
                    }
                } else if (setting == null) {
                    protocol.readSettings { settings ->
                        handler.post {
                            if (connection === link) displaySettings(settings)
                        }
                    }
                    if (profile.eqPresets.isNotEmpty()) {
                        val index = protocol.readEqualizer()
                        handler.post {
                            if (connection === link) {
                                equalizerIndex = index
                                displaySettings(snapshot)
                            }
                        }
                    }
                    if (profile.spatialModes.isNotEmpty()) {
                        val reportedSpatial = protocol.readSpatial()
                        handler.post {
                            if (connection === link) {
                                spatialMode = reportedSpatial
                                displaySettings(snapshot)
                            }
                        }
                        val reportedLdac = protocol.readLdac()
                        handler.post {
                            if (connection === link) {
                                ldacEnabled = reportedLdac
                                displaySettings(snapshot)
                            }
                        }
                    }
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
                if (changeLabel == null) {
                    "The Bluetooth connection or settings read failed. Close the Baseus app and try again."
                } else {
                    "The change could not be verified. Refresh to check the setting on the earbuds."
                }
            } catch (_: SecurityException) {
                "Bluetooth permission was unavailable."
            }
            handler.post { finishCheck(link, message) }
        }
    }

    private fun displaySettings(settings: EarbudSettings) {
        snapshot = settings
        val unavailable = "Unavailable"
        fun battery(percent: Int?) = percent?.let { "$it%" } ?: unavailable
        val presets = selected?.second?.eqPresets.orEmpty()
        val eqLabel = equalizerIndex?.let { index ->
            presets.firstOrNull { it.index == index }?.label ?: "Unrecognized preset ($index)"
        }
        val fields = mutableListOf(
            "Last reported by the earbuds",
            "Left battery  ${battery(snapshot.left)}",
            "Right battery  ${battery(snapshot.right)}",
            "Case battery  ${battery(snapshot.case)}",
            "Noise mode  ${snapshot.noise?.label ?: unavailable}",
        )
        if (presets.isNotEmpty()) fields.add("Equalizer  ${eqLabel ?: unavailable}")
        if (selected?.second?.spatialModes.orEmpty().isNotEmpty()) {
            fields.add("Spatial audio  ${spatialMode?.label ?: unavailable}")
            val codec = ldacEnabled?.let { if (it) "On" else "Off" } ?: unavailable
            fields.add("LDAC  $codec")
        }
        readback.text = fields.joinToString("\n")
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

    private fun button(label: String, action: () -> Unit) {
        devices.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        })
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
