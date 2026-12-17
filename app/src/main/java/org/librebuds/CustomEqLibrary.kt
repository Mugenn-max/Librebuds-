package org.librebuds

import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToInt

internal val frequencies = listOf(100, 200, 400, 800, 1000, 3000, 6000, 10000)

internal class CustomEqLibrary(private val preferences: SharedPreferences) {
    var exportStatus by mutableStateOf("")
    var pending by mutableStateOf<Result<List<Int>>?>(null)
    data class Profile(val id: String, val name: String, val gains: List<Int>, val base: String = "")

    fun update(id: String?, name: String, gains: List<Int>, base: String) {
        val updated = Profile(id ?: UUID.randomUUID().toString(), name, gains, base)
        val profiles = load().toMutableList()
        val index = profiles.indexOfFirst { it.id == updated.id }
        if (index < 0) profiles.add(updated) else profiles[index] = updated
        save(profiles)
    }

    fun remove(id: String) = save(load().filterNot { it.id == id })

    fun load(): List<Profile> = try {
        val data = JSONArray(preferences.getString("custom_eq_library", "[]") ?: "[]")
        List(data.length()) { index ->
            val profile = data.getJSONObject(index)
            val gains = profile.getJSONArray("gains")
            Profile(profile.getString("id"), profile.getString("name"),
                List(frequencies.size) { gains.getInt(it).coerceIn(-6, 6) }, profile.optString("base"))
        }
    } catch (_: org.json.JSONException) {
        emptyList()
    }

    private fun save(profiles: List<Profile>) {
        val data = JSONArray()
        profiles.forEach { profile ->
            data.put(JSONObject().put("id", profile.id).put("name", profile.name)
                .put("base", profile.base).put("gains", JSONArray(profile.gains)))
        }
        preferences.edit().putString("custom_eq_library", data.toString()).apply()
    }

}

@Composable internal fun ColumnScope.EqWorkspace(library: CustomEqLibrary, preset: EqPreset?,
    presets: List<EqPreset>, ready: Boolean, applyPreset: (EqPreset) -> Unit,
    pick: () -> Unit, export: (String, List<Int>) -> Unit) {
    var profiles by remember { mutableStateOf(library.load()) }
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var base by rememberSaveable { mutableStateOf("") }
    val flat = List(frequencies.size) { 0 }
    var gains by rememberSaveable { mutableStateOf(flat) }
    var notice by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var replacement by remember { mutableStateOf<CustomEqLibrary.Profile?>(null) }
    var dirty by rememberSaveable { mutableStateOf(false) }
    val palette = MaterialTheme.colorScheme
    var band by rememberSaveable { mutableIntStateOf(0) }
    var chooseBand by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val vocal = listOf(-3, -2, -1, 1, 3, 4, 2, 0)
    var local by rememberSaveable(preset?.index) { mutableStateOf(false) }
    var vocalSelected by rememberSaveable { mutableStateOf(false) }
    fun load(item: CustomEqLibrary.Profile) {
        local = true
        vocalSelected = item.name == "Vocal" && item.gains == vocal
        id = item.id.ifBlank { null }
        base = item.base
        name = item.name
        gains = item.gains
        band = 0
        invalid = false
        dirty = id == null && (name.isNotEmpty() || base.isNotEmpty())
        notice = if (item.id.isBlank() && item.name == "Imported curve") "Imported 8 bands. Save to keep this curve." else ""
    }
    fun replace(item: CustomEqLibrary.Profile) {
        menu = false
        if (dirty) replacement = item else load(item)
    }
    val blank = CustomEqLibrary.Profile("", "", flat)
    LaunchedEffect(library.pending) {
        library.pending?.let { result ->
            library.pending = null
            result.onSuccess { replace(blank.copy(name = "Imported curve", gains = it)) }
                .onFailure { notice = "Cannot read this file. Choose a Wavelet GraphicEQ or EasyEffects output EQ under 512K characters." }
        }
    }
    fun setGain(index: Int, value: Int) {
        band = index
        if (gains[index] == value) return
        local = true
        vocalSelected = false
        gains = gains.toMutableList().apply { this[index] = value.coerceIn(-12, 12) }
        dirty = true
        notice = ""
    }
    var profileTools by rememberSaveable { mutableStateOf(false) }
    if (!profileTools) {
        val classic = presets.firstOrNull { it.label == "Baseus Classic" }
        val bass = presets.firstOrNull { it.label == "Deep Bass" }
        val selected = when {
            local && vocalSelected && gains == vocal -> "Vocal"
            local -> "Custom"
            preset == null -> ""
            preset == classic -> "Baseus Classic"
            preset == bass -> "Bass boost"
            else -> ""
        }
        val compact = LocalConfiguration.current.screenWidthDp < 365
        Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((label, target) in listOf("Baseus Classic" to classic, "Bass boost" to bass, "Vocal" to null, "Custom" to null)) {
                val active = selected == label
                val enabled = label == "Vocal" || label == "Custom" || (ready && target != null)
                val tint = if (active) palette.primary else if (enabled) palette.onSurface else palette.onSurfaceVariant
                Box(Modifier.weight(label.length + 3f).height(32.dp).clip(CircleShape)
                    .border(DisplayTokens.stroke, if (active) tint else palette.outlineVariant, CircleShape)
                    .selectable(active, enabled, Role.RadioButton) {
                        when (label) {
                            "Vocal" -> if (!active) replace(blank.copy(name = "Vocal", gains = vocal))
                            "Custom" -> { local = true; vocalSelected = false }
                            else -> if (target == preset) local = false else target?.let(applyPreset)
                        }
                    }, contentAlignment = Alignment.Center) {
                    Text(label, style = DisplayTokens.small, fontSize = if (compact) 9.sp else 11.sp,
                        maxLines = 1, color = tint)
                }
            }
        }
        EqChart(gains, band, ::setGain)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (compact && frequencies[band] >= 1000) "${frequencies[band] / 1000} kHz" else "${frequencies[band]} Hz", maxLines = 1, fontFamily = DisplayTokens.display, fontSize = 17.sp, modifier = Modifier.weight(1f)
                .clickable { chooseBand = true }.padding(vertical = 10.dp)
                .semantics { contentDescription = "Frequency band" })
            if (!compact) Text("Local", style = DisplayTokens.small, color = palette.onSurfaceVariant)
            QuietAction("−", enabled = gains[band] > -12) { setGain(band, gains[band] - 1) }
            Text((if (gains[band] > 0) "+" else "") + "${gains[band]} dB", color = palette.primary, fontFamily = DisplayTokens.display, fontSize = 21.sp, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 55.dp).semantics {
                    contentDescription = "Band gain in decibels"
                    progressBarRangeInfo = ProgressBarRangeInfo(gains[band].toFloat(), -12f..12f, 23)
                    setProgress { setGain(band, it.roundToInt()); true }
                })
            QuietAction("+", enabled = gains[band] < 12) { setGain(band, gains[band] + 1) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            QuietAction("New") { replace(blank) }
            QuietAction("Profiles") { menu = true }
            QuietAction("Import", action = pick)
            QuietAction("Save") { profileTools = true }
        }
    } else {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Local profile", style = DisplayTokens.small, modifier = Modifier.weight(1f))
                QuietAction("Back") { profileTools = false }
            }
            if (base.isNotEmpty()) Caption("Adjustments from $base · 0 dB keeps the preset unchanged.")
            Text(if (dirty) "Unsaved curve · local only" else "Local curve · does not change earbud audio",
                color = palette.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextField(name, { name = it.take(48); invalid = false; dirty = true; notice = "" },
                    placeholder = { Text("Profile name") }, singleLine = true, isError = invalid,
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = DisplayTokens.label, fontSize = 14.sp),
                    colors = TextFieldDefaults.colors(focusedContainerColor = palette.background,
                        unfocusedContainerColor = palette.background, unfocusedIndicatorColor = palette.outlineVariant),
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Profile name" })
                Spacer(Modifier.width(12.dp))
                val inRange = gains.all { it in -6..6 }
                QuietAction("Save", enabled = inRange) {
                    if (name.isBlank()) invalid = true else {
                        library.update(id, name.trim(), gains, base)
                        profiles = library.load()
                        load(profiles.firstOrNull { it.id == id } ?: profiles.last())
                        profileTools = false
                        notice = "Saved on this phone"
                    }
                }
            }
            if (gains.any { it !in -6..6 }) Caption("Phone profiles support ±6 dB. Export to keep the full ±12 dB range.")
            if (invalid) Caption("Enter a profile name")
            if (gains != flat || id != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                if (gains != flat) QuietAction("Reset") { gains = flat; dirty = true; notice = "" }
                if (id != null) QuietAction("Delete") { askDelete = true }
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                QuietAction("Export Wavelet adjustments") { export(name, gains) }
            }

            if (library.exportStatus.isNotEmpty()) Caption(library.exportStatus)
            var help by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { QuietAction("Supported files") { help = true } }
            if (help) StudioDialog("Import a curve", dismiss = { help = false }) {
                Caption("Choose Wavelet GraphicEQ text or EasyEffects output JSON. LibreBuds approximates eight bands within ±6 dB using left-channel gains. Q and additional effects are omitted.")
                QuietAction("Done") { help = false }
            }
        }
    }
    if (notice.isNotEmpty()) StudioDialog("Local profile", dismiss = { notice = "" }) {
        Text(notice, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        QuietAction("Done") { notice = "" }
    }
    if (menu) StudioDialog("Saved profiles", dismiss = { menu = false }) {
        QuietAction("Manage current curve") { menu = false; profileTools = true }
        Column(Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState())) {
            if (preset != null) SettingRow("Start from ${preset.label}", "eq") {
                replace(blank.copy(name = "${preset.label} copy", base = preset.label))
            }
            if (profiles.isEmpty()) Caption("Save your first curve to see it here.")
            profiles.forEach { item -> SettingRow(item.name, "curve", item.base.ifEmpty { "Flat base" }) { replace(item) } }
        }
    }
    replacement?.let { next ->
        StudioDialog("Discard unsaved edits?", dismiss = { replacement = null }) {
            DialogActions("Discard", dismiss = { replacement = null }) { load(next); replacement = null }
        }
    }
    if (chooseBand) StudioDialog("Frequency band", dismiss = { chooseBand = false }) {
        Column(Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState())) {
        for ((index, hz) in frequencies.withIndex()) {
            SettingRow("$hz Hz", if (index == band) "check" else "eq") {
                band = index
                chooseBand = false
            }
        }
    }
    }
    if (askDelete) StudioDialog("Delete profile?", dismiss = { askDelete = false }) {
        DialogActions("Delete", dismiss = { askDelete = false }, action = {
            id?.let(library::remove)
            profiles = library.load()
            load(blank)
            askDelete = false
        })
    }
}

@Composable private fun ColumnScope.EqChart(gains: List<Int>, selected: Int, update: (Int, Int) -> Unit) {
    val palette = MaterialTheme.colorScheme
    val currentGains by rememberUpdatedState(gains)
    val currentUpdate by rememberUpdatedState(update)
    Row(Modifier.fillMaxWidth().weight(1f)) {
        Column(Modifier.width(29.dp).fillMaxHeight().padding(top = 2.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
            for (tick in listOf("+12", "0", "−12")) {
                Text(tick, style = DisplayTokens.small, fontSize = 11.sp, color = palette.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().weight(1f).testTag("eq-curve")
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val step = size.width / 8f
                        val inset = 11.dp.toPx()
                        val height = (size.height - 2 * inset).coerceAtLeast(1f)
                        val index = (down.position.x / step).toInt().coerceIn(0, 7)
                        val initial = currentGains[index]
                        val handle = inset + height * (12 - initial) / 24f
                        if (kotlin.math.abs(down.position.y - handle) > 21.dp.toPx()) return@awaitEachGesture
                        down.consume()
                        currentUpdate(index, initial)
                        do {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val delta = (down.position.y - change.position.y) * 24f / height
                            currentUpdate(index, (initial + delta).roundToInt().coerceIn(-12, 12))
                            change.consume()
                        } while (change.pressed)
                    }
                }) {
                val step = size.width / 8f
                val inset = 11.dp.toPx()
                val height = (size.height - 2 * inset).coerceAtLeast(1f)
                fun point(i: Int) = Offset(step * (i + .5f), inset + height * (12 - gains[i]) / 24f)
                for (y in 0..8) for (x in 0..32) {
                    val tint = if (y == 4 || x % 4 == 2) palette.outlineVariant else palette.outline.copy(alpha = .32f)
                    drawCircle(tint, .85.dp.toPx(), Offset(x * step / 4, inset + height * y / 8))
                }
                val curve = Path()
                curve.moveTo(point(0).x, point(0).y)
                for (i in 1..7) {
                    val a = point(i - 1)
                    val b = point(i)
                    val mid = (a.x + b.x) / 2
                    curve.cubicTo(mid, a.y, mid, b.y, b.x, b.y)
                }
                drawPath(curve, palette.primary, style = Stroke(1.5.dp.toPx()))
                for (i in gains.indices) {
                    val p = point(i)
                    if (i == selected) {
                        for (r in 12 downTo 7) drawCircle(palette.primary.copy(alpha = .09f), r.dp.toPx(), p)
                        drawCircle(palette.primary, 5.5.dp.toPx(), p)
                    } else {
                        drawCircle(palette.primary, 4.dp.toPx(), p)
                        drawCircle(palette.background, 2.5.dp.toPx(), p)
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                frequencies.forEachIndexed { i, hz ->
                    Text(if (hz < 1000) "$hz" else "${hz / 1000}k", style = DisplayTokens.small,
                        textAlign = TextAlign.Center, fontSize = 10.sp,
                        color = if (i == selected) palette.primary else palette.onSurfaceVariant,
                        modifier = Modifier.weight(1f).selectable(i == selected) { update(i, gains[i]) }
                            .padding(vertical = 2.dp))
                }
            }
        }
    }
}
