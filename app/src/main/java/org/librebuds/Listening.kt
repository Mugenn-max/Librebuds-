package org.librebuds

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable internal fun OptionLink(value: String, label: String, enabled: Boolean, action: () -> Unit) {
    Row(Modifier.heightIn(min = 44.dp)
        .clickable(enabled = enabled, role = Role.Button, onClick = action)
        .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
        val tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        Text(value, fontSize = 12.sp, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false))
        if (enabled) Text(" ⌄", color = tint)
    }
}

@Composable internal fun HomeHeading(title: String, trailing: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontFamily = DisplayTokens.display, fontSize = 22.sp, lineHeight = 25.sp,
            modifier = Modifier.semantics { heading() })
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End, content = trailing)
    }
}

@Composable internal fun HomeTabs(section: Section, navigate: (Section) -> Unit) {
    val colors = MaterialTheme.colorScheme
    HorizontalDivider(thickness = DisplayTokens.stroke, color = colors.outlineVariant)
    Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().height(66.dp).selectableGroup()) {
        for (item in listOf(Section.HOME, Section.GESTURES, Section.DEVICE)) {
            val selected = item == section
            val tint = if (selected) colors.primary else colors.onSurfaceVariant
            Column(Modifier.weight(1f).fillMaxHeight()
                .selectable(selected = selected, role = Role.Tab) { if (!selected) navigate(item) }
                .semantics { if (item == Section.DEVICE) contentDescription = "Device settings" },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                Mark(item.name.lowercase(), Modifier.size(21.dp), tint)
                Text(item.title, style = DisplayTokens.small, color = tint)
            }
        }
    }
}

// Sample each perimeter by distance so curved edges keep a consistent dot spacing.
// Interior dots use a separate grid, inset from every edge and seam.
private class DotArtwork {
    data class Dot(val x: Float, val y: Float, val brightness: Float)
    val dots = mutableListOf<Dot>()

    fun surface(width: Int, height: Int, shade: (Float, Float) -> Float,
                outline: android.graphics.Path.() -> Unit) {
        val path = android.graphics.Path().apply(outline).apply { close() }
        val measure = android.graphics.PathMeasure(path, true)
        val count = (measure.length / 3f).roundToInt()
        val point = FloatArray(2)
        repeat(count) { i ->
            measure.getPosTan(i * measure.length / count, point, null)
            dots += Dot(point[0], point[1], .98f)
        }
        val region = android.graphics.Region()
        region.setPath(path, android.graphics.Region(-width, -height, width, height))
        for (y in -height..height step 3) for (x in -width..width step 3) {
            if (!region.contains(x, y)) continue
            if (dots.any { val dx = it.x - x; val dy = it.y - y; dx * dx + dy * dy < 7.3f }) continue
            val light = shade(x.toFloat(), y.toFloat())
            if (light > 0f) dots += Dot(x.toFloat(), y.toFloat(), light.coerceIn(.28f, .92f))
        }
    }
}

private val earbudArt by lazy {
    DotArtwork().apply {
        surface(36, 39, { x, y ->
            val vent = y + 21 - .38f * (x + 6)
            when {
                x in -12f..0f && kotlin.math.abs(vent) < 2f -> 0f
                y > 5 -> .82f - .029f * (x + 21 + .43f * (y - 10))
                else -> .55f - .015f * y - .007f * x
            }
        }) {
            moveTo(16f, -19f)
            cubicTo(7f, -37f, -18f, -37f, -24f, -18f)
            cubicTo(-28f, -6f, -19f, -4f, -23f, 7f)
            lineTo(-31f, 26f)
            cubicTo(-35f, 37f, -20f, 42f, -15f, 32f)
            lineTo(-7f, 14f)
            cubicTo(-3f, 5f, 1f, 10f, 9f, 6f)
            cubicTo(7f, -3f, 10f, -12f, 16f, -19f)
        }
        surface(36, 21, { x, y ->
            if (x > 27 + .32f * -y) 0f else .64f - .024f * y
        }) {
            moveTo(20f, -17f)
            cubicTo(26f, -16f, 32f, -12f, 33f, -7f)
            cubicTo(33f, 2f, 27f, 12f, 22f, 12f)
            cubicTo(17f, 12f, 14f, 10f, 13f, 7f)
            cubicTo(11f, 0f, 15f, -12f, 20f, -17f)
        }
    }
}

private val caseArt by lazy {
    DotArtwork().apply {
        surface(54, 39, { x, y -> .42f - .015f * y - .003f * x }) {
            moveTo(-52f, -8f)
            cubicTo(-50f, -30f, -36f, -36f, -15f, -36f)
            lineTo(15f, -36f)
            cubicTo(36f, -36f, 50f, -30f, 52f, -8f)
            lineTo(16f, -8f)
            cubicTo(10f, -8f, 14f, -4f, 7f, -4f)
            lineTo(-7f, -4f)
            cubicTo(-14f, -4f, -10f, -8f, -16f, -8f)
        }
        surface(54, 39, { x, y ->
            if (x*x + (y-10)*(y-10) < 35f) 0f
            else .57f - .009f * y - .002f * x + .00008f * x*x
        }) {
            moveTo(-52f, -3f)
            lineTo(-16f, -3f)
            cubicTo(-12f, -3f, -14f, 1f, -7f, 1f)
            lineTo(7f, 1f)
            cubicTo(14f, 1f, 12f, -3f, 16f, -3f)
            lineTo(52f, -3f)
            cubicTo(53f, 25f, 44f, 36f, 17f, 36f)
            lineTo(-17f, 36f)
            cubicTo(-44f, 36f, -53f, 25f, -52f, -3f)
        }
    }
}

@Composable private fun BatteryArtwork(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier.semantics { contentDescription = "Left earbud, charging case and right earbud" }) {
        val scale = minOf(size.width / 320f, size.height / 86f, 1.22.dp.toPx())
        val baseline = center.y
        fun render(art: DotArtwork, origin: Float, direction: Int = 1) {
            for (dot in art.dots) {
                val at = Offset(origin + direction * dot.x * scale, baseline + dot.y * scale)
                drawCircle(colors.onBackground, scale * 1.07f, at, alpha = dot.brightness)
            }
        }
        render(earbudArt, size.width / 6)
        render(caseArt, center.x)
        render(earbudArt, size.width * 5 / 6, -1)
        drawCircle(colors.primary, scale * 2.5f, Offset(center.x, baseline + 10 * scale))
    }
}

@Composable internal fun EarbudOverview(data: ScreenState, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    val b = data.batteries
    val levels = listOf("Left" to b.left, "Case" to b.case, "Right" to b.right)
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(data.deviceName ?: "Earbuds", style = DisplayTokens.small, color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().weight(1f)
            .semantics { contentDescription = "Battery overview" }) { page ->
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (page == 0) {
                    BatteryArtwork(Modifier.fillMaxWidth().weight(1f, fill = false).height(146.dp))
                }
                val compact = LocalConfiguration.current.screenWidthDp < 360
                Row(Modifier.fillMaxWidth()) {
                    for ((label, value) in levels) {
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {},
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            val docked = when (label) {
                                "Left" -> b.inCase(Earbud.LEFT)
                                "Right" -> b.inCase(Earbud.RIGHT)
                                else -> false
                            }
                            Text(if (docked) "In case" else value?.let { "$it%" } ?: "—", fontFamily = DisplayTokens.display,
                                fontSize = when { docked -> if (compact) 16.sp else 19.sp; page == 0 -> 22.sp; compact -> 30.sp; else -> 38.sp },
                                lineHeight = if (page == 0) 26.sp else 46.sp, maxLines = 1,
                                modifier = Modifier.semantics { if (value == null) contentDescription = "Unavailable" })
                            Text(label, color = colors.onSurfaceVariant, style = DisplayTokens.small)
                        }
                    }
                }
            }
        }
        Row(Modifier.height(40.dp).clickable(
            onClickLabel = if (pager.currentPage == 0) "Show battery numbers only" else "Show earbuds",
            role = Role.Button
        ) { scope.launch { pager.animateScrollToPage(1 - pager.currentPage) } }
            .semantics {
                contentDescription = "Battery view"
                stateDescription = if (pager.currentPage == 0) "Illustrated" else "Numbers only"
            }.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(2) { index ->
                Box(Modifier.size(6.dp).background(
                    if (pager.currentPage == index) colors.primary else colors.outlineVariant, CircleShape))
            }
        }
    }
}

@Composable internal fun NoiseControl(active: Int, enabled: List<Boolean>, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val labels = listOf("Off", "Transparency", "Adaptive", "ANC")
    var preview by remember(enabled) { mutableStateOf<Int?>(null) }
    val selected by rememberUpdatedState(onSelect)
    val roomy = LocalConfiguration.current.screenHeightDp >= 720
    BoxWithConstraints(Modifier.fillMaxWidth().height(if (roomy) 102.dp else 83.dp).selectableGroup()
        .pointerInput(enabled, active) {
            if (enabled.none { it }) return@pointerInput
            fun index(x: Float) = (x * 4 / size.width).toInt().coerceIn(0,3)
            detectHorizontalDragGestures(
                onDragStart = { preview = index(it.x) },
                onDragCancel = { preview = null },
                onDragEnd = {
                    val next = preview
                    preview = null
                    if (next != null && next != active && enabled[next]) selected(next)
                }
            ) { change, _ -> preview = index(change.position.x) }
        }) {
        val small = maxWidth < 328.dp
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { index, label ->
                val focused = (preview ?: active) == index
                val tint = if (focused) colors.primary else colors.onSurfaceVariant
                Column(Modifier.weight(1f).fillMaxHeight()
                    .selectable(selected = active == index, enabled = enabled[index], role = Role.RadioButton) { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(Modifier.size(if (roomy) 60.dp else 49.dp)) {
                        val u = size.width / 49
                        if (focused) {
                            for (r in 1..6) drawCircle(tint.copy(alpha = .04f), (16+r)*u)
                            drawCircle(tint,18*u,style = Stroke(1.4f*u))
                        } else drawCircle(colors.outlineVariant,18*u,style = Stroke(u))
                        fun line(x: Int,y: Int,a: Int,b: Int) = drawLine(tint, center+Offset(x*u,y*u),
                            center+Offset(a*u,b*u),1.65f*u,StrokeCap.Round)
                        when(index) {
                            0 -> { drawArc(tint,-62f,304f,false,center-Offset(8*u,8*u),Size(16*u,16*u),
                                style = Stroke(1.65f*u,cap = StrokeCap.Round)); line(0,-10,0,-2) }
                            1 -> for (i in listOf(-1,1)) {
                                line(i*3,0,i*10,0); line(i*10,0,i*6,-4); line(i*10,0,i*6,4)
                            }
                            2 -> for ((x,h) in listOf(-8 to 3,-4 to 6,0 to 10,4 to 5,8 to 2)) line(x,-h,x,h)
                            3 -> { drawCircle(tint,8*u,style = Stroke(1.6f*u)); line(-7,7,7,-7) }
                        }
                    }
                    Text(label, fontSize = if (small) 9.sp else 11.sp, color = if (focused) tint else colors.onBackground,
                        textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }
}
