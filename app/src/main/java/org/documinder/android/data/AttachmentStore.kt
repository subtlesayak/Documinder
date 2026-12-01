package org.documinder.android.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.room.withTransaction
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.documinder.android.security.MemoryDescriptor
import org.documinder.android.security.VaultCipher
import org.documinder.android.security.WipingBuffer
import org.json.JSONObject

internal data class Attachment(val id: String, val documentId: String, val name: String, val mime: String, val size: Int)

internal sealed interface PendingAttachment {
    data class Imported(val uri: Uri) : PendingAttachment
    data class Photo(val bitmap: Bitmap) : PendingAttachment
}

internal class AttachmentStore(
    private val context: Context,
    private val database: VaultDatabase,
    private val cipher: VaultCipher
) {
    private val dao = database.vault()
    private val descriptors by lazy { MemoryDescriptor(context) }

    fun observe(documentId: String) = dao.observeAttachments(documentId)
        .map { rows -> rows.map(::decode).sortedBy { it.name.lowercase() } }.flowOn(Dispatchers.IO)

    suspend fun find(id: String): Attachment? = withContext(Dispatchers.IO) { dao.attachment(id)?.let(::decode) }

    suspend fun attach(documentId: String, pending: PendingAttachment): Attachment = withContext(Dispatchers.IO) {
        when (pending) {
            is PendingAttachment.Imported -> attachFile(documentId, pending.uri)
            is PendingAttachment.Photo -> {
                val bytes = WipingBuffer().use {
                    check(pending.bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it))
                    it.toByteArray()
                }
                try { store(documentId, UUID.randomUUID().toString(), "Captured document.jpg", "image/jpeg", bytes) }
                finally { bytes.fill(0) }
            }
        }
    }

    private suspend fun attachFile(documentId: String, uri: Uri): Attachment {
        val resolver = context.contentResolver
        val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
        val name = displayName?.replace(Regex("""[\p{Cntrl}/\\]"""), "_")?.take(180)
            ?.takeIf(String::isNotBlank) ?: "Document attachment"
        val mime = resolver.getType(uri) ?: if (name.endsWith(".pdf", true)) "application/pdf" else "application/octet-stream"
        val bytes = requireNotNull(resolver.openInputStream(uri)).use { readBounded(it, MAX_ATTACHMENT_BYTES) }
        try { return store(documentId, UUID.randomUUID().toString(), name, mime, bytes) }
        finally { bytes.fill(0) }
    }

    suspend fun delete(id: String) = dao.deleteAttachment(id)

    suspend fun open(id: String): ParcelFileDescriptor = descriptors.open(read(id))

    suspend fun read(id: String): ByteArray = withContext(Dispatchers.IO) {
        database.withTransaction {
            val ref = requireNotNull(dao.attachment(id)?.let(::decode))
            val bytes = ByteArray(ref.size)
            try {
                for (offset in bytes.indices step CHUNK_SIZE) {
                    val index = offset / CHUNK_SIZE
                    val row = requireNotNull(dao.attachmentChunk(id, index))
                    val plaintext = cipher.decrypt(chunkScope(ref, index), row.payload)
                    try {
                        check(plaintext.size == minOf(CHUNK_SIZE, ref.size - offset))
                        plaintext.copyInto(bytes, offset)
                    } finally {
                        plaintext.fill(0)
                    }
                }
                bytes
            } catch (failure: Throwable) {
                bytes.fill(0)
                throw failure
            }
        }
    }

    suspend fun store(documentId: String, id: String, name: String, mime: String, bytes: ByteArray): Attachment {
        require(bytes.isNotEmpty() && bytes.size <= MAX_ATTACHMENT_BYTES)
        require(name.isNotBlank() && name.length <= 180)
        require(mime.matches(Regex("[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_-]+")))
        val ref = Attachment(id, documentId, name, mime, bytes.size)
        val meta = JSONObject().put("name", name).put("mime", mime).put("size", bytes.size).toString().encodeToByteArray()
        try {
            database.withTransaction {
                dao.insertAttachment(AttachmentRow(id, documentId, cipher.encrypt(metaScope(documentId, id), meta)))
                for (offset in bytes.indices step CHUNK_SIZE) {
                    val index = offset / CHUNK_SIZE
                    val part = bytes.copyOfRange(offset, minOf(offset + CHUNK_SIZE, bytes.size))
                    try { dao.insertChunk(AttachmentChunk(id, index, cipher.encrypt(chunkScope(ref, index), part))) }
                    finally { part.fill(0) }
                }
            }
        } finally {
            meta.fill(0)
        }
        return ref
    }

    fun decode(row: AttachmentRow): Attachment {
        val bytes = cipher.decrypt(metaScope(row.documentId, row.id), row.metadata)
        try {
            val json = JSONObject(bytes.decodeToString())
            val size = json.getInt("size")
            require(size in 1..MAX_ATTACHMENT_BYTES)
            return Attachment(row.id, row.documentId, json.getString("name"), json.getString("mime"), size)
        } finally {
            bytes.fill(0)
        }
    }

    private fun metaScope(documentId: String, id: String) = "attachment:$documentId:$id"
    private fun chunkScope(ref: Attachment, index: Int) = "chunk:${ref.documentId}:${ref.id}:$index"

    companion object {
        const val MAX_ATTACHMENT_BYTES = 8 * 1024 * 1024
        private const val CHUNK_SIZE = 256 * 1024

        fun readBounded(input: InputStream, limit: Int): ByteArray = WipingBuffer().use { buffer ->
            val block = ByteArray(16 * 1024)
            try {
                while (true) {
                    val read = input.read(block)
                    if (read < 0) break
                    require(buffer.size() <= limit - read) { "Input exceeds size limit" }
                    buffer.write(block, 0, read)
                }
                buffer.toByteArray()
            } finally {
                block.fill(0)
            }
        }
    }
}
