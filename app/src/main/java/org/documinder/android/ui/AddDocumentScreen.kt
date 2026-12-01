package org.documinder.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.documinder.android.data.Document
import org.documinder.android.data.UserTemplate
import org.documinder.android.recognition.DocumentTemplate

internal enum class ScanEntry { CAMERA, IMPORT }

@Composable
internal fun AddDocumentScreen(
    modifier: Modifier,
    scan: (ScanEntry) -> Unit,
    manual: () -> Unit,
    browse: () -> Unit
) {
    LazyColumn(modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { AddOption("Take a photo", "Capture a document with your camera.", true) { scan(ScanEntry.CAMERA) } }
        item { AddOption("Import from device", "Choose an image or PDF.") { scan(ScanEntry.IMPORT) } }
        item { AddOption("Add manually", "Enter details without a file.", action = manual) }
        item { AddOption("Use a template", "Start with a category and reminder schedule.", action = browse) }
    }
}

@Composable
internal fun TemplatePicker(
    modifier: Modifier,
    builtIn: List<DocumentTemplate>,
    custom: List<UserTemplate>,
    select: (Document) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val catalog = remember(builtIn, custom) {
        builtIn.map { template ->
            Document(title = "", category = template.category, reminderOffsets = template.reminders,
                renewalInstructions = template.renewalInstructions.orEmpty(), renewalPortal = template.renewalPortal)
        } + custom.map { template ->
            Document(title = "", category = template.name, reminderOffsets = template.reminders,
                renewalInstructions = template.instructions, fields = template.fields.associateWith { "" })
        }
    }
    val templates = catalog.filter { it.category.contains(query.trim(), ignoreCase = true) }
    LazyColumn(modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                label = { Text("Search templates") }, singleLine = true)
        }
        if (templates.isEmpty()) item { Text("No matching templates.") }
        items(templates, key = { it.id }) { draft ->
            AddOption(draft.category, action = { select(draft) }) {
                if (draft.reminderOffsets.isEmpty()) Text("Set reminders when you add a date.")
                else ReminderTimeline(draft.reminderOffsets, showHeading = false)
            }
        }
    }
}

@Composable
private fun AddOption(label: String, details: String, primary: Boolean = false, action: () -> Unit) =
    AddOption(label, primary, action) { Text(details, style = MaterialTheme.typography.bodyMedium) }

@Composable
private fun AddOption(label: String, primary: Boolean = false, action: () -> Unit, details: @Composable () -> Unit) {
    Card(
        onClick = action,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (primary) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            details()
        }
    }
}
