package com.quill.app.watch

import android.content.Context
import com.quill.app.util.todayEpochDay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One heart-rate reading. */
data class HrSample(val at: Long, val bpm: Int)

/** Everything the app knows from a smart watch (or any band that talks to Health Connect or Bluetooth). */
data class WatchData(
    /** True after the person allowed Health Connect and a sync worked. */
    val hcOn: Boolean = false,
    val lastSync: Long = 0L,
    val steps: Int = 0,
    val kcal: Int = 0,
    val distM: Int = 0,
    val sleepMin: Int = 0,
    val exerciseMin: Int = 0,
    val weightKg: Float = 0f,
    val hrNow: Int = 0,
    val hrAt: Long = 0L,
    val hrMin: Int = 0,
    val hrMax: Int = 0,
    val hrAvg: Int = 0,
    val samples: List<HrSample> = emptyList(),
    val bleName: String = "",
    val bleAddress: String = "",
) {
    val hasAny: Boolean get() = hcOn || hrNow > 0 || bleAddress.isNotBlank()
}

/**
 * Small store for the watch numbers. Today's values are replaced on every sync, so nothing here grows over
 * time (the heart-rate chart keeps at most 300 points). Lives in private preferences only.
 */
object WatchStore {
    private const val PREFS = "quill_watch"
    private const val MAX_SAMPLES = 300
    private val _data = MutableStateFlow(WatchData())
    val data: StateFlow<WatchData> = _data.asStateFlow()
    @Volatile private var loaded = false

    @Synchronized
    fun init(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = todayEpochDay()
        val sameDay = p.getLong("day", -1L) == today
        val samples = if (sameDay) decode(p.getString("samples", "") ?: "") else emptyList()
        _data.value = WatchData(
            hcOn = p.getBoolean("hcOn", false),
            lastSync = p.getLong("lastSync", 0L),
            steps = if (sameDay) p.getInt("steps", 0) else 0,
            kcal = if (sameDay) p.getInt("kcal", 0) else 0,
            distM = if (sameDay) p.getInt("distM", 0) else 0,
            sleepMin = if (sameDay) p.getInt("sleepMin", 0) else 0,
            exerciseMin = if (sameDay) p.getInt("exMin", 0) else 0,
            weightKg = p.getFloat("weightKg", 0f),
            hrNow = if (sameDay) p.getInt("hrNow", 0) else 0,
            hrAt = if (sameDay) p.getLong("hrAt", 0L) else 0L,
            hrMin = if (sameDay) p.getInt("hrMin", 0) else 0,
            hrMax = if (sameDay) p.getInt("hrMax", 0) else 0,
            hrAvg = if (sameDay) p.getInt("hrAvg", 0) else 0,
            samples = samples,
            bleName = p.getString("bleName", "") ?: "",
            bleAddress = p.getString("bleAddress", "") ?: "",
        )
    }

    private fun decode(text: String): List<HrSample> = text.split(";").mapNotNull {
        val a = it.split(":")
        val t = a.getOrNull(0)?.toLongOrNull()
        val b = a.getOrNull(1)?.toIntOrNull()
        if (t != null && b != null) HrSample(t, b) else null
    }

    private fun save(ctx: Context, d: WatchData) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("day", todayEpochDay())
            .putBoolean("hcOn", d.hcOn)
            .putLong("lastSync", d.lastSync)
            .putInt("steps", d.steps)
            .putInt("kcal", d.kcal)
            .putInt("distM", d.distM)
            .putInt("sleepMin", d.sleepMin)
            .putInt("exMin", d.exerciseMin)
            .putFloat("weightKg", d.weightKg)
            .putInt("hrNow", d.hrNow)
            .putLong("hrAt", d.hrAt)
            .putInt("hrMin", d.hrMin)
            .putInt("hrMax", d.hrMax)
            .putInt("hrAvg", d.hrAvg)
            .putString("samples", d.samples.joinToString(";") { "${it.at}:${it.bpm}" })
            .putString("bleName", d.bleName)
            .putString("bleAddress", d.bleAddress)
            .apply()
    }

    /** Result of a Health Connect read. Zero means "nothing reported", so the old value is kept for the day. */
    @Synchronized
    fun applyHealthConnect(
        ctx: Context,
        steps: Int,
        kcal: Int,
        distM: Int,
        sleepMin: Int,
        exerciseMin: Int,
        weightKg: Float,
        hr: List<HrSample>,
    ) {
        val cur = _data.value
        val keepHr = hr.isEmpty()
        val bpms = hr.map { it.bpm }
        val step = if (hr.size > MAX_SAMPLES) (hr.size + MAX_SAMPLES - 1) / MAX_SAMPLES else 1
        val shown = if (keepHr) cur.samples else hr.filterIndexed { i, _ -> i % step == 0 || i == hr.lastIndex }
        val next = cur.copy(
            hcOn = true,
            lastSync = System.currentTimeMillis(),
            steps = steps,
            kcal = kcal,
            distM = distM,
            sleepMin = sleepMin,
            exerciseMin = exerciseMin,
            weightKg = if (weightKg > 0f) weightKg else cur.weightKg,
            hrNow = if (keepHr) cur.hrNow else hr.last().bpm,
            hrAt = if (keepHr) cur.hrAt else hr.last().at,
            hrMin = if (keepHr) cur.hrMin else bpms.min(),
            hrMax = if (keepHr) cur.hrMax else bpms.max(),
            hrAvg = if (keepHr) cur.hrAvg else bpms.average().toInt(),
            samples = shown,
        )
        _data.value = next
        save(ctx, next)
    }

    /** A live heart-rate value from a Bluetooth band. Saved at most every 10 seconds. */
    @Synchronized
    fun addLiveHr(ctx: Context, bpm: Int) {
        if (bpm !in 30..230) return
        val now = System.currentTimeMillis()
        val cur = _data.value
        val last = cur.samples.lastOrNull()
        val add = last == null || now - last.at >= 10_000L
        val list = if (add) (cur.samples + HrSample(now, bpm)).takeLast(MAX_SAMPLES) else cur.samples
        val all = list.map { it.bpm }
        val next = cur.copy(
            hrNow = bpm,
            hrAt = now,
            hrMin = all.minOrNull() ?: bpm,
            hrMax = all.maxOrNull() ?: bpm,
            hrAvg = if (all.isEmpty()) bpm else all.average().toInt(),
            samples = list,
        )
        _data.value = next
        if (add) save(ctx, next)
    }

    @Synchronized
    fun setBle(ctx: Context, name: String, address: String) {
        val next = _data.value.copy(bleName = name, bleAddress = address)
        _data.value = next
        save(ctx, next)
    }

    @Synchronized
    fun setHcOff(ctx: Context) {
        val next = _data.value.copy(hcOn = false)
        _data.value = next
        save(ctx, next)
    }
}
