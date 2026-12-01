package org.documinder.android.recognition

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal class TemplateCatalog(context: Context) {
    private val root = context.assets.open("templates/documents.json").bufferedReader().use { JSONObject(it.readText()) }
    val templates: List<DocumentTemplate> = root.getJSONArray("templates").objects().map(::readTemplate)
    private val labels = readLabels(root.getJSONObject("dateLabels"))
    private val noExpiry = root.getJSONArray("noExpiry").strings()

    fun extractor(custom: List<DocumentTemplate> = emptyList()) = FieldExtractor(templates + custom, labels, noExpiry)

    private fun readTemplate(item: JSONObject) = DocumentTemplate(
        id = item.getString("id"),
        category = item.getString("category"),
        keywords = item.getJSONArray("keywords").strings(),
        formats = item.getJSONArray("formats").strings().map(DateFormat::valueOf).toSet(),
        reminders = item.getJSONArray("reminders").let { array -> (0 until array.length()).map(array::getInt).toSet() },
        jurisdiction = item.getString("jurisdiction"),
        version = item.getInt("version"),
        sources = item.getJSONArray("sources").strings(),
        renewalPortal = item.optString("renewalPortal").takeIf(String::isNotBlank),
        renewalInstructions = item.optString("renewalInstructions").takeIf(String::isNotBlank),
        checks = item.getJSONArray("validation").strings().toSet(),
        labels = item.optJSONObject("fieldLabels")?.let(::readLabels).orEmpty()
    )

    private fun readLabels(source: JSONObject): Map<DateField, List<String>> =
        source.keys().asSequence().associate { DateField.valueOf(it) to source.getJSONArray(it).strings() }

    private fun JSONArray.strings() = (0 until length()).map(::getString)
    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
}
