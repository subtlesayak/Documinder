package org.documinder.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import java.util.Locale

internal class ListInputState(initial: Collection<String>) {
    var entries by mutableStateOf(initial.distinct())
        private set
    var input by mutableStateOf("")

    val values: List<String>
        get() = (entries + input.split(',').map(String::trim).filter(String::isNotEmpty)).distinct()

    fun addEntries() {
        entries = values
        input = ""
    }

    fun remove(item: String) {
        entries = entries.filterNot { it == item }
    }

    fun error(limit: Int, maxLength: Int): String? {
        val items = values
        return when {
            items.size > limit -> "Use up to $limit entries. You have ${items.size}."
            items.any { it.length > maxLength } -> "Use $maxLength characters or fewer per entry."
            else -> null
        }
    }
}

@Composable
internal fun ListInput(label: String, state: ListInputState, modifier: Modifier, error: String?) {
    if (state.entries.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.entries.forEach { item ->
                AssistChip(
                    onClick = { state.remove(item) },
                    label = { Text(item) },
                    trailingIcon = { Text("×", Modifier.clearAndSetSemantics {}) },
                    modifier = Modifier.semantics { contentDescription = "Remove $item" }
                )
            }
        }
    }
    OutlinedTextField(
        value = state.input,
        onValueChange = { state.input = it },
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        supportingText = { Text(error ?: "Separate multiple entries with commas.") },
        isError = error != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { state.addEntries() })
    )
    TextButton(onClick = state::addEntries, enabled = state.input.isNotBlank()) { Text("Add ${label.lowercase(Locale.ROOT)}") }
}

@Composable
internal fun CategoryInput(
    value: String,
    onChange: (String) -> Unit,
    categories: List<String>,
    choose: (String) -> Unit,
    modifier: Modifier,
    error: String?
) {
    var open by remember { mutableStateOf(false) }
    EditorTextField("Category", value, onChange, modifier, error)
    TextButton(onClick = { open = true }) { Text("Choose category") }
    if (!open) return
    var query by remember { mutableStateOf("") }
    val name = query.trim()
    val matches = categories.filter { it.contains(name, ignoreCase = true) }
    val canCreate = name.length in 1..160 && categories.none { it.equals(name, ignoreCase = true) }
    fun select(category: String) {
        choose(category)
        open = false
    }

    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Choose category") },
        text = {
            Column(Modifier.imePadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorTextField("Search categories", query, { query = it }, Modifier,
                    "Use 160 characters or fewer.".takeIf { name.length > 160 })
                if (matches.isEmpty()) Text("No matching categories.")
                else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 264.dp)) {
                    items(matches, key = { it }) { category ->
                        Text(category, Modifier.fillMaxWidth()
                            .clickable(role = Role.Button) { select(category) }.heightIn(min = 48.dp).padding(vertical = 14.dp))
                    }
                }
            }
        },
        confirmButton = {
            if (canCreate) TextButton(onClick = { select(name) }) { Text("Use new category") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }
    )
}
