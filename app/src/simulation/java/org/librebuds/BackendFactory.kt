package org.librebuds

import android.app.Activity
import android.content.Context
import java.io.IOException

internal fun createBackend(activity: Activity): DeviceBackend {
    val preferences = activity.getSharedPreferences("simulated_earbuds", Context.MODE_PRIVATE)
    val settings = SimulationState(
        noiseMode = preferences.getInt("noise", 0),
        ancParameter = preferences.getInt("anc", 255),
        eqIndex = preferences.getInt("eq", 0),
        spatial = preferences.getInt("spatial", 0),
        ldac = preferences.getInt("ldac", 0),
        latency = preferences.getInt("latency", 0),
    )
    for (ear in settings.gestures.indices) {
        for (layout in settings.gestures[ear].indices) {
            val current = settings.gestures[ear][layout]
            settings.gestures[ear][layout] = preferences.getInt("gesture_${ear}_$layout", current)
        }
    }
    return SimulationBackend(settings, { SimulationScenario.entries.firstOrNull {
        it.name.equals(activity.intent.getStringExtra("scenario"), ignoreCase = true)
    } ?: SimulationScenario.STANDARD }) { state ->
        preferences.edit()
            .putInt("noise", state.noiseMode).putInt("anc", state.ancParameter)
            .putInt("eq", state.eqIndex).putInt("spatial", state.spatial)
            .putInt("ldac", state.ldac).putInt("latency", state.latency)
            .apply {
                for (ear in state.gestures.indices) {
                    for (layout in state.gestures[ear].indices) {
                        putInt("gesture_${ear}_$layout", state.gestures[ear][layout])
                    }
                }
            }.apply()
    }
}

private class SimulationBackend(
    private val state: SimulationState,
    private val currentScenario: () -> SimulationScenario,
    private val persist: (SimulationState) -> Unit,
) : DeviceBackend {
    private val target = DeviceTarget("ep10-pro-simulation", ep10Pro)
    private var attempts = 0

    override val supportsSystemSettings = false
    override fun availability() = DeviceAvailability(false, true, listOf(target))
    override fun findConnected(result: (Set<String>) -> Unit) {
        result(if (currentScenario() == SimulationScenario.PRECONNECTED) setOf(target.id) else emptySet())
    }
    override fun requestPermission() = Unit
    override fun openSystemSettings() = Unit

    override fun open(target: DeviceTarget): DeviceLink {
        if (target != this.target) throw IOException("Unknown simulated device")
        val scenario = currentScenario()
        val shouldFail = scenario == SimulationScenario.CONNECTION_FAILURE ||
            (scenario == SimulationScenario.FIRST_CONNECT_FAILURE && attempts++ == 0)
        return SimulationLink(Ep10Simulator(state, scenario, persist), shouldFail)
    }
}
