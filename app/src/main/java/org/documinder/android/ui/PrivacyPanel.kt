package org.documinder.android.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.documinder.android.DocuminderApp
import org.documinder.android.reminders.ReminderScheduler
import org.documinder.android.security.PrivacyOptions
import org.documinder.android.security.PrivacySettings

@Composable
internal fun PrivacyPanel(
    app: DocuminderApp,
    options: PrivacyOptions,
    authenticate: (() -> Unit, () -> Unit) -> Unit
) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<BackupTarget?>(null) }
    var busy by remember { mutableStateOf(false) }
    val selectExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> if (uri != null) target = BackupTarget(uri, restoring = false) }
    val selectImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) target = BackupTarget(uri, restoring = true)
    }

    fun change(value: PrivacyOptions) {
        scope.launch {
            try { app.privacy.set(value) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { status = "Couldn’t save privacy settings." }
        }
    }

    Text("Privacy", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("App lock")
        Switch(options.lock, { on ->
            if (on) authenticate({ change(options.copy(lock = true)) }, {
                status = "Set up a device PIN, password, pattern, or biometric to enable app lock."
            }) else change(options.copy(lock = false))
        }, Modifier.semantics { contentDescription = "App lock" })
    }
    if (options.lock) {
        Text("Lock after leaving the app")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrivacySettings.timeouts.forEach { minutes ->
                FilterChip(options.timeoutMinutes == minutes, { change(options.copy(timeoutMinutes = minutes)) }, {
                    Text(if (minutes == 0) "Immediately" else "$minutes min")
                })
            }
        }
        OutlinedButton(onClick = app.privacy::lockNow) { Text("Lock now") }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Block screenshots")
        Switch(options.protectScreen, { change(options.copy(protectScreen = it)) },
            Modifier.semantics { contentDescription = "Block screenshots" })
    }
    Text("Encrypted backup", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    Text("Keep the backup password somewhere safe. You’ll need it to restore on any device.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = !busy, onClick = {
            status = null
            selectExport.launch("documinder-backup.dmnd")
        }) { Text("Export backup") }
        OutlinedButton(enabled = !busy, onClick = {
            status = null
            selectImport.launch(arrayOf("*/*"))
        }) { Text("Restore backup") }
    }
    if (busy) Text("Working with your backup…")
    status?.let { Text(it) }
    target?.let { selected ->
        BackupDialog(selected.restoring, { target = null }) { password ->
            target = null
            busy = true
            scope.launch {
                try {
                    status = if (selected.restoring) {
                        val count = app.backup.restore(selected.uri, password)
                        ReminderScheduler.reconcile(app)
                        "Restored $count new documents. Existing records were kept."
                    } else {
                        app.backup.export(selected.uri, password)
                        "Encrypted backup saved."
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    status = if (selected.restoring) "Couldn’t restore the backup. Check the password and file."
                        else "Couldn’t save the backup. Check storage and the 24 MiB backup limit."
                } finally {
                    password.fill('\u0000')
                    busy = false
                }
            }
        }
    }
}

private data class BackupTarget(val uri: Uri, val restoring: Boolean)

@Composable
private fun BackupDialog(restoring: Boolean, close: () -> Unit, submit: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val ready = password.length in 12..256 && (restoring || password == confirm)
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (restoring) "Restore encrypted backup?" else "Export encrypted backup?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (restoring) "Import documents and attachments. Existing document IDs will be skipped."
                    else "The selected destination receives an encrypted copy of your documents and attachments.")
                OutlinedTextField(password, { password = it }, label = { Text("Backup password") }, singleLine = true,
                    supportingText = { Text("Use at least 12 characters.") }, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (!restoring) OutlinedTextField(confirm, { confirm = it }, label = { Text("Repeat password") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            }
        },
        confirmButton = {
            TextButton(enabled = ready, onClick = {
                val value = password.toCharArray()
                password = ""
                confirm = ""
                submit(value)
            }) { Text(if (restoring) "Restore" else "Encrypt and save") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
    )
}
