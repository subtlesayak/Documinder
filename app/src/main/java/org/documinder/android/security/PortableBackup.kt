package org.documinder.android.security

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.documinder.android.data.AttachmentStore
import org.documinder.android.data.DocumentRepository
import org.documinder.android.data.CollectionStore
import org.documinder.android.data.VaultDatabase
import org.documinder.android.data.VaultItem
import org.documinder.android.data.VaultRow

internal class PortableBackup(
    private val context: Context,
    private val database: VaultDatabase,
    private val cipher: VaultCipher,
    private val documents: DocumentRepository,
    private val attachments: AttachmentStore
) {
    private val dao = database.vault()

    suspend fun export(uri: Uri, password: CharArray) = withContext(Dispatchers.IO) {
        val plain = snapshot()
        val encrypted = try { PasswordBox.seal(password, plain) } finally { plain.fill(0) }
        try {
            requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(encrypted) }
        } finally {
            encrypted.fill(0)
        }
    }

    suspend fun restore(uri: Uri, password: CharArray): Int = withContext(Dispatchers.IO) {
        val encrypted = requireNotNull(context.contentResolver.openInputStream(uri)).use {
            AttachmentStore.readBounded(it, MAX_BYTES + PasswordBox.overhead)
        }
        val plain = try { PasswordBox.open(password, encrypted) } finally { encrypted.fill(0) }
        try {
            merge(plain)
        } finally {
            plain.fill(0)
        }
    }

    internal suspend fun snapshot(): ByteArray = withContext(Dispatchers.IO) {
        database.withTransaction {
            WipingBuffer().use { buffer ->
                val output = DataOutputStream(buffer)
                val records = dao.all()
                val files = dao.attachments()
                require(records.size <= MAX_RECORDS && files.size <= MAX_FILES)
                output.writeInt(records.size)
                for (row in records) {
                    val bytes = cipher.decrypt("record:" + row.id, row.payload)
                    try {
                        output.writeUTF(row.id)
                        require(bytes.size <= MAX_PAYLOAD && buffer.size() <= MAX_BYTES - bytes.size - 4)
                        output.writeInt(bytes.size)
                        output.write(bytes)
                    } finally {
                        bytes.fill(0)
                    }
                }
                output.writeInt(files.size)
                for (row in files) {
                    val ref = attachments.decode(row)
                    output.writeUTF(ref.id)
                    output.writeUTF(ref.documentId)
                    output.writeUTF(ref.name)
                    output.writeUTF(ref.mime)
                    output.writeInt(ref.size)
                    require(buffer.size() <= MAX_BYTES - ref.size) { "Backup exceeds size limit" }
                    val bytes = attachments.read(ref.id)
                    try { output.write(bytes) } finally { bytes.fill(0) }
                }
                val entries = dao.items(CollectionStore.PROFILES) + dao.items(CollectionStore.TEMPLATES)
                require(entries.size <= MAX_RECORDS)
                output.writeInt(entries.size)
                for (entry in entries) {
                    output.writeUTF(entry.kind)
                    output.writeUTF(entry.id)
                    val bytes = cipher.decrypt(CollectionStore.scope(entry.kind, entry.id), entry.payload)
                    try {
                        require(bytes.size <= MAX_PAYLOAD && buffer.size() <= MAX_BYTES - bytes.size - 4)
                        output.writeInt(bytes.size)
                        output.write(bytes)
                    } finally { bytes.fill(0) }
                }
                require(buffer.size() <= MAX_BYTES)
                buffer.toByteArray()
            }
        }
    }

    internal suspend fun merge(plaintext: ByteArray): Int = withContext(Dispatchers.IO) {
        require(plaintext.size <= MAX_BYTES)
        database.withTransaction {
            DataInputStream(plaintext.inputStream()).use { input ->
                val count = input.readInt()
                require(count in 0..MAX_RECORDS)
                val records = mutableSetOf<String>()
                val inserted = mutableSetOf<String>()
                repeat(count) {
                    val id = readId(input)
                    require(records.add(id))
                    val bytes = readBlock(input, MAX_PAYLOAD)
                    try {
                        documents.decodePayload(id, bytes)
                        if (dao.find(id) == null) {
                            dao.insert(VaultRow(id, cipher.encrypt("record:" + id, bytes)))
                            inserted += id
                        }
                    } finally {
                        bytes.fill(0)
                    }
                }
                val files = input.readInt()
                require(files in 0..MAX_FILES)
                val fileIds = mutableSetOf<String>()
                repeat(files) {
                    val id = readId(input)
                    val documentId = readId(input)
                    require(fileIds.add(id) && documentId in records)
                    val name = input.readUTF()
                    val mime = input.readUTF()
                    val bytes = readBlock(input, AttachmentStore.MAX_ATTACHMENT_BYTES)
                    try {
                        if (documentId in inserted) attachments.store(documentId, id, name, mime, bytes)
                    } finally {
                        bytes.fill(0)
                    }
                }
                if (input.available() > 0) {
                    val countOfEntries = input.readInt()
                    require(countOfEntries in 0..MAX_RECORDS)
                    val entries = mutableSetOf<Pair<String, String>>()
                    repeat(countOfEntries) {
                        val kind = input.readUTF()
                        require(kind == CollectionStore.PROFILES || kind == CollectionStore.TEMPLATES)
                        val id = readId(input)
                        require(entries.add(kind to id))
                        val bytes = readBlock(input, MAX_PAYLOAD)
                        try {
                            val fields = org.json.JSONObject(bytes.decodeToString())
                            require(fields.getString("name").isNotBlank())
                            if (kind == CollectionStore.PROFILES) {
                                org.documinder.android.data.ProfileKind.valueOf(fields.getString("kind"))
                            } else {
                                for (field in listOf("keywords", "expiryLabels", "fields", "reminders")) fields.getJSONArray(field)
                            }
                            if (dao.item(kind, id) == null) {
                                dao.saveItem(VaultItem(kind, id, cipher.encrypt(CollectionStore.scope(kind, id), bytes)))
                            }
                        } finally { bytes.fill(0) }
                    }
                }
                require(input.read() == -1)
                inserted.size
            }
        }
    }

    private fun readBlock(input: DataInputStream, max: Int): ByteArray {
        val size = input.readInt()
        require(size in 1..max && size <= input.available())
        return ByteArray(size).also(input::readFully)
    }

    private fun readId(input: DataInputStream): String {
        val id = input.readUTF()
        require(UUID.fromString(id).toString() == id)
        return id
    }

    companion object {
        const val MAX_BYTES = 24 * 1024 * 1024
        private const val MAX_PAYLOAD = 1024 * 1024
        private const val MAX_RECORDS = 5_000
        private const val MAX_FILES = 5_000
    }
}
