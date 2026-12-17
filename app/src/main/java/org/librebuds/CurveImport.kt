package org.librebuds

import org.json.JSONObject
import kotlin.math.ln
import kotlin.math.roundToInt

// These are editable samples, not a reconstruction of a parametric DSP chain.
internal fun importCurve(source: String): List<Int> {
    val text = source.trim().removePrefix("\uFEFF").trim()
    val points = if (text.startsWith("{")) {
        val root = JSONObject(text)
        val chain = root.optJSONObject("output") ?: root
        val key = chain.keys().asSequence().first { it.substringBefore('#') == "equalizer" }
        val eq = chain.getJSONObject(key)
        val channel = eq.optJSONObject("left") ?: eq
        val count = eq.optInt("num-bands", 128)
        channel.keys().asSequence().filter { it.startsWith("band") &&
            (it.drop(4).toIntOrNull() ?: Int.MAX_VALUE) in 0 until count
        }.map { channel.getJSONObject(it) }.filter {
            !it.optBoolean("mute") && !it.optString("type").equals("off", true)
        }.map { it.getDouble("frequency") to it.getDouble("gain") }.toList()
    } else {
        val header = Regex("""(?im)^\s*GraphicEQ[ \t]*:""").find(text) ?: error("Missing GraphicEQ")
        val whitespace = Regex("""\s+""")
        text.substring(header.range.last + 1).lineSequence()
            .map { it.substringBefore('#').trim() }
            .takeWhile { ':' !in it }
            .flatMap { it.splitToSequence(';') }.filter { it.isNotBlank() }.take(4097).map {
            val pair = it.trim().split(whitespace)
            require(pair.size == 2)
            pair[0].toDouble() to pair[1].toDouble()
        }.toList()
    }.sortedBy { it.first }
    require(points.size in 1..4096 && points.all { (f, g) -> f in 1.0..192000.0 && g.isFinite() })
    require(points.zipWithNext().all { (a, b) -> a.first < b.first })
    return frequencies.map { hz ->
        val f = hz.toDouble()
        val lo = points.lastOrNull { it.first <= f } ?: points.first()
        val hi = points.firstOrNull { it.first >= f } ?: points.last()
        val fraction = if (lo == hi) 0.0 else ln(f / lo.first) / ln(hi.first / lo.first)
        (lo.second * (1 - fraction) + hi.second * fraction).coerceIn(-6.0, 6.0).roundToInt()
    }
}

internal fun graphicEq(gains: List<Int>) = frequencies.zip(gains)
    .joinToString("; ", prefix = "GraphicEQ: ") { (hz, db) -> "$hz $db" }
