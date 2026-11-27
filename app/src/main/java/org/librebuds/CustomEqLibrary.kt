package org.librebuds

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToInt

/** Local drafts. No device operations are performed by this editor. */
internal class CustomEqLibrary(
    private val context: Context,
    private val preferences: SharedPreferences,
) {
    private data class Profile(val id: String, val name: String, val gains: List<Int>)

    fun open() {
        val profiles = load()
        val names = listOf("New profile") + profiles.map { it.name }
        AlertDialog.Builder(context)
            .setTitle("Customizable EQ · Local profiles")
            .setItems(names.toTypedArray()) { _, position -> edit(profiles.getOrNull(position - 1)) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun edit(profile: Profile?) {
        val gains = (profile?.gains ?: List(frequencies.size) { 0 }).toIntArray()
        val name = EditText(context).apply {
            hint = "Profile name"
            setSingleLine()
            setText(profile?.name.orEmpty())
        }
        val hint = TextView(context).apply {
            text = "Draft stored on this phone. Applying custom filters to the earbuds is pending verification."
        }
        val band = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item,
                frequencies.map { "$it Hz" })
            contentDescription = "Frequency band"
        }
        val slider = SeekBar(context).apply {
            min = -6
            max = 6
            contentDescription = "Band gain in decibels"
        }
        val value = TextView(context)
        fun showBand(index: Int) {
            slider.progress = gains[index]
            value.text = "${frequencies[index]} Hz · ${gains[index]} dB"
        }
        val graph = GainGraph(context, gains) { index ->
            band.setSelection(index)
            showBand(index)
        }
        band.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                showBand(position)
            }
        }
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val index = band.selectedItemPosition.coerceAtLeast(0)
                gains[index] = progress
                showBand(index)
                graph.invalidate()
            }
        })
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
            addView(hint)
            addView(name)
            addView(graph, LinearLayout.LayoutParams(-1, dp(176)))
            addView(band)
            addView(value)
            addView(slider)
            addView(Button(context).apply {
                text = context.getString(R.string.eq_reset_flat)
                setOnClickListener {
                    gains.fill(0)
                    showBand(band.selectedItemPosition.coerceAtLeast(0))
                    graph.invalidate()
                }
            })
        }
        val builder = AlertDialog.Builder(context).setTitle("Custom EQ profile")
            .setView(android.widget.ScrollView(context).apply { addView(body) })
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
        if (profile != null) builder.setNeutralButton("Delete") { _, _ ->
            AlertDialog.Builder(context).setTitle("Delete ${profile.name}?")
                .setPositiveButton("Delete") { _, _ -> save(load().filterNot { it.id == profile.id }); open() }
                .setNegativeButton("Cancel") { _, _ -> open() }.show()
        }
        val dialog = builder.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val title = name.text.toString().trim().take(48)
            if (title.isEmpty()) {
                name.error = "Enter a profile name"
                return@setOnClickListener
            }
            val updated = Profile(profile?.id ?: UUID.randomUUID().toString(), title, gains.toList())
            val all = load().toMutableList()
            val index = all.indexOfFirst { it.id == updated.id }
            if (index < 0) all.add(updated) else all[index] = updated
            save(all)
            dialog.dismiss()
            open()
        }
        showBand(0)
    }

    private fun load(): List<Profile> = try {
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

    private fun dp(value: Int) = (context.resources.displayMetrics.density * value).roundToInt()

    private class GainGraph(context: Context, private val gains: IntArray, val update: (Int) -> Unit) :
        View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val muted = context.getColor(R.color.muted)
        private val accent = context.getColor(R.color.primary)
        private val density = resources.displayMetrics.density
        private val left get() = 32 * density
        private val top get() = 14 * density
        private val span get() = (width - left - 12 * density).coerceAtLeast(1f)
        private val depth get() = (height - top - 25 * density).coerceAtLeast(1f)
        private var dragged = 0

        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            paint.textSize = 11 * density
            paint.color = muted
            for (db in -6..6 step 3) {
                val y = y(db)
                canvas.drawText(if (db > 0) "+$db" else "$db", 0f, y + 4 * density, paint)
                canvas.drawLine(left, y, left + span, y, paint)
            }
            frequencies.forEachIndexed { index, hz ->
                val text = if (hz >= 1000) "${hz / 1000}k" else hz.toString()
                canvas.drawText(text, x(index) - paint.measureText(text) / 2, height - 5 * density, paint)
            }
            paint.color = accent
            paint.strokeWidth = 2 * density
            for (index in 1 until gains.size) {
                canvas.drawLine(x(index - 1), y(gains[index - 1]), x(index), y(gains[index]), paint)
            }
            gains.forEachIndexed { index, gain ->
                canvas.drawCircle(x(index), y(gain), 5 * density, paint)
            }
            paint.strokeWidth = 1f
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent.requestDisallowInterceptTouchEvent(true)
                    dragged = ((event.x - left) / span * (gains.size - 1)).roundToInt()
                        .coerceIn(gains.indices)
                }
                MotionEvent.ACTION_MOVE -> Unit
                MotionEvent.ACTION_UP -> {
                    parent.requestDisallowInterceptTouchEvent(false)
                    performClick()
                }
                MotionEvent.ACTION_CANCEL -> {
                    parent.requestDisallowInterceptTouchEvent(false)
                    return true
                }
                else -> return super.onTouchEvent(event)
            }
            gains[dragged] = (6 - (event.y - top) / depth * 12).roundToInt().coerceIn(-6, 6)
            update(dragged)
            invalidate()
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }

        private fun x(index: Int) = left + span * index / (gains.size - 1)
        private fun y(db: Int) = top + depth * (6 - db) / 12
    }

    companion object {
        private val frequencies = listOf(100, 200, 400, 800, 1000, 3000, 6000, 10000)
    }
}
