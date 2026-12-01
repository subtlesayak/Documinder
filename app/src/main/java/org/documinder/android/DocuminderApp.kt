package org.documinder.android

import android.app.Application
import androidx.room.Room
import org.documinder.android.data.DocumentRepository
import org.documinder.android.data.AttachmentStore
import org.documinder.android.data.CollectionStore
import org.documinder.android.data.DisplayPreferences
import org.documinder.android.data.VaultDatabase
import org.documinder.android.reminders.ReminderScheduler
import org.documinder.android.reminders.Snoozes
import org.documinder.android.security.VaultCipher
import org.documinder.android.security.PortableBackup
import org.documinder.android.security.PrivacySettings

class DocuminderApp : Application() {
    internal val database by lazy {
        Room.databaseBuilder(this, VaultDatabase::class.java, "documinder.db")
            .addMigrations(VaultDatabase.MIGRATION_1_2, VaultDatabase.MIGRATION_2_3)
            .build()
    }
    private val cipher by lazy { VaultCipher() }
    internal val documents by lazy { DocumentRepository(database.vault(), cipher) }
    internal val attachments by lazy { AttachmentStore(this, database, cipher) }
    internal val collections by lazy { CollectionStore(database.vault(), cipher) }
    internal val snoozes by lazy { Snoozes(database.vault(), cipher) }
    internal val backup by lazy { PortableBackup(this, database, cipher, documents, attachments) }
    internal val privacy by lazy { PrivacySettings(this) }
    internal val displayPreferences by lazy { DisplayPreferences(this) }

    override fun onCreate() {
        super.onCreate()
        ReminderScheduler.initialize(this)
    }
}
