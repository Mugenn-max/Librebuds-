package org.librebuds

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

private val Light = lightColorScheme(
    primary = Color(0xffa33622), onPrimary = Color(0xffffffff),
    primaryContainer = Color(0xfff5dbce), onPrimaryContainer = Color(0xff662311),
    background = Color(0xfff7f4ed), onBackground = Color(0xff282420),
    surface = Color(0xfffcf9f3), onSurface = Color(0xff282420),
    surfaceVariant = Color(0xffeee8dc), onSurfaceVariant = Color(0xff615950),
    outline = Color(0xff827569), outlineVariant = Color(0xffddd4c8),
    secondaryContainer = Color(0xffe7ded1), onSecondaryContainer = Color(0xff55483f),
    surfaceContainerHighest = Color(0xffe5ddd0),
)
private val Dark = darkColorScheme(
    primary = Color(0xffffac91), onPrimary = Color(0xff4a170a),
    primaryContainer = Color(0xff532b20), onPrimaryContainer = Color(0xffffdbc9),
    background = Color(0xff1c1a18), onBackground = Color(0xfff6eee6),
    surface = Color(0xff24201d), onSurface = Color(0xfff6eee6),
    surfaceVariant = Color(0xff342d28), onSurfaceVariant = Color(0xffc8b9aa),
    outline = Color(0xffab9888), outlineVariant = Color(0xff483d34),
    secondaryContainer = Color(0xff493b32), onSecondaryContainer = Color(0xffefdfd0),
    surfaceContainerHighest = Color(0xff3b322c),
)

@Composable
internal fun LibreTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = Typography(
            bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
            labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
        ),
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content)
    }
}

@Composable internal fun Heading(title: String) {
    Text(title, fontSize = 37.sp, lineHeight = 39.sp, letterSpacing = (-1.4).sp,
        fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 5.dp).semantics { heading() })
}

@Composable internal fun GroupTitle(title: String, value: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.weight(1f).semantics { heading() }, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.25).sp)
        if (value != null) Text(value, Modifier.weight(0.75f), textAlign = TextAlign.End,
            color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
            Text(title, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
                color = if (enabled) palette.onSurface else palette.onSurfaceVariant)
            if (value != null) Text(value, fontSize = 13.sp, lineHeight = 18.sp,
                color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
        }
        if (action != null) Mark("chevron", Modifier.size(15.dp), palette.outline)
    }
    HorizontalDivider(color = palette.outlineVariant)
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
    HorizontalDivider(color = palette.outlineVariant)
}

@Composable internal fun Selector(
    titles: List<String>, active: Int, icons: List<String> = emptyList(),
    enabled: List<Boolean> = List(titles.size) { true }, select: (Int) -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(9.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(palette.surfaceVariant).padding(3.dp).selectableGroup(),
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
                .clip(RoundedCornerShape(6.dp))
                .background(if (selected) palette.primaryContainer else Color.Transparent)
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
    Button(onClick = action, modifier = modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(7.dp)) { Text(label) }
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
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.widthIn(max = 470.dp).fillMaxWidth().imePadding()) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text(title, fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold,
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

@Composable
internal fun Battery(label: String, percentage: Int?, modifier: Modifier = Modifier) {
    val palette = MaterialTheme.colorScheme
    Column(modifier.padding(horizontal = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(percentage?.let { "$it%" } ?: "—", color = palette.onSurface, fontFamily = FontFamily.Monospace,
            fontSize = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.8).sp)
        Text(label, color = palette.onSurfaceVariant, fontSize = 12.sp)
        if (percentage == null) Text("Unavailable", color = palette.onSurfaceVariant, fontSize = 10.sp)
        Spacer(Modifier.height(7.dp))
        Canvas(Modifier.width(54.dp).height(3.dp).semantics {
            if (percentage == null) contentDescription = "$label battery unavailable"
        }) {
            drawRoundRect(palette.outlineVariant, cornerRadius = CornerRadius(2.dp.toPx()))
            if (percentage != null && percentage > 0) drawRoundRect(palette.primary,
                size = Size(size.width * percentage / 100f, size.height), cornerRadius = CornerRadius(2.dp.toPx()))
        }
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

@Composable internal fun EarbudPortrait(modifier: Modifier = Modifier) {
    val palette = MaterialTheme.colorScheme
    Canvas(modifier.clearAndSetSemantics {}) {
        val cx = size.width / 2f
        val cy = size.height * 0.48f
        val unit = size.height / 165f
        val ellipse = Size(248f * unit, 136f * unit)
        drawOval(palette.surfaceVariant.copy(alpha = 0.6f),
            Offset(cx - ellipse.width / 2, cy - ellipse.height / 2), ellipse)
        drawOval(palette.outlineVariant.copy(alpha = 0.65f),
            Offset(cx - ellipse.width / 2, cy - ellipse.height / 2), ellipse, style = Stroke(unit))
        drawOval(palette.outlineVariant,
            Offset(cx - 107f * unit, cy - 50f * unit), Size(214f * unit, 100f * unit), style = Stroke(0.55f * unit))
        drawLine(palette.outlineVariant, Offset(cx - 129f * unit, cy), Offset(cx + 129f * unit, cy), 0.6f * unit)
        for (side in listOf(-1, 1)) {
            translate(cx + side * 43f * unit, cy + if (side > 0) 9f * unit else -9f * unit) {
                rotate(side * 23f, Offset.Zero) {
                    val silhouette = Path().apply {
                        moveTo(-21*unit,-14*unit)
                        cubicTo(-23*unit,-34*unit,2*unit,-43*unit,20*unit,-29*unit)
                        cubicTo(34*unit,-17*unit,29*unit,1*unit,15*unit,8*unit)
                        lineTo(13*unit,51*unit)
                        cubicTo(12*unit,65*unit,-9*unit,66*unit,-10*unit,52*unit)
                        lineTo(-11*unit,11*unit)
                        cubicTo(-17*unit,5*unit,-22*unit,-4*unit,-21*unit,-14*unit)
                        close()
                    }
                    drawPath(silhouette, Brush.linearGradient(
                        listOf(Color(0xff827568),Color(0xff393435),Color(0xff201d1e)),
                        Offset(-23*unit,-35*unit), Offset(30*unit,63*unit)))
                    drawPath(silhouette, Color(0xff2c2525), style = Stroke(1.1f*unit))
                    drawOval(Color(0xff221e20), Offset(-17*unit,-29*unit), Size(29*unit,25*unit))
                    drawOval(Color(0xffac9a87), Offset(-17*unit,-29*unit), Size(29*unit,25*unit), style = Stroke(0.9f*unit))
                    drawOval(Color(0xff151414), Offset(-12*unit,-23*unit), Size(18*unit,13*unit))
                    drawLine(Color(0xffac9a87), Offset(7*unit,13*unit), Offset(6*unit,48*unit), 1.1f*unit, StrokeCap.Round)
                    drawLine(Color(0xff956a58), Offset(-6*unit,46*unit), Offset(11*unit,46*unit), 1.5f*unit, StrokeCap.Round)
                    drawCircle(Color(0xffc46b50), 1.8f*unit, Offset(0f, 54*unit))
                }
            }
        }
    }
}
