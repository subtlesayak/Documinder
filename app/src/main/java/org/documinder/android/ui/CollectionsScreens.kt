package org.documinder.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.documinder.android.DocuminderApp
import org.documinder.android.data.Document
import org.documinder.android.data.Profile
import org.documinder.android.data.ProfileKind
import org.documinder.android.data.UserTemplate
import org.documinder.android.data.Validity

@Composable
internal fun ProfilesScreen(
    app: DocuminderApp,
    profiles: List<Profile>,
    documents: List<Document>,
    today: LocalDate,
    modifier: Modifier,
    selectedId: String?,
    selectProfile: (String?) -> Unit,
    openDocument: (Document) -> Unit
) {
    var editing by remember { mutableStateOf<Profile?>(null) }
    var removing by remember { mutableStateOf<Profile?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val selected = profiles.find { it.id == selectedId }
    if (selected != null) androidx.activity.compose.BackHandler { selectProfile(null) }

    LazyColumn(modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (selected == null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Profiles and collections", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                    Button(onClick = { editing = Profile(name = "", kind = ProfileKind.INDIVIDUAL) }) { Text("Add profile") }
                    if (profiles.isEmpty()) Text("Group documents for a person, vehicle, property, or anything you manage.")
                }
            }
            items(profiles, key = { it.id }) { profile ->
                val owned = documents.filter { it.profileId == profile.id && !it.archived }
                Card(onClick = { selectProfile(profile.id) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(profile.name, style = MaterialTheme.typography.titleMedium)
                        Text("${profile.kind.label} · ${owned.size} active")
                        val soon = owned.count { it.validity(today) == Validity.SOON }
                        val expired = owned.count { it.validity(today) == Validity.EXPIRED }
                        if (soon > 0 || expired > 0) Text("$soon expiring soon · $expired expired")
                    }
                }
            }
        } else {
            val owned = documents.filter { it.profileId == selected.id && !it.archived }
                .sortedWith(compareBy<Document> { it.expiry == null }.thenBy { it.expiry })
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = { selectProfile(null) }) { Text("All profiles") }
                    Text(selected.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                    Text(selected.kind.label)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editing = selected }) { Text("Edit profile") }
                        TextButton(onClick = { removing = selected }) { Text("Remove profile") }
                    }
                    if (owned.isEmpty()) Text("Assign a profile when you add or edit a document.")
                }
            }
            items(owned, key = { it.id }) { DocumentCard(it, today) { openDocument(it) } }
        }
        status?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
    }

    editing?.let { initial ->
        ProfileDialog(initial, { editing = null }) { profile ->
            scope.launch {
                try { app.collections.save(profile); editing = null }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { status = "Couldn’t save the profile." }
            }
        }
    }
    removing?.let { profile ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove profile?") },
            text = { Text("Documents in this profile will stay in your vault.") },
            confirmButton = { TextButton(onClick = {
                removing = null
                scope.launch {
                    try {
                        app.database.withTransaction {
                            app.documents.all().filter { it.profileId == profile.id }.forEach {
                                app.documents.save(it.copy(profileId = null))
                            }
                            app.collections.removeProfile(profile.id)
                        }
                        selectProfile(null)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { status = "Couldn’t remove the profile." }
                }
            }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ProfileDialog(initial: Profile, close: () -> Unit, save: (Profile) -> Unit) = key(initial.id) {
    var name by remember { mutableStateOf(initial.name) }
    var kind by remember { mutableStateOf(initial.kind) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (initial.name.isBlank()) "Add profile" else "Edit profile") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Profile name") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfileKind.entries.forEach { type ->
                        FilterChip(kind == type, { kind = type }, { Text(type.label) })
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = name.trim().length in 1..160, onClick = {
            save(initial.copy(name = name.trim(), kind = kind))
        }) { Text("Save profile") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
    )
}

@Composable
internal fun TemplatesPanel(app: DocuminderApp, templates: List<UserTemplate>) {
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf<UserTemplate?>(null) }
    var removing by remember { mutableStateOf<UserTemplate?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    Text("Document templates", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    templates.forEach { item ->
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { draft = item }) { Text(item.name) }
            TextButton(onClick = { removing = item }) { Text("Remove") }
        }
    }
    OutlinedButton(onClick = { draft = UserTemplate(name = "") }) { Text("Add template") }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    draft?.let { item ->
        TemplateEditor(item, { draft = null }) { value ->
            scope.launch {
                try { app.collections.save(value); draft = null }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { error = "Couldn’t save the template." }
            }
        }
    }
    removing?.let { item ->
        AlertDialog(onDismissRequest = { removing = null },
            title = { Text("Remove this template?") },
            text = { Text("Existing documents will stay in your vault.") },
            confirmButton = { TextButton(onClick = {
                removing = null
                scope.launch {
                    try { app.collections.removeTemplate(item.id) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { error = "Couldn’t remove the template." }
                }
            }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } })
    }
}

@Composable
private fun TemplateEditor(initial: UserTemplate, close: () -> Unit, save: (UserTemplate) -> Unit) = key(initial.id) {
    var name by remember { mutableStateOf(initial.name) }
    var keywords by remember { mutableStateOf(initial.keywords.joinToString()) }
    var labels by remember { mutableStateOf(initial.expiryLabels.joinToString()) }
    var fields by remember { mutableStateOf(initial.fields.joinToString()) }
    var offsets by remember { mutableStateOf(initial.reminders.sortedDescending().joinToString()) }
    var instructions by remember { mutableStateOf(initial.instructions) }
    val tokens = { raw: String -> raw.split(',').map(String::trim).filter(String::isNotEmpty).distinct() }
    val reminders = tokens(offsets).map(String::toIntOrNull)
    val valid = name.trim().length in 1..160 && tokens(fields).size <= 20 &&
        tokens(keywords).size <= 25 && tokens(labels).size <= 25 && reminders.size <= 50 &&
        (tokens(fields) + tokens(keywords) + tokens(labels)).all { it.length <= 100 } &&
        reminders.all { it != null && it in -365..3650 } && instructions.length <= 10_000
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (initial.name.isBlank()) "Add template" else "Edit template") },
        text = {
            Column(Modifier.imePadding().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Category name") }, singleLine = true)
                Text("Separate list entries with commas.")
                OutlinedTextField(keywords, { keywords = it }, label = { Text("Recognition keywords") })
                OutlinedTextField(labels, { labels = it }, label = { Text("Additional expiry labels") })
                OutlinedTextField(fields, { fields = it }, label = { Text("Custom field names") })
                OutlinedTextField(offsets, { offsets = it }, label = { Text("Reminder offsets in days") })
                OutlinedTextField(instructions, { instructions = it }, label = { Text("Renewal instructions") })
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = {
            save(initial.copy(name = name.trim(), keywords = tokens(keywords), expiryLabels = tokens(labels),
                fields = tokens(fields), reminders = reminders.filterNotNull().toSet(), instructions = instructions.trim(),
                version = if (initial.name.isBlank()) 1 else initial.version + 1))
        }) { Text("Save template") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
    )
}
