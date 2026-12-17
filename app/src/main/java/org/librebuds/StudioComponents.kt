package org.librebuds

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

@Composable internal fun Heading(title: String) {
    Text(title, fontSize = 32.sp, lineHeight = 40.sp, fontFamily = DisplayTokens.display,
        fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 5.dp).semantics { heading() })
}

@Composable internal fun GroupTitle(title: String, value: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.weight(1f).semantics { heading() }, fontSize = 21.sp, fontFamily = DisplayTokens.display,
            letterSpacing = (-0.25).sp)
        if (value != null) Text(value, Modifier.weight(0.75f), textAlign = TextAlign.End,
            color = MaterialTheme.colorScheme.primary, fontFamily = DisplayTokens.display, fontSize = 17.sp)
    }
}

@Composable internal fun Caption(text: String) {
    Text(text, Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable internal fun SettingRow(
    title: String, icon: String, value: String? = null, enabled: Boolean = true,
    semanticLabel: String? = null, action: (() -> Unit)? = null,
) {
    val palette = MaterialTheme.colorScheme
    var modifier = Modifier.fillMaxWidth().heightIn(min = if (value == null) 51.dp else 63.dp)
    if (action != null) modifier = modifier.clickable(enabled = enabled, role = Role.Button, onClick = action)
    if (semanticLabel != null) modifier = modifier.clearAndSetSemantics {
        contentDescription = semanticLabel
        role = Role.Button
        if (enabled && action != null) onClick { action(); true } else disabled()
    }
    Row(modifier.padding(horizontal = 2.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Mark(icon, Modifier.size(20.dp), palette.primary.copy(alpha = if (enabled) 1f else 0.52f))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium,
                fontFamily = if (title.any { it.isDigit() }) DisplayTokens.display else DisplayTokens.label,
                color = if (enabled) palette.onSurface else palette.onSurfaceVariant)
            if (value != null) Text(value, fontSize = 13.sp, lineHeight = 18.sp,
                color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
        }
        if (action != null) Mark("chevron", Modifier.size(15.dp), palette.outline)
    }
    HorizontalDivider(thickness = DisplayTokens.stroke, color = palette.outlineVariant)
}

@Composable internal fun ToggleRow(
    title: String, icon: String, subtitle: String, checked: Boolean?, enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 67.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Mark(icon, Modifier.size(20.dp), palette.primary)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(if (checked == null) "Unavailable" else subtitle,
                color = palette.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp)
        }
        if (checked != null) Switch(checked, onChange, enabled = enabled,
            colors = SwitchDefaults.colors(uncheckedTrackColor = palette.surfaceVariant,
                uncheckedBorderColor = palette.outline, uncheckedThumbColor = palette.outline),
            modifier = Modifier.semantics { contentDescription = title })
    }
    HorizontalDivider(thickness = DisplayTokens.stroke, color = palette.outlineVariant)
}

@Composable internal fun Selector(
    titles: List<String>, active: Int, icons: List<String> = emptyList(),
    enabled: List<Boolean> = List(titles.size) { true }, select: (Int) -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val shape = DisplayTokens.cardShape
    Row(Modifier.fillMaxWidth().clip(shape).panel().padding(3.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        titles.forEachIndexed { index, title ->
            val selected = index == active
            val usable = enabled.getOrElse(index) { false }
            val tint = when {
                !usable -> palette.onSurfaceVariant.copy(alpha = 0.62f)
                selected -> palette.onPrimaryContainer
                else -> palette.onSurfaceVariant
            }
            Column(Modifier.weight(1f).heightIn(min = if (icons.isEmpty()) 46.dp else 60.dp)
                .clip(RoundedCornerShape(17.dp))
                .border(DisplayTokens.stroke, if (selected) palette.primary else Color.Transparent, RoundedCornerShape(17.dp))
                .selectable(selected, enabled = usable, role = Role.RadioButton, onClick = { select(index) })
                .semantics { contentDescription = title }
                .padding(horizontal = 3.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                icons.getOrNull(index)?.let {
                    Mark(it, Modifier.size(18.dp), tint)
                    Spacer(Modifier.height(3.dp))
                }
                Text(title, color = tint, textAlign = TextAlign.Center, fontSize = 12.sp,
                    lineHeight = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

@Composable internal fun QuietAction(label: String, enabled: Boolean = true, action: () -> Unit) {
    TextButton(onClick = action, enabled = enabled,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
        modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
}

@Composable internal fun PrimaryAction(label: String, modifier: Modifier = Modifier, action: () -> Unit) {
    OutlinedButton(onClick = action, modifier = modifier.heightIn(min = 48.dp), shape = DisplayTokens.cardShape,
        border = BorderStroke(DisplayTokens.stroke, MaterialTheme.colorScheme.primary)) { Text(label) }
}

@Composable internal fun CompactIcon(icon: String, label: String, action: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = action)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Mark(icon, Modifier.size(21.dp), palette.onSurface)
    }
}

@Composable internal fun StudioDialog(
    title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = DisplayTokens.cardShape, color = MaterialTheme.colorScheme.background,
            border = BorderStroke(DisplayTokens.stroke, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = 470.dp).fillMaxWidth().imePadding()) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text(title, style = DisplayTokens.heading,
                    modifier = Modifier.semantics { heading() })
                content()
            }
        }
    }
}

@Composable internal fun DialogActions(label: String, dismiss: () -> Unit, action: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically) {
        QuietAction("Cancel", action = dismiss)
        Spacer(Modifier.width(6.dp))
        PrimaryAction(label, action = action)
    }
}

@Composable internal fun Mark(icon: String, modifier: Modifier, color: Color) {
    Canvas(modifier) {
        val f = size.width / 24f
        fun o(x: Float, y: Float) = Offset(x * f, y * f)
        fun lines(vararg points: Pair<Int, Int>) {
            for (i in 1 until points.size) {
                val a = points[i - 1]; val b = points[i]
                drawLine(color, o(a.first.toFloat(), a.second.toFloat()), o(b.first.toFloat(), b.second.toFloat()),
                    f * 1.55f, StrokeCap.Round)
            }
        }
        fun ring(x: Float, y: Float, r: Float) = drawCircle(color, r * f, o(x, y), style = Stroke(f * 1.45f))
        when (icon) {
            "brand" -> { lines(2 to 13, 6 to 13, 8 to 6, 11 to 19, 14 to 5, 17 to 13, 22 to 13) }
            "home" -> lines(3 to 11,12 to 4,21 to 11,21 to 20,15 to 20,15 to 15,9 to 15,9 to 20,3 to 20,3 to 11)
            "sound", "eq" -> { lines(5 to 4,5 to 20); lines(12 to 4,12 to 20); lines(19 to 4,19 to 20)
                listOf(5f to 9f,12f to 15f,19f to 8f).forEach { (x,y) -> drawCircle(color,2.15f*f,o(x,y)) } }
            "gestures", "tap" -> { ring(12f,11f,7f); ring(12f,11f,3f); lines(12 to 15,12 to 22) }
            "hold" -> { ring(12f,11f,7f); lines(12 to 7,12 to 12,15 to 14) }
            "settings" -> {
                ring(12f, 12f, 7.5f)
                ring(12f, 12f, 2.75f)
                repeat(8) { rotate(it * 45f) { lines(12 to 2, 12 to 4) } }
            }
            "device", "pair" -> drawRoundRect(color, o(4f,6f), Size(16*f,12*f), CornerRadius(4*f), style = Stroke(1.5f*f))
            "normal" -> lines(6 to 12,18 to 12)
            "wave" -> lines(2 to 12,6 to 12,9 to 5,12 to 19,15 to 7,18 to 12,22 to 12)
            "ambient" -> { ring(12f,12f,6f); lines(12 to 1,12 to 3); lines(12 to 21,12 to 23)
                lines(1 to 12,3 to 12); lines(21 to 12,23 to 12) }
            "curve" -> lines(2 to 17,7 to 11,12 to 15,17 to 7,22 to 10)
            "music" -> { lines(9 to 18,9 to 6,20 to 4,20 to 16)
                drawCircle(color,2.3f*f,o(7f,18f)); drawCircle(color,2.3f*f,o(18f,16f)) }
            "cinema" -> { lines(3 to 6,21 to 6,21 to 16,3 to 16,3 to 6); lines(8 to 20,16 to 20) }
            "latency" -> lines(13 to 2,5 to 13,11 to 13,9 to 22,19 to 10,13 to 10,13 to 2)
            "chevron" -> lines(9 to 6,15 to 12,9 to 18)
            "back" -> lines(15 to 6,9 to 12,15 to 18)
            "check" -> lines(5 to 12,10 to 17,20 to 7)
            "refresh" -> { drawArc(color, 30f, 285f, false, o(4f,4f), Size(16*f,16*f), style = Stroke(1.5f*f))
                lines(17 to 5,21 to 5,21 to 10) }
            "edit" -> lines(4 to 19,5 to 14,16 to 4,20 to 8,9 to 19,4 to 19)
            "remove" -> { lines(6 to 7,18 to 7); lines(8 to 7,9 to 20,15 to 20,16 to 7); lines(10 to 4,14 to 4) }
            "theme" -> { ring(12f,12f,8f); drawArc(color,90f,180f,true,o(4f,4f),Size(16*f,16*f)) }
            "call" -> lines(6 to 4,4 to 7,7 to 14,13 to 20,18 to 20,20 to 17,14 to 14,12 to 16,8 to 11,10 to 9,6 to 4)
            else -> { ring(12f,12f,8f); drawCircle(color,f,o(12f,8f)); lines(12 to 11,12 to 16) }
        }
    }
}
