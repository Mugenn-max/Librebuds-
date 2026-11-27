package org.librebuds

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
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
        renderDevices()
    }

    override fun onStop() {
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
                button(label) { checkConnection(device, profile.endpoint) }
            }
        }
        button("Refresh paired devices") { renderDevices() }
    }

    private fun checkConnection(device: BluetoothDevice, endpoint: Endpoint) {
        cancelConnection()
        val link = try {
            when (endpoint) {
                is Endpoint.Rfcomm -> RfcommConnection(device, endpoint)
            }
        } catch (_: IOException) {
            status.text = "Couldn’t open a Bluetooth connection."
            return
        } catch (_: SecurityException) {
            renderDevices()
            return
        }
        readback.text = ""
        connection = link
        devices.removeAllViews()
        status.text = "Connecting and reading earbud settings…"
        button("Cancel") {
            cancelConnection()
            renderDevices()
            status.text = "Settings read canceled."
        }
        val deadline = Runnable {
            finishCheck(link, "Read timed out. Make sure the earbuds are awake and nearby.")
        }
        timeout = deadline
        handler.postDelayed(deadline, 12_000)
        thread(name = "librebuds-rfcomm") {
            val message = try {
                link.connect()
                link.readSettings { snapshot ->
                    handler.post {
                        if (connection === link) displaySettings(snapshot)
                    }
                }
                "Settings read from the earbuds."
            } catch (_: IOException) {
                "The Bluetooth connection or settings read failed. Close the Baseus app and try again."
            } catch (_: SecurityException) {
                "Bluetooth permission was unavailable."
            }
            handler.post { finishCheck(link, message) }
        }
    }

    private fun displaySettings(snapshot: EarbudSettings) {
        val unavailable = "Unavailable"
        fun battery(percent: Int?) = percent?.let { "$it%" } ?: unavailable
        readback.text = listOf(
            "Left battery  ${battery(snapshot.left)}",
            "Right battery  ${battery(snapshot.right)}",
            "Case battery  ${battery(snapshot.case)}",
            "Noise mode  ${snapshot.noiseMode?.label ?: unavailable}",
        ).joinToString("\n")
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
