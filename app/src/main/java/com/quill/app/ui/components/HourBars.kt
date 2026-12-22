package com.quill.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 12-hour label like "6 PM". */
fun hourLabel(h: Int): String {
    val x = ((h % 24) + 24) % 24
    val suffix = if (x < 12) "AM" else "PM"
    val twelve = if (x % 12 == 0) 12 else x % 12
    return "$twelve $suffix"
}

/** Hour of day (0-23) of a millisecond timestamp in the phone's time zone. */
fun hourOf(millis: Long): Int {
    val c = java.util.Calendar.getInstance()
    c.timeInMillis = millis
    return c.get(java.util.Calendar.HOUR_OF_DAY)
}

/** The hour with the largest value, or -1 when everything is zero. */
fun peakHour(values: IntArray): Int {
    var best = -1
    var max = 0
    for (i in values.indices) if (values[i] > max) { max = values[i]; best = i }
    return best
}

/**
 * 24 bars, one per hour of the day. The peak hour is drawn in full colour,
 * the others slightly faded. Labels are shown at 12 AM, 6 AM, 12 PM, 6 PM.
 */
@Composable
fun HourBars(values: IntArray, color: Color, modifier: Modifier = Modifier) {
    val peak = peakHour(values)
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    Column(modifier.fillMaxWidth()) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(110.dp),
        ) {
            val n = 24
            val gap = 3.dp.toPx()
            val bw = (size.width - gap * (n - 1)) / n
            val corner = CornerRadius(bw / 2f, bw / 2f)
            for (i in 0 until n) {
                val x = i * (bw + gap)
                drawRoundRect(track, Offset(x, 0f), Size(bw, size.height), corner)
                val v = if (i < values.size) values[i] else 0
                if (v > 0) {
                    val h = (size.height * v / max).coerceAtLeast(bw)
                    val c = if (i == peak) color else color.copy(alpha = 0.55f)
                    drawRoundRect(c, Offset(x, size.height - h), Size(bw, h), corner)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (l in listOf("12 AM", "6 AM", "12 PM", "6 PM", "11 PM")) {
                Text(
                    l,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
