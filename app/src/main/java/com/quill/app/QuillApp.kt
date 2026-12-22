package com.quill.app

import android.app.Application
import com.quill.app.di.AppContainer
import com.quill.app.reminders.Reminders
import com.quill.app.steps.StepWorker

class QuillApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        com.quill.app.watch.WatchStore.init(this)
        com.quill.app.data.ProfileStore.init(this)
        com.quill.app.data.CompeteStore.init(this)
        Reminders.ensureChannels(this)
        Reminders.scheduleAllAsync(this)
        if (container.stepTracker.isSupported) {
            StepWorker.schedule(this)
            com.quill.app.steps.StepService.startIfEnabled(this)
        }
    }
}
