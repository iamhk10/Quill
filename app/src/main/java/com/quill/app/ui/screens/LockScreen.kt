package com.quill.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.quill.app.R
import com.quill.app.data.AppLock
import com.quill.app.data.AppLockState
import com.quill.app.ui.components.appBackground
import com.quill.app.ui.components.bounceClick
import com.quill.app.ui.components.liquidGlass
import com.quill.app.ui.theme.LocalIsDark
import kotlinx.coroutines.delay

/** How long Quill may stay in the background before it asks for the secret code again. */
private const val RELOCK_AFTER_MS = 30_000L

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Shows [content] only when no secret code is set or the right one was typed. While a code is set the window is
 * also hidden from the recent-apps list and from screenshots.
 */
@Composable
fun LockGate(content: @Composable () -> Unit) {
    val ctx = LocalContext.current

    DisposableEffect(ctx) {
        val lifecycle = (ctx as? LifecycleOwner)?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> AppLockState.leftAt = SystemClock.elapsedRealtime()
                Lifecycle.Event.ON_START -> {
                    val left = AppLockState.leftAt
                    if (AppLockState.enabled && left > 0L && SystemClock.elapsedRealtime() - left > RELOCK_AFTER_MS) {
                        AppLockState.unlocked = false
                    }
                }
                else -> {}
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    val secure = AppLockState.enabled
    DisposableEffect(secure) {
        val window = ctx.findActivity()?.window
        if (secure) window?.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { }
    }

    if (!AppLockState.enabled || AppLockState.unlocked) {
        content()
    } else {
        LockScreen(onUnlocked = { AppLockState.unlocked = true })
    }
}

@Composable
private fun LockScreen(onUnlocked: () -> Unit) {
    val ctx = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val len = remember { AppLock.codeLength(ctx) }
    var entered by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var waitMs by remember { mutableLongStateOf(AppLock.remainingLockMs(ctx)) }
    var forgot by remember { mutableStateOf(false) }

    // While the keypad is locked, count the wait down once a second.
    LaunchedEffect(waitMs > 0L) {
        while (waitMs > 0L) {
            delay(500)
            waitMs = AppLock.remainingLockMs(ctx)
        }
        if (message?.startsWith("Too many") == true) message = null
    }

    fun press(digit: String) {
        if (waitMs > 0L || entered.length >= len) return
        entered += digit
        message = null
        if (entered.length == len) {
            if (AppLock.verify(ctx, entered)) {
                onUnlocked()
            } else {
                entered = ""
                waitMs = AppLock.remainingLockMs(ctx)
                message = if (waitMs > 0L) {
                    "Too many wrong tries. Wait ${(waitMs + 999) / 1000} s."
                } else {
                    val left = AppLock.triesLeft(ctx)
                    "Wrong secret code" + if (left in 1..3) ". $left tries left." else "."
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().appBackground()) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painterResource(R.drawable.logo_full),
                contentDescription = "Quill",
                modifier = Modifier.size(84.dp).clip(RoundedCornerShape(22.dp)),
            )
            Spacer(Modifier.height(16.dp))
            Text("Quill", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = scheme.onBackground)
            Text(
                "Enter your secret code",
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(len) { i ->
                    val filled = i < entered.length
                    Box(
                        Modifier
                            .size(16.dp)
                            .background(if (filled) scheme.primary else Color.Transparent, CircleShape)
                            .background(scheme.onSurface.copy(alpha = if (filled) 0f else 0.14f), CircleShape),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                message ?: " ",
                color = scheme.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.height(22.dp),
            )
            Spacer(Modifier.height(14.dp))
            val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                rows.forEach { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        r.forEach { d -> Key(d) { press(d) } }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Spacer(Modifier.size(KEY_SIZE))
                    Key("0") { press("0") }
                    Box(
                        Modifier.size(KEY_SIZE).bounceClick { if (entered.isNotEmpty()) entered = entered.dropLast(1) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Backspace, "Delete", tint = scheme.onSurfaceVariant, modifier = Modifier.size(26.dp))
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            TextButton(onClick = { forgot = true }) { Text("Forgot secret code?") }
        }
    }

    if (forgot) RecoveryDialog(onDismiss = { forgot = false }, onReset = { forgot = false; onUnlocked() })
}

private val KEY_SIZE = 74.dp

@Composable
private fun Key(label: String, onClick: () -> Unit) {
    val dark = LocalIsDark.current
    Box(
        Modifier
            .size(KEY_SIZE)
            .bounceClick(onClick)
            .liquidGlass(CircleShape, Color.White.copy(alpha = if (dark) 0.07f else 0.50f), blurred = false),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 28.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun RecoveryDialog(onDismiss: () -> Unit, onReset: () -> Unit) {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recovery key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Type the recovery key you were shown when you set the secret code. The code will be removed and Quill opens. You can set a new one in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it.take(20); error = null },
                    singleLine = true,
                    label = { Text("ABCD-EFGH-JKMN") },
                    isError = error != null,
                    supportingText = { if (error != null) Text(error ?: "") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (AppLock.resetWithRecovery(ctx, key)) onReset() else error = "That is not the right recovery key."
            }) { Text("Remove code") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Keyboard options for typing a secret code in a text field. */
internal val CodeKeyboard = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
internal val CodeMask = PasswordVisualTransformation()
