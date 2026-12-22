package com.quill.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.quill.app.data.AppLock
import com.quill.app.data.AppLockState
import com.quill.app.ui.components.MvCard
import com.quill.app.ui.components.SectionTitle
import com.quill.app.ui.components.bounceClick

private const val DLG_NONE = 0
private const val DLG_SET = 1
private const val DLG_CHANGE = 2
private const val DLG_OFF = 3

/** Settings block to turn the secret code on or off and to change it. */
@Composable
fun SecretCodeSettings() {
    val enabled = AppLockState.enabled
    var dialog by remember { mutableIntStateOf(DLG_NONE) }

    SectionTitle("Secret code")
    MvCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Lock Quill with a secret code", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (enabled) "Quill asks for the code every time you open it." else "Off. Anyone who opens Quill can see your data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enabled, onCheckedChange = { dialog = if (it) DLG_SET else DLG_OFF })
            }
            if (enabled) {
                Text(
                    "Change secret code",
                    Modifier.fillMaxWidth().bounceClick { dialog = DLG_CHANGE }.padding(vertical = 10.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                "The code is 4 to 8 digits and stays only on this phone. While it is on, Quill is also hidden in the recent apps list and screenshots are blocked.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    when (dialog) {
        DLG_SET -> CodeDialog(askOld = false, onClose = { dialog = DLG_NONE })
        DLG_CHANGE -> CodeDialog(askOld = true, onClose = { dialog = DLG_NONE })
        DLG_OFF -> TurnOffDialog(onClose = { dialog = DLG_NONE })
    }
}

/** Steps: old code (only when changing), new code, repeat it, then the recovery key. */
@Composable
private fun CodeDialog(askOld: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    // 0 = old code, 1 = new code, 2 = repeat, 3 = recovery key
    var step by remember { mutableIntStateOf(if (askOld) 0 else 1) }
    var text by remember { mutableStateOf("") }
    var firstCode by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var recovery by remember { mutableStateOf("") }

    val title = when (step) {
        0 -> "Enter current code"
        1 -> "Choose a secret code"
        2 -> "Repeat the code"
        else -> "Save your recovery key"
    }

    AlertDialog(
        // The recovery key is shown once, so it cannot be dismissed by accident.
        onDismissRequest = { if (step != 3) onClose() },
        title = { Text(title) },
        text = {
            if (step == 3) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(recovery, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "If you forget the secret code, this key removes it. It is shown only now. Write it down or copy it and keep it somewhere safe.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Quill recovery key", recovery))
                        Toast.makeText(ctx, "Recovery key copied", Toast.LENGTH_SHORT).show()
                    }) { Text("Copy key") }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (step == 1) {
                        Text("Use 4 to 8 digits.", style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { v -> text = v.filter { it.isDigit() }.take(AppLock.MAX_LEN); error = null },
                        singleLine = true,
                        visualTransformation = CodeMask,
                        keyboardOptions = CodeKeyboard,
                        isError = error != null,
                        supportingText = { if (error != null) Text(error ?: "") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when (step) {
                    0 -> if (AppLock.verify(ctx, text)) {
                        text = ""
                        step = 1
                    } else {
                        error = lockedOrWrong(ctx)
                    }
                    1 -> if (text.length < AppLock.MIN_LEN) {
                        error = "Use at least ${AppLock.MIN_LEN} digits."
                    } else {
                        firstCode = text
                        text = ""
                        step = 2
                    }
                    2 -> if (text == firstCode) {
                        recovery = AppLock.setCode(ctx, firstCode)
                        text = ""
                        step = 3
                    } else {
                        error = "The two codes do not match."
                    }
                    else -> onClose()
                }
            }) { Text(if (step == 3) "I saved it" else if (step == 2) "Save" else "Next") }
        },
        dismissButton = { if (step != 3) TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
private fun TurnOffDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Turn off secret code") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Enter the current code to remove the lock.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() }.take(AppLock.MAX_LEN); error = null },
                    singleLine = true,
                    visualTransformation = CodeMask,
                    keyboardOptions = CodeKeyboard,
                    isError = error != null,
                    supportingText = { if (error != null) Text(error ?: "") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (AppLock.verify(ctx, text)) {
                    AppLock.disable(ctx)
                    onClose()
                } else {
                    error = lockedOrWrong(ctx)
                }
            }) { Text("Turn off") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

private fun lockedOrWrong(ctx: Context): String {
    val wait = AppLock.remainingLockMs(ctx)
    return if (wait > 0L) "Too many wrong tries. Wait ${(wait + 999) / 1000} s." else "Wrong secret code."
}
