package org.documinder.android.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.documinder.android.DocuminderApp
import org.documinder.android.reminders.ReminderScheduler

internal data class BackupTarget(val uri: Uri, val restoring: Boolean)

// The chooser can return while the privacy page is hidden by app lock.
internal class BackupSession : ViewModel() {
    private var choosing by mutableStateOf<Boolean?>(null)
    var target by mutableStateOf<BackupTarget?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf<String?>(null)
        private set

    val canChoose: Boolean
        get() = choosing == null && target == null && !busy

    fun chooseFile(restoring: Boolean, launch: (Boolean) -> Unit) {
        if (!canChoose) return
        status = null
        choosing = restoring
        try {
            launch(restoring)
        } catch (_: ActivityNotFoundException) {
            choosing = null
            status = "Couldn’t open the file picker."
        }
    }

    fun filePicked(uri: Uri?, restoring: Boolean) {
        if (choosing != restoring) return
        choosing = null
        target = uri?.let { BackupTarget(it, restoring) }
    }

    fun closeDialog() {
        target = null
    }

    fun submit(app: DocuminderApp, password: CharArray) {
        val selected = target
        if (selected == null || busy) {
            password.fill('\u0000')
            return
        }
        target = null
        busy = true
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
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
