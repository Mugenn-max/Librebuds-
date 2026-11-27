package org.librebuds

import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToInt

internal val frequencies = listOf(100, 200, 400, 800, 1000, 3000, 6000, 10000)

internal class CustomEqLibrary(private val preferences: SharedPreferences) {
    data class Profile(val id: String, val name: String, val gains: List<Int>)

    fun update(id: String?, name: String, gains: List<Int>) {
        val updated = Profile(id ?: UUID.randomUUID().toString(), name, gains)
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
                List(frequencies.size) { gains.getInt(it).coerceIn(-6, 6) })
        }
    } catch (_: org.json.JSONException) {
        emptyList()
    }

    private fun save(profiles: List<Profile>) {
        val data = JSONArray()
        profiles.forEach { profile ->
            data.put(JSONObject().put("id", profile.id).put("name", profile.name)
                .put("gains", JSONArray(profile.gains)))
        }
        preferences.edit().putString("custom_eq_library", data.toString()).apply()
    }

}

@Composable internal fun EqWorkspace(library: CustomEqLibrary, close: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var profile by remember { mutableStateOf<CustomEqLibrary.Profile?>(null) }
    var profiles by remember { mutableStateOf(library.load()) }
    val palette = MaterialTheme.colorScheme
    fun back() {
        if (editing) editing = false else close()
    }
    Dialog(onDismissRequest = ::back, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        Surface(Modifier.fillMaxSize(), color = palette.background) {
            Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 22.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        CompactIcon("back", "Back", ::back)
                        Text("LibreBuds", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        QuietAction("Close", action = close)
                    }
                    Heading(if (editing) "Edit curve" else "Customizable EQ")
                    Caption("Profiles are saved on this phone. Applying custom filters to the earbuds is pending verification.")
                    Spacer(Modifier.height(12.dp))
                    if (!editing) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            PrimaryAction("New profile", Modifier.fillMaxWidth()) {
                                profile = null
                                editing = true
                            }
                            if (profiles.isNotEmpty()) {
                                Spacer(Modifier.height(17.dp))
                                GroupTitle("Saved profiles")
                            }
                            for (item in profiles) {
                                SettingRow(item.name, "curve") {
                                    profile = item
                                    editing = true
                                }
                            }
                        }
                    } else key(profile?.id) {
                        EqEditor(profile, Modifier.weight(1f), save = { name, gains ->
                            library.update(profile?.id, name, gains)
                            profiles = library.load()
                            editing = false
                        }, remove = {
                            profile?.let { library.remove(it.id) }
                            profiles = library.load()
                            editing = false
                        })
                    }
                }
            }
        }
    }
}

@Composable private fun EqEditor(
    profile: CustomEqLibrary.Profile?,
    modifier: Modifier,
    save: (String, List<Int>) -> Unit,
    remove: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    var name by remember { mutableStateOf(profile?.name.orEmpty()) }
    var gains by remember { mutableStateOf(profile?.gains ?: List(8) { 0 }) }
    var band by remember { mutableIntStateOf(0) }
    var chooseBand by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    fun setGain(index: Int, value: Int) {
        band = index
        gains = gains.toMutableList().apply { this[index] = value.coerceIn(-6, 6) }
    }
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            OutlinedTextField(
                name, { name = it.take(48); invalid = false }, label = { Text("Profile name") },
                singleLine = true, isError = invalid, modifier = Modifier.fillMaxWidth(),
                supportingText = if (invalid) { { Text("Enter a profile name") } } else null,
            )
            Spacer(Modifier.height(9.dp))
            EqChart(gains, band, ::setGain)
            SettingRow("Frequency band", "eq", "${frequencies[band]} Hz") { chooseBand = true }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Band gain", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("${gains[band]} dB", color = palette.primary, fontFamily = FontFamily.Monospace, fontSize = 15.sp)
            }
            Slider(gains[band].toFloat(), { setGain(band, it.roundToInt()) },
                valueRange = -6f..6f, steps = 11,
                modifier = Modifier.semantics { contentDescription = "Band gain in decibels" })
            if (profile != null) QuietAction("Delete profile") { askDelete = true }
        }
        HorizontalDivider(color = palette.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            QuietAction("Reset to flat") { gains = List(8) { 0 } }
            PrimaryAction("Save") {
                if (name.isBlank()) invalid = true else save(name.trim(), gains)
            }
        }
    }
    if (chooseBand) StudioDialog("Frequency band", dismiss = { chooseBand = false }) {
        for ((index, hz) in frequencies.withIndex()) {
            SettingRow("$hz Hz", if (index == band) "check" else "eq") {
                band = index
                chooseBand = false
            }
        }
    }
    if (askDelete) StudioDialog("Delete ${profile?.name.orEmpty()}?", dismiss = { askDelete = false }) {
        DialogActions("Delete", dismiss = { askDelete = false }, action = remove)
    }
}

@Composable private fun EqChart(gains: List<Int>, selected: Int, update: (Int, Int) -> Unit) {
    val palette = MaterialTheme.colorScheme
    val currentUpdate by rememberUpdatedState(update)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(palette.surface)
            .border(1.dp, palette.outlineVariant, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.height(144.dp).padding(top = 4.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.SpaceBetween) {
            for (value in listOf("+6", "+3", "0", "−3", "−6")) {
                Text(value, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = palette.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().height(144.dp)
                .clearAndSetSemantics {}
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val inset = 9.dp.toPx()
                        val width = (size.width - inset * 2).coerceAtLeast(1f)
                        val height = (size.height - inset * 2).coerceAtLeast(1f)
                        val index = ((down.position.x - inset) / width * 7).roundToInt().coerceIn(0, 7)
                        fun apply(y: Float) {
                            val gain = (6 - (y - inset) / height * 12f).roundToInt().coerceIn(-6, 6)
                            currentUpdate(index, gain)
                        }
                        apply(down.position.y)
                        down.consume()
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            apply(change.position.y)
                            change.consume()
                        } while (change.pressed)
                    }
                }) {
                val inset = 9.dp.toPx()
                val w = size.width - inset * 2
                val h = size.height - inset * 2
                fun point(index: Int, gain: Int) = Offset(inset + w * index / 7f, inset + h * (6 - gain) / 12f)
                for (level in -6..6 step 3) {
                    drawLine(if (level == 0) palette.outline else palette.outlineVariant,
                        point(0, level), point(7, level), if (level == 0) 1.2.dp.toPx() else 0.7.dp.toPx())
                }
                for (index in gains.indices) {
                    drawLine(palette.outlineVariant, point(index, 6), point(index, -6), 0.6.dp.toPx())
                }
                val curve = Path().apply {
                    for ((index, gain) in gains.withIndex()) {
                        val p = point(index, gain)
                        if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                    }
                }
                drawPath(curve, palette.primary, style = Stroke(2.dp.toPx()))
                gains.forEachIndexed { index, gain ->
                    val p = point(index, gain)
                    drawCircle(palette.surface, 6.dp.toPx(), p)
                    drawCircle(palette.primary, if (index == selected) 5.dp.toPx() else 3.5.dp.toPx(), p)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (hz in frequencies) Text(if (hz < 1000) "$hz" else "${hz / 1000}k",
                    fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = palette.onSurfaceVariant)
            }
        }
    }
}
