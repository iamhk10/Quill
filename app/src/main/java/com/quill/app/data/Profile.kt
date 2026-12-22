package com.quill.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** The person's own details. Kept only in private preferences on this phone; never uploaded. It is part of the backup file only when the person saves one. */
data class Profile(
    val name: String = "",
    /** The nice name shown on the hero card. */
    val nickname: String = "",
    /** Date of birth as an epoch day, 0 = not set. */
    val dobDay: Long = 0L,
    val heightCm: Float = 0f,
    val weightKg: Float = 0f,
    /** 0 = not set, 1 = male, 2 = female, 3 = other. */
    val sex: Int = 0,
) {
    val isEmpty: Boolean get() = name.isBlank() && nickname.isBlank() && dobDay == 0L && heightCm <= 0f && weightKg <= 0f
    val shownName: String get() = nickname.ifBlank { name }.ifBlank { "Your name" }
}

object ProfileStore {
    private const val PREFS = "quill_profile"
    private val _profile = MutableStateFlow(Profile())
    val profile: StateFlow<Profile> = _profile.asStateFlow()
    @Volatile private var loaded = false

    @Synchronized
    fun init(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _profile.value = Profile(
            name = p.getString("name", "") ?: "",
            nickname = p.getString("nickname", "") ?: "",
            dobDay = p.getLong("dobDay", 0L),
            heightCm = p.getFloat("heightCm", 0f),
            weightKg = p.getFloat("weightKg", 0f),
            sex = p.getInt("sex", 0),
        )
    }

    /** Saves the profile. A changed height is also written to a small history so reports can show the difference. */
    @Synchronized
    fun save(ctx: Context, next: Profile, today: Long) {
        val app = ctx.applicationContext
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = _profile.value
        val e = p.edit()
            .putString("name", next.name.trim())
            .putString("nickname", next.nickname.trim())
            .putLong("dobDay", next.dobDay)
            .putFloat("heightCm", next.heightCm)
            .putFloat("weightKg", next.weightKg)
            .putInt("sex", next.sex)
        if (next.heightCm > 0f && next.heightCm != old.heightCm) {
            val log = heightLog(app).filter { it.first != today } + (today to next.heightCm)
            val arr = JSONArray()
            log.takeLast(60).forEach { arr.put(JSONObject().put("d", it.first).put("h", it.second.toDouble())) }
            e.putString("heightLog", arr.toString())
        }
        e.apply()
        _profile.value = next.copy(name = next.name.trim(), nickname = next.nickname.trim())
    }

    /** (day, cm) every time the height was changed, oldest first. */
    fun heightLog(ctx: Context): List<Pair<Long, Float>> {
        val text = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("heightLog", null) ?: return emptyList()
        return try {
            val arr = JSONArray(text)
            (0 until arr.length()).map { arr.getJSONObject(it).let { o -> o.getLong("d") to o.getDouble("h").toFloat() } }.sortedBy { it.first }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Puts a profile from a backup in place, together with its height history. */
    @Synchronized
    fun restore(ctx: Context, next: Profile, heights: JSONArray?, today: Long) {
        save(ctx, next, today)
        if (heights != null && heights.length() > 0) {
            ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("heightLog", heights.toString()).apply()
        }
    }

    @Synchronized
    fun clear(ctx: Context) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        _profile.value = Profile()
    }
}
