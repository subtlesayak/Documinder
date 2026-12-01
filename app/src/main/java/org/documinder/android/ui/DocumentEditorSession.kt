package org.documinder.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.documinder.android.data.DateOrder
import org.documinder.android.data.Document
import org.documinder.android.data.PendingAttachment

// The activity's ViewModel retains this state in memory while the editor is hidden by app lock.
internal class DocumentEditorSession : ViewModel() {
    var draft by mutableStateOf<DocumentDraft?>(null)
        private set
    var saving by mutableStateOf(false)
        private set
    var saveResult by mutableStateOf<Result<String>?>(null)
        private set

    fun open(document: Document, attachment: PendingAttachment? = null) {
        if (!saving) draft = DocumentDraft(document, attachment)
    }

    fun close() {
        if (!saving) draft = null
    }

    fun save(document: Document, persist: suspend (Document, PendingAttachment?) -> Unit) {
        if (saving) return
        val attachment = draft?.attachment
        saving = true
        viewModelScope.launch {
            try {
                persist(document, attachment)
                draft = null
                saveResult = Result.success(document.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                saveResult = Result.failure(error)
            } finally {
                saving = false
            }
        }
    }

    fun consumeSaveResult() {
        saveResult = null
    }
}

internal class DocumentDraft(val original: Document, attachment: PendingAttachment?) {
    private val initialOffsets = original.reminderOffsets.sortedDescending().joinToString(", ")
    private val initialTags = original.tags.joinToString()
    private val initialRecurrence = original.recurrenceMonths?.toString().orEmpty()
    private val initialCustomDates = original.customReminders.sorted().joinToString("\n") { it.toString().replace('T', ' ') }
    private val hadAttachment = attachment != null

    var attachment by mutableStateOf(attachment)
    var title by mutableStateOf(original.title)
    var category by mutableStateOf(original.category)
    var notes by mutableStateOf(original.notes)
    var expires by mutableStateOf(original.expiry != null)
    var dateInput by mutableStateOf<Pair<DateOrder, String>?>(null)
    var remind by mutableStateOf(original.reminderOffsets.isNotEmpty())
    var offsets by mutableStateOf(initialOffsets)
    var time by mutableStateOf(original.reminderTime.toString())
    var profile by mutableStateOf(original.profileId)
    var verification by mutableStateOf(original.needsVerification)
    var tags by mutableStateOf(initialTags)
    var renewal by mutableStateOf(original.renewalInstructions)
    var recurrence by mutableStateOf(initialRecurrence)
    var customDates by mutableStateOf(initialCustomDates)
    var fields by mutableStateOf(original.fields)
    var attempted by mutableStateOf(false)

    fun dateText(order: DateOrder) = dateInput?.second ?: initialDate(order)

    val dirty: Boolean
        get() = title != original.title || category != original.category || notes != original.notes ||
            expires != (original.expiry != null) || dateInput?.let { (order, text) -> text != initialDate(order) } == true ||
            remind != original.reminderOffsets.isNotEmpty() || offsets != initialOffsets || time != original.reminderTime.toString() ||
            profile != original.profileId || verification != original.needsVerification || tags != initialTags ||
            renewal != original.renewalInstructions || recurrence != initialRecurrence || customDates != initialCustomDates ||
            fields != original.fields || (attachment != null) != hadAttachment

    private fun initialDate(order: DateOrder) = original.expiry?.let(order::formatInput).orEmpty()
}
