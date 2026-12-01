package org.documinder.android.data

import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.documinder.android.recognition.DateField
import org.documinder.android.recognition.DocumentTemplate
import org.documinder.android.security.VaultCipher
import org.json.JSONArray
import org.json.JSONObject

internal enum class ProfileKind(val label: String) {
    INDIVIDUAL("Individual"), FAMILY("Family member"), VEHICLE("Vehicle"), PROPERTY("Property"),
    BUSINESS("Business"), EQUIPMENT("Equipment"), COLLECTION("Custom collection")
}

internal data class Profile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: ProfileKind
)

internal data class UserTemplate(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val keywords: List<String> = emptyList(),
    val expiryLabels: List<String> = emptyList(),
    val fields: List<String> = emptyList(),
    val reminders: Set<Int> = emptySet(),
    val instructions: String = "",
    val version: Int = 1
) {
    fun recognitionTemplate() = DocumentTemplate(id, name, keywords, reminders = reminders, version = version,
        renewalInstructions = instructions.takeIf { it.isNotBlank() }, labels = mapOf(DateField.EXPIRY to expiryLabels))
}

internal class CollectionStore(private val dao: VaultDao, private val cipher: VaultCipher) {
    val profiles = dao.observeItems(PROFILES).map { rows ->
        rows.map(::decodeProfile).sortedBy { it.name.lowercase() }
    }.flowOn(Dispatchers.IO)
    val templates = dao.observeItems(TEMPLATES).map { rows ->
        rows.map(::decodeTemplate).sortedBy { it.name.lowercase() }
    }.flowOn(Dispatchers.IO)

    suspend fun save(profile: Profile) = withContext(Dispatchers.IO) {
        require(profile.name.isNotBlank() && profile.name.length <= 160)
        save(PROFILES, profile.id, JSONObject().put("name", profile.name).put("kind", profile.kind.name))
    }

    suspend fun save(template: UserTemplate) = withContext(Dispatchers.IO) {
        require(template.name.isNotBlank() && template.name.length <= 160)
        require((template.keywords + template.expiryLabels + template.fields).all { it.isNotBlank() && it.length <= 100 })
        require(template.keywords.size <= 25 && template.expiryLabels.size <= 25 && template.fields.size <= 20)
        require(template.reminders.all { it in -365..3650 } && template.reminders.size <= 50)
        require(template.instructions.length <= 10_000 && template.version >= 1)
        save(TEMPLATES, template.id, JSONObject()
            .put("name", template.name).put("keywords", JSONArray(template.keywords))
            .put("expiryLabels", JSONArray(template.expiryLabels)).put("fields", JSONArray(template.fields))
            .put("reminders", JSONArray(template.reminders.sorted())).put("instructions", template.instructions)
            .put("version", template.version))
    }

    suspend fun removeProfile(id: String) = dao.deleteItem(PROFILES, id)
    suspend fun removeTemplate(id: String) = dao.deleteItem(TEMPLATES, id)

    private fun decodeProfile(row: VaultItem): Profile = decode(row) {
        Profile(row.id, it.getString("name"), ProfileKind.valueOf(it.getString("kind")))
    }

    private fun decodeTemplate(row: VaultItem): UserTemplate = decode(row) {
        val reminders = it.getJSONArray("reminders")
        UserTemplate(row.id, it.getString("name"), it.getJSONArray("keywords").strings(),
            it.getJSONArray("expiryLabels").strings(), it.getJSONArray("fields").strings(),
            (0 until reminders.length()).map(reminders::getInt).toSet(),
            it.optString("instructions"), it.optInt("version", 1))
    }

    private fun <T> decode(row: VaultItem, read: (JSONObject) -> T): T {
        val payload = cipher.decrypt(scope(row.kind, row.id), row.payload)
        return try { read(JSONObject(payload.decodeToString())) }
        finally { payload.fill(0) }
    }

    private suspend fun save(kind: String, id: String, data: JSONObject) {
        val plain = data.toString().encodeToByteArray()
        try { dao.saveItem(VaultItem(kind, id, cipher.encrypt(scope(kind, id), plain))) }
        finally { plain.fill(0) }
    }

    private fun JSONArray.strings() = (0 until length()).map(::getString)

    companion object {
        const val PROFILES = "profile"
        const val TEMPLATES = "template"
        fun scope(kind: String, id: String) = "item:$kind:$id"
    }
}
