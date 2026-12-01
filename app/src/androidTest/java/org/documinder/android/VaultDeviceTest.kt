package org.documinder.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.app.NotificationManager
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.documinder.android.data.AttachmentStore
import org.documinder.android.data.Document
import org.documinder.android.data.DocumentRepository
import org.documinder.android.data.VaultDatabase
import org.documinder.android.recognition.DateField
import org.documinder.android.recognition.ScanPipeline
import org.documinder.android.reminders.ReminderPlan
import org.documinder.android.reminders.ReminderScheduler
import org.documinder.android.security.PasswordBox
import org.documinder.android.security.PortableBackup
import org.documinder.android.security.VaultCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VaultDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun offlineOcrConfirmsSyntheticExpiryThenStoresAndSchedules() = runBlocking {
        val image = Bitmap.createBitmap(1600, 760, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 52f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        canvas.drawText("SYNTHETIC INSURANCE POLICY", 70f, 145f, paint)
        canvas.drawText("APPLICATION ISSUE DATE: 02 JUN 2029", 70f, 270f, paint)
        canvas.drawText("DOCUMENT ISSUE DATE: 04 JUL 2029", 70f, 395f, paint)
        canvas.drawText("EXPIRY DATE: 28 FEB 2032", 70f, 520f, paint)
        try {
            val scanner = ScanPipeline(context)
            val extracted = scanner.image(image)
            assertEquals("insurance", extracted.template.id)
            val expected = LocalDate.of(2032, 2, 28)
            val expiry = extracted.expiryOptions.single()
            assertEquals(expected, expiry.date)
            val preview = requireNotNull(scanner.imagePreviews(image).load(expiry))
            try {
                assertTrue(scanner.image(preview).candidates.any { it.date == expected })
            } finally {
                preview.recycle()
            }
            assertTrue(extracted.candidates.any { it.field == DateField.APPLICATION_ISSUE && it.date == LocalDate.of(2029, 6, 2) })
            assertTrue(extracted.candidates.any { it.field == DateField.DOCUMENT_ISSUE && it.date == LocalDate.of(2029, 7, 4) })
            Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java).build().withOpen { database ->
                val repository = DocumentRepository(database.vault(), VaultCipher())
                val confirmed = Document(title = "Synthetic end-to-end", expiry = expected, reminderOffsets = setOf(30, 1, 0))
                repository.save(confirmed)
                assertEquals(expected, repository.all().single().expiry)
                assertEquals(3, ReminderPlan.forDocument(repository.all().single(), ZoneId.systemDefault()).size)
                val encrypted = database.vault().all().single().payload
                assertFalse(encrypted.decodeToString().contains(confirmed.title))
            }
        } finally {
            image.recycle()
        }
    }

    @Test fun keystoreBindsCiphertextToItsOwner() {
        val cipher = VaultCipher()
        val bytes = "Synthetic ciphertext fixture".encodeToByteArray()
        val first = cipher.encrypt("alpha", bytes)
        val second = cipher.encrypt("alpha", bytes)
        assertFalse(first.contentEquals(second))
        assertArrayEquals(bytes, cipher.decrypt("alpha", first))
        assertThrows(AEADBadTagException::class.java) { cipher.decrypt("other", first) }
    }

    @Test fun mixedPdfReadsExpiryInsideScanWithSelectableHeader() = runBlocking {
        val fixture = File.createTempFile("synthetic-document-", ".pdf", context.cacheDir)
        try {
            val pdf = PdfDocument()
            try {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = 29f
                    typeface = Typeface.create("sans-serif", Typeface.BOLD)
                }
                val digital = pdf.startPage(PdfDocument.PageInfo.Builder(600, 320, 1).create())
                digital.canvas.drawText("SYNTHETIC INSURANCE POLICY", 25f, 95f, paint)
                digital.canvas.drawText("ISSUE DATE: 04 JUL 2029", 25f, 175f, paint)
                pdf.finishPage(digital)

                val image = Bitmap.createBitmap(600, 320, Bitmap.Config.ARGB_8888)
                try {
                    Canvas(image).apply {
                        drawColor(Color.WHITE)
                        drawText("EXPIRY DATE: 28 FEB 2032", 25f, 125f, paint)
                    }
                    val scanned = pdf.startPage(PdfDocument.PageInfo.Builder(600, 320, 2).create())
                    scanned.canvas.drawBitmap(image, 0f, 0f, null)
                    val headerPaint = Paint(paint).apply { textSize = 20f }
                    scanned.canvas.drawText("SYNTHETIC INSURANCE POLICY", 25f, 35f, headerPaint)
                    scanned.canvas.drawText("SELECTABLE HEADER FOR OFFLINE IMPORT TESTING", 25f, 65f, headerPaint)
                    pdf.finishPage(scanned)
                    fixture.outputStream().use(pdf::writeTo)
                } finally { image.recycle() }
            } finally { pdf.close() }
            val result = ScanPipeline(context).pdf(Uri.fromFile(fixture))
            assertEquals("insurance", result.template.id)
            assertTrue(result.candidates.any { it.page == 0 && it.date == LocalDate.of(2029, 7, 4) })
            assertEquals(LocalDate.of(2032, 2, 28), result.expiryOptions.single().date)
            assertEquals(1, result.expiryOptions.single().page)
        } finally { fixture.delete() }
    }

    @Test fun backupRestoresAttachmentsAndSkipsExistingDocuments() = runBlocking {
        val cipher = VaultCipher()
        Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java).build().withOpen { source ->
            Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java).build().withOpen { target ->
                val previous = Document(
                    title = "Synthetic export",
                    expiry = LocalDate.of(2032, 2, 28),
                    fields = mapOf("Document issue date" to "2029-07-04"),
                    tags = setOf("policy"),
                    reminderOffsets = setOf(-2, 0, 30),
                    customReminders = setOf(LocalDateTime.of(2032, 1, 23, 8, 30)),
                    recurrenceMonths = 12
                )
                val original = previous.renew(LocalDate.of(2033, 2, 28), LocalDate.of(2032, 2, 20))
                    .copy(fields = mapOf("Document issue date" to "2032-02-20"), tags = setOf("renewed"))
                val sourceRecords = DocumentRepository(source.vault(), cipher)
                val sourceFiles = AttachmentStore(context, source, cipher)
                val backup = PortableBackup(context, source, cipher, sourceRecords, sourceFiles)
                sourceRecords.save(original)
                val bytes = ByteArray(410_000) { (it % 127).toByte() }
                val attachmentId = UUID.randomUUID().toString()
                sourceFiles.store(original.id, attachmentId, "fixture.png", "image/png", bytes)
                val archive = PasswordBox.seal("synthetic backup passphrase".toCharArray(), backup.snapshot())

                val targetRecords = DocumentRepository(target.vault(), cipher)
                val targetFiles = AttachmentStore(context, target, cipher)
                val restore = PortableBackup(context, target, cipher, targetRecords, targetFiles)
                val opened = PasswordBox.open("synthetic backup passphrase".toCharArray(), archive)
                assertEquals(1, restore.merge(opened))
                assertEquals(original, targetRecords.all().single())
                val restoredVersion = targetRecords.all().single().history.single()
                assertEquals(previous.fields, restoredVersion.fields)
                assertEquals(previous.tags, restoredVersion.tags)
                assertEquals(previous.reminderOffsets, restoredVersion.reminderOffsets)
                assertEquals(previous.reminderTime, restoredVersion.reminderTime)
                assertEquals(previous.customReminders, restoredVersion.customReminders)
                assertEquals(previous.recurrenceMonths, restoredVersion.recurrenceMonths)
                assertArrayEquals(bytes, targetFiles.read(attachmentId))
                assertEquals(0, restore.merge(opened))
                assertFalse(source.vault().all().single().payload.contentEquals(target.vault().all().single().payload))
                targetRecords.delete(original.id)
                assertTrue(target.vault().attachments().isEmpty())
            }
        }
    }

    @Test fun originalRenewalHistoryFormatStillOpens() = runBlocking {
        val data = """
            {
              "title":"Synthetic policy", "category":"Insurance", "expiry":"2032-07-01", "notes":"",
              "archived":false, "reminderOffsets":[], "reminderTime":"09:00", "scheduleToken":"synthetic",
              "editedAt":0,
              "history":[{
                "title":"Synthetic policy", "category":"Insurance", "expiry":"2031-07-01",
                "notes":"Previous notes", "renewedOn":"2031-06-01"
              }]
            }
        """.trimIndent().encodeToByteArray()
        Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java).build().withOpen { database ->
            val version = DocumentRepository(database.vault(), VaultCipher()).decodePayload("synthetic", data).history.single()
            assertEquals(LocalDate.of(2031, 7, 1), version.expiry)
            assertEquals("Previous notes", version.notes)
            assertTrue(version.fields.isEmpty())
            assertEquals(null, version.reminderTime)
        }
    }

    @Test fun roomMigrationPreservesExistingRecordsAndDeliveryState() = runBlocking {
        val filename = "migration-${UUID.randomUUID()}.db"
        val openHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(filename)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE records (id TEXT NOT NULL PRIMARY KEY, payload BLOB NOT NULL)")
                        db.execSQL("CREATE TABLE delivered (`key` TEXT NOT NULL PRIMARY KEY)")
                        db.execSQL("INSERT INTO records VALUES ('fixture', X'CAFE')")
                        db.execSQL("INSERT INTO delivered VALUES ('synthetic-delivery')")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                }).build()
        )
        try {
            openHelper.writableDatabase
            openHelper.close()
            Room.databaseBuilder(context, VaultDatabase::class.java, filename)
                .addMigrations(VaultDatabase.MIGRATION_1_2, VaultDatabase.MIGRATION_2_3).build().withOpen { migrated ->
                    assertArrayEquals(byteArrayOf(0xca.toByte(), 0xfe.toByte()), migrated.vault().find("fixture")?.payload)
                    assertEquals(listOf("synthetic-delivery"), migrated.vault().delivered())
                    assertTrue(migrated.vault().attachments().isEmpty())
                }
        } finally {
            openHelper.close()
            context.deleteDatabase(filename)
        }
    }

    @Test fun dueNotificationSnoozesAndCancelsLocally() = runBlocking {
        assumeTrue(ReminderScheduler.canNotify(context))
        val app = context.applicationContext as DocuminderApp
        val manager = context.getSystemService(NotificationManager::class.java)
        val time = LocalDateTime.now().minusMinutes(2).withSecond(0).withNano(0)
        val document = Document(title = "Synthetic reminder", expiry = time.toLocalDate(),
            reminderOffsets = setOf(0), reminderTime = time.toLocalTime(), customReminders = setOf(time))
        val occurrence = ReminderPlan.forDocument(document, ZoneId.systemDefault()).single()
        assertEquals(2, occurrence.keys.size)
        val key = occurrence.key
        app.documents.save(document)
        try {
            ReminderScheduler.reconcile(app)
            val posted = withTimeout(45_000) {
                var active = manager.activeNotifications.firstOrNull { it.tag == key }
                while (active == null || !app.database.vault().delivered().containsAll(occurrence.keys)) {
                    delay(250)
                    active = manager.activeNotifications.firstOrNull { it.tag == key }
                }
                active
            }
            assertEquals(2, posted.notification.actions.size)
            assertEquals(1, manager.activeNotifications.count { it.tag in occurrence.keys })
            posted.notification.actions.first().actionIntent.send()
            withTimeout(45_000) {
                while (manager.activeNotifications.any { it.tag == key } ||
                    app.database.vault().item("snooze", key) == null) delay(250)
            }
        } finally {
            app.documents.delete(document.id)
            ReminderScheduler.reconcile(app)
            manager.cancel(key, ReminderScheduler.NOTIFICATION_ID)
        }
        withTimeout(30_000) {
            while (app.database.vault().item("snooze", key) != null) delay(250)
        }
    }

    private inline fun <T> VaultDatabase.withOpen(block: (VaultDatabase) -> T): T =
        try { block(this) } finally { close() }
}
