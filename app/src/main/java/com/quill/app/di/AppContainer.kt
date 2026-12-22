package com.quill.app.di

import android.content.Context
import androidx.room.Room
import com.quill.app.data.ExtrasStore
import com.quill.app.data.Repository
import com.quill.app.data.SettingsStore
import com.quill.app.data.db.MIGRATION_1_2
import com.quill.app.data.db.QuillDatabase
import com.quill.app.steps.StepTracker

/** Hand-made dependency holder. Created once by [com.quill.app.QuillApp]. */
class AppContainer(context: Context) {
    private val db = Room.databaseBuilder(context, QuillDatabase::class.java, "quill.db")
        .addMigrations(MIGRATION_1_2)
        .build()
    val repository = Repository(db)
    val settings = SettingsStore(context)
    val stepTracker = StepTracker(context)
    val extras = ExtrasStore(context)
}
