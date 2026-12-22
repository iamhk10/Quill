package com.quill.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.quill.app.data.AppLock
import com.quill.app.run.RunTracker
import com.quill.app.ui.MainViewModel
import com.quill.app.ui.QuillRoot
import com.quill.app.ui.PendingRoute

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Is a secret code set? Decided before the first frame so nothing flashes behind the lock.
        AppLock.load(this)
        // Only a fresh launch carries a shortcut; after a rotation the route was already handled.
        // A run that is still going (the service keeps tracking while the app is away) takes you straight back to it.
        if (savedInstanceState == null) {
            PendingRoute.route.value = intent?.getStringExtra("route") ?: if (RunTracker.isActive()) "run" else null
        }
        setContent { QuillRoot(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        PendingRoute.route.value = intent.getStringExtra("route")
    }

    override fun onStart() {
        super.onStart()
        vm.startSteps()
    }

    override fun onResume() {
        super.onResume()
        vm.refreshDay()
    }

    override fun onStop() {
        vm.stopSteps()
        super.onStop()
    }
}
