package com.quill.app.data

import com.quill.app.data.db.MoodLogEntity
import com.quill.app.data.db.SleepLogEntity
import com.quill.app.data.db.WaterLogEntity
import com.quill.app.data.db.WeightLogEntity
import com.quill.app.run.RunRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** All daily numbers and every saved run as plain CSV, for Excel or Google Sheets. */
object CsvExport {
    fun build(
        steps: Map<Long, Int>,
        water: List<WaterLogEntity>,
        weights: List<WeightLogEntity>,
        sleep: List<SleepLogEntity>,
        moods: List<MoodLogEntity>,
        focus: Map<Long, Int>,
        breath: Map<Long, Int>,
        runs: List<RunRecord>,
    ): String {
        val waterBy = water.groupBy { it.day }.mapValues { e -> e.value.sumOf { it.ml } }
        val wBy = weights.associate { it.day to it.kg }
        val sBy = sleep.associate { it.day to it.minutes }
        val mBy = moods.associate { it.day to it.mood }
        val days = (steps.keys + waterBy.keys + wBy.keys + sBy.keys + mBy.keys + focus.keys + breath.keys).sorted()
        val sb = StringBuilder("date,steps,water_ml,weight_kg,sleep_min,mood_1_to_5,focus_min,breathing_sessions\n")
        for (d in days) {
            sb.append(LocalDate.ofEpochDay(d)).append(',')
                .append(steps[d] ?: "").append(',')
                .append(waterBy[d] ?: "").append(',')
                .append(wBy[d]?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
                .append(sBy[d] ?: "").append(',')
                .append(mBy[d] ?: "").append(',')
                .append(focus[d] ?: "").append(',')
                .append(breath[d] ?: "").append('\n')
        }
        sb.append("\nstart,type,distance_km,duration_min,avg_speed_kmh,max_speed_kmh,calories\n")
        for (r in runs.sortedBy { it.startedAt }) {
            val type = if (r.cycle) "ride" else if (r.walk) "walk" else "run"
            val start = Instant.ofEpochMilli(r.startedAt).atZone(ZoneId.systemDefault()).toLocalDateTime().withNano(0)
            sb.append(start).append(',').append(type).append(',')
                .append(String.format(Locale.US, "%.2f", r.distanceM / 1000f)).append(',')
                .append(String.format(Locale.US, "%.1f", r.durationSec / 60f)).append(',')
                .append(String.format(Locale.US, "%.1f", r.avgSpeedMs * 3.6f)).append(',')
                .append(String.format(Locale.US, "%.1f", r.maxSpeedMs * 3.6f)).append(',')
                .append(r.calories).append('\n')
        }
        return sb.toString()
    }
}
