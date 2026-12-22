package com.quill.app.steps

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Brings the step service back if the phone killed it. An alarm survives the app being killed, so
 * every few minutes it wakes [StepWatchdogReceiver], which starts the service again (and with it the
 * next alarm). Without this the count only caught up the next time the app was opened.
 */
object StepWatchdog {
    private const val REQUEST = 7010
    private const val DEFAULT_DELAY_MS = 8 * 60_000L

    private fun pending(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, REQUEST, Intent(ctx, StepWatchdogReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun schedule(ctx: Context, delayMs: Long = DEFAULT_DELAY_MS) {
        try {
            val app = ctx.applicationContext
            val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs, pending(app))
        } catch (_: Exception) {
            // No alarm this time; the 15 minute worker and the app itself still restart the service.
        }
    }

    fun cancel(ctx: Context) {
        try {
            val app = ctx.applicationContext
            (app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(app))
        } catch (_: Exception) {
        }
    }
}

class StepWatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Starts the service when step counting is on, and sets the next alarm either way.
        StepService.startIfEnabled(context.applicationContext)
    }
}
