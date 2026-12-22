package com.quill.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A habit. [days] is a weekday bit mask: Monday = 1, Tuesday = 2 ... Sunday = 64 (127 = every day). */
@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String,
    val colorIndex: Int,
    val days: Int,
    /** Reminder time as minutes after midnight, or -1 for none. Used by reminders. */
    val reminderMin: Int = -1,
    val archived: Boolean = false,
    val createdAt: Long,
    val sortOrder: Int = 0,
)

/** One row = the habit was done on [day] (epoch day). */
@Entity(tableName = "habit_logs", primaryKeys = ["habitId", "day"], indices = [Index("day")])
data class HabitLogEntity(
    val habitId: Long,
    val day: Long,
)

const val KIND_REPS = 0
const val KIND_TIME = 1

/** An exercise. [kind] 0 counts reps, 1 counts seconds. [dailyGoal] is reps or seconds per day. */
@Entity(tableName = "exercises")
data class ExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: Int,
    val icon: String,
    val dailyGoal: Int,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
)

/** One saved set (reps) or one timed session (seconds). */
@Entity(tableName = "exercise_logs", indices = [Index("day"), Index("exerciseId")])
data class ExerciseLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val exerciseId: Long,
    val day: Long,
    val amount: Int,
    val createdAt: Long,
)

@Entity(tableName = "water_logs", indices = [Index("day")])
data class WaterLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val day: Long,
    val ml: Int,
    val createdAt: Long,
)

/** Sleep for the night ending on [day]. [quality] is 1..5 stars, 0 = not rated. */
@Entity(tableName = "sleep_logs")
data class SleepLogEntity(
    @PrimaryKey val day: Long,
    val minutes: Int,
    val quality: Int,
)

/** Body weight on [day], always stored in kilograms. */
@Entity(tableName = "weight_logs")
data class WeightLogEntity(
    @PrimaryKey val day: Long,
    val kg: Float,
)

/** Mood on [day]: 1 (awful) .. 5 (great), with an optional note. */
@Entity(tableName = "mood_logs")
data class MoodLogEntity(
    @PrimaryKey val day: Long,
    val mood: Int,
    val note: String,
)
