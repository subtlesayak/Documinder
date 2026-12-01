package org.documinder.android.data

import org.documinder.android.security.VaultCipher
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal class DocumentRepository(private val dao: VaultDao, private val cipher: VaultCipher) {
    val documents = dao.observe().map { rows -> rows.map(::decode) }.flowOn(Dispatchers.IO)

    suspend fun all(): List<Document> = withContext(Dispatchers.IO) { dao.all().map(::decode) }

    suspend fun save(document: Document) = withContext(Dispatchers.IO) {
        validate(document)
        val payload = JSONObject()
            .put("title", document.title)
            .put("category", document.category)
            .put("expiry", document.expiry?.toString() ?: JSONObject.NULL)
            .put("notes", document.notes)
            .put("archived", document.archived)
            .put("reminderOffsets", JSONArray(document.reminderOffsets.sorted()))
            .put("reminderTime", document.reminderTime.toString())
            .put("scheduleToken", document.scheduleToken)
            .put("editedAt", document.editedAt)
            .put("profileId", document.profileId)
            .put("tags", JSONArray(document.tags.sorted()))
            .put("renewalInstructions", document.renewalInstructions)
            .put("renewalPortal", document.renewalPortal)
            .put("recurrenceMonths", document.recurrenceMonths)
            .put("customReminders", JSONArray(document.customReminders.sorted().map(LocalDateTime::toString)))
            .put("fields", JSONObject(document.fields))
            .put("needsVerification", document.needsVerification)
            .put("history", JSONArray(document.history.map { version ->
                JSONObject().put("title", version.title).put("category", version.category)
                    .put("expiry", version.expiry?.toString()).put("notes", version.notes)
                    .put("renewedOn", version.renewedOn.toString())
                    .put("fields", JSONObject(version.fields))
                    .put("tags", JSONArray(version.tags.sorted()))
                    .put("profileId", version.profileId)
                    .put("reminderOffsets", JSONArray(version.reminderOffsets.sorted()))
                    .put("reminderTime", version.reminderTime?.toString())
                    .put("customReminders", JSONArray(version.customReminders.sorted().map(LocalDateTime::toString)))
                    .put("recurrenceMonths", version.recurrenceMonths)
                    .put("renewalInstructions", version.renewalInstructions)
                    .put("renewalPortal", version.renewalPortal)
                    .put("needsVerification", version.needsVerification)
            }))
            .toString().encodeToByteArray()
        try {
            require(payload.size <= 1024 * 1024) { "Document metadata exceeds the vault limit" }
            dao.save(VaultRow(document.id, cipher.encrypt("record:" + document.id, payload)))
        } finally {
            payload.fill(0)
        }
    }

    suspend fun delete(id: String) {
        dao.find(id)?.let { dao.delete(it) }
    }

    private fun decode(row: VaultRow): Document {
        val plaintext = cipher.decrypt("record:" + row.id, row.payload)
        try {
            return decodePayload(row.id, plaintext)
        } finally {
            plaintext.fill(0)
        }
    }

    fun decodePayload(id: String, plaintext: ByteArray): Document {
        val data = JSONObject(plaintext.decodeToString())
        val offsets = data.getJSONArray("reminderOffsets")
        val history = data.optJSONArray("history")
        return Document(
                id = id,
                title = data.getString("title"),
                category = data.getString("category"),
                expiry = if (data.isNull("expiry")) null else LocalDate.parse(data.getString("expiry")),
                notes = data.getString("notes"),
                archived = data.getBoolean("archived"),
                reminderOffsets = (0 until offsets.length()).map(offsets::getInt).toSet(),
                reminderTime = LocalTime.parse(data.getString("reminderTime")),
                scheduleToken = data.getString("scheduleToken"),
                editedAt = data.getLong("editedAt"),
                profileId = data.optionalString("profileId"),
                tags = data.optJSONArray("tags").strings().toSet(),
                renewalInstructions = data.optString("renewalInstructions"),
                renewalPortal = data.optionalString("renewalPortal"),
                recurrenceMonths = if (data.isNull("recurrenceMonths")) null else data.getInt("recurrenceMonths"),
                customReminders = data.optJSONArray("customReminders").strings().map(LocalDateTime::parse).toSet(),
                fields = data.stringMap("fields"),
                needsVerification = data.optBoolean("needsVerification"),
                history = if (history == null) emptyList() else (0 until history.length()).map { index ->
                    val version = history.getJSONObject(index)
                    RenewalVersion(version.getString("title"), version.getString("category"),
                        version.optionalString("expiry")?.let(LocalDate::parse), version.getString("notes"),
                        LocalDate.parse(version.getString("renewedOn")),
                        fields = version.stringMap("fields"),
                        tags = version.optJSONArray("tags").strings().toSet(),
                        profileId = version.optionalString("profileId"),
                        reminderOffsets = version.optJSONArray("reminderOffsets")?.let { offsets ->
                            (0 until offsets.length()).map(offsets::getInt).toSet()
                        }.orEmpty(),
                        reminderTime = version.optionalString("reminderTime")?.let(LocalTime::parse),
                        customReminders = version.optJSONArray("customReminders").strings().map(LocalDateTime::parse).toSet(),
                        recurrenceMonths = if (version.isNull("recurrenceMonths")) null else version.getInt("recurrenceMonths"),
                        renewalInstructions = version.optString("renewalInstructions"),
                        renewalPortal = version.optionalString("renewalPortal"),
                        needsVerification = version.optBoolean("needsVerification"))
                }
            ).also(::validate)
    }

    private fun validate(document: Document) {
        require(document.title.isNotBlank() && document.title.length <= 500)
        require(document.category.isNotBlank() && document.category.length <= 160)
        require(document.notes.length <= 50_000)
        require(document.reminderOffsets.all { it in -365..3650 })
        require(document.expiry == null || document.expiry.year in 1900..9999)
        require(document.customReminders.size <= 50 && document.customReminders.all { it.year in 1900..9999 })
        require(document.tags.size <= 30 && document.tags.all { it.isNotBlank() && it.length <= 80 })
        require(document.recurrenceMonths == null || document.recurrenceMonths in 1..120)
        require(document.renewalInstructions.length <= 10_000)
        require(document.fields.size <= 40 && document.fields.all { it.key.length <= 100 && it.value.length <= 1000 })
    }

    private fun JSONObject.optionalString(key: String): String? = if (isNull(key)) null else getString(key)
    private fun JSONObject.stringMap(key: String): Map<String, String> =
        optJSONObject(key)?.let { values -> values.keys().asSequence().associateWith(values::getString) }.orEmpty()
    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map(::getString)
}
