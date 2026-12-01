package org.documinder.android.security

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.documinder.android.DocuminderApp

class ShareProvider : ContentProvider() {
    private val app get() = requireNotNull(context).applicationContext as DocuminderApp

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? = runBlocking { app.attachments.find(identifier(uri))?.mime }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        return try { runBlocking { app.attachments.open(identifier(uri)) } }
        catch (_: Exception) { throw FileNotFoundException("Attachment unavailable") }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?,
        sortOrder: String?): Cursor {
        val columns = projection?.toList()?.toTypedArray() ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            val attachment = runBlocking { app.attachments.find(identifier(uri)) }
            if (attachment != null) addRow(columns.map {
                when (it) {
                    OpenableColumns.DISPLAY_NAME -> attachment.name
                    OpenableColumns.SIZE -> attachment.size
                    else -> null
                }
            })
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    private fun identifier(uri: Uri): String = try {
        val parts = uri.pathSegments
        require(parts.size == 2 && parts.first() == "attachment")
        UUID.fromString(parts[1]).toString()
    } catch (_: IllegalArgumentException) {
        throw FileNotFoundException()
    }

    internal companion object {
        fun uri(context: Context, id: String): Uri = Uri.Builder().scheme("content")
            .authority(context.packageName + ".share").appendPath("attachment").appendPath(id).build()
    }
}
