package org.documinder.android.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "records")
internal data class VaultRow(@PrimaryKey val id: String, val payload: ByteArray)

@Entity(tableName = "delivered")
internal data class Delivered(@PrimaryKey val key: String)

@Entity(
    tableName = "attachments",
    foreignKeys = [ForeignKey(entity = VaultRow::class, parentColumns = ["id"], childColumns = ["documentId"],
        onDelete = ForeignKey.CASCADE)],
    indices = [Index("documentId")]
)
internal data class AttachmentRow(@PrimaryKey val id: String, val documentId: String, val metadata: ByteArray)

@Entity(
    tableName = "attachment_chunks",
    primaryKeys = ["attachmentId", "position"],
    foreignKeys = [ForeignKey(entity = AttachmentRow::class, parentColumns = ["id"], childColumns = ["attachmentId"],
        onDelete = ForeignKey.CASCADE)]
)
internal data class AttachmentChunk(val attachmentId: String, val position: Int, val payload: ByteArray)

@Entity(tableName = "vault_items", primaryKeys = ["kind", "id"])
internal data class VaultItem(val kind: String, val id: String, val payload: ByteArray)

@Dao
internal interface VaultDao {
    @Query("SELECT * FROM records") fun observe(): Flow<List<VaultRow>>
    @Query("SELECT * FROM records") suspend fun all(): List<VaultRow>
    @Query("SELECT * FROM records WHERE id = :id") suspend fun find(id: String): VaultRow?
    @Upsert suspend fun save(row: VaultRow)
    @Delete suspend fun delete(row: VaultRow)
    @Insert suspend fun insert(row: VaultRow)
    @Query("SELECT * FROM attachments WHERE documentId = :documentId") fun observeAttachments(documentId: String): Flow<List<AttachmentRow>>
    @Query("SELECT * FROM attachments") suspend fun attachments(): List<AttachmentRow>
    @Query("SELECT * FROM attachments WHERE id = :id") suspend fun attachment(id: String): AttachmentRow?
    @Query("SELECT * FROM attachment_chunks WHERE attachmentId = :id AND position = :position")
    suspend fun attachmentChunk(id: String, position: Int): AttachmentChunk?
    @Insert suspend fun insertAttachment(row: AttachmentRow)
    @Insert suspend fun insertChunk(chunk: AttachmentChunk)
    @Query("DELETE FROM attachments WHERE id = :id") suspend fun deleteAttachment(id: String)
    @Query("SELECT * FROM vault_items WHERE kind = :kind") fun observeItems(kind: String): Flow<List<VaultItem>>
    @Query("SELECT * FROM vault_items WHERE kind = :kind") suspend fun items(kind: String): List<VaultItem>
    @Query("SELECT * FROM vault_items WHERE kind = :kind AND id = :id") suspend fun item(kind: String, id: String): VaultItem?
    @Upsert suspend fun saveItem(item: VaultItem)
    @Query("DELETE FROM vault_items WHERE kind = :kind AND id = :id") suspend fun deleteItem(kind: String, id: String)
    @Query("SELECT `key` FROM delivered") suspend fun delivered(): List<String>
    @Upsert suspend fun recordDeliveries(rows: List<Delivered>)
    @Query("DELETE FROM delivered WHERE `key` IN (:keys)") suspend fun forgetDeliveries(keys: List<String>)
}

@Database(entities = [VaultRow::class, Delivered::class, AttachmentRow::class, AttachmentChunk::class, VaultItem::class],
    version = 3, exportSchema = true)
internal abstract class VaultDatabase : RoomDatabase() {
    abstract fun vault(): VaultDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS attachments (id TEXT NOT NULL PRIMARY KEY, documentId TEXT NOT NULL, metadata BLOB NOT NULL, FOREIGN KEY(documentId) REFERENCES records(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_attachments_documentId ON attachments (documentId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS attachment_chunks (attachmentId TEXT NOT NULL, position INTEGER NOT NULL, payload BLOB NOT NULL, PRIMARY KEY(attachmentId, position), FOREIGN KEY(attachmentId) REFERENCES attachments(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS vault_items (kind TEXT NOT NULL, id TEXT NOT NULL, payload BLOB NOT NULL, PRIMARY KEY(kind, id))")
            }
        }
    }
}
