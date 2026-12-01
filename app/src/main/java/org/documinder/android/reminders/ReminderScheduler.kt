package org.documinder.android.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import org.documinder.android.DocuminderApp
import org.documinder.android.MainActivity
import org.documinder.android.R
import org.documinder.android.data.Delivered
import org.documinder.android.data.Document
import org.documinder.android.data.VaultDao
import org.documinder.android.data.VaultItem
import org.documinder.android.security.VaultCipher
import org.documinder.android.widgets.ExpiryWidget
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

internal object ReminderScheduler {
    const val ALARM_ACTION = "org.documinder.android.RECONCILE_REMINDERS"
    const val CHANNEL = "validity"
    const val CHECK_PREFS = "reminder-health"
    const val LAST_CHECK = "last-check"
    const val OPEN_RENEWAL = "renew-document"
    const val OCCURRENCE_KEY = "occurrence-key"
    const val NOTIFICATION_TAG = "notification-tag"
    const val NOTIFICATION_ID = 1
    const val ACTION_SNOOZE = "org.documinder.android.SNOOZE_REMINDER"

    fun initialize(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Document reminders", NotificationManager.IMPORTANCE_DEFAULT)
        )
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "reminder-fallback", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderFallback>(6, TimeUnit.HOURS).build()
        )
    }

    fun reconcile(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "reconcile-reminders", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>().build()
        )
    }

    fun schedule(context: Context, next: Instant?) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val wakeup = PendingIntent.getBroadcast(
            context, 0, Intent(context, RescheduleReceiver::class.java).setAction(ALARM_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        if (next == null) alarm.cancel(wakeup)
        else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), wakeup)
    }

    fun canNotify(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            context.getSystemService(NotificationManager::class.java)
                .getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
}

class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderScheduler.ALARM_ACTION, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> ReminderScheduler.reconcile(context)
        }
    }
}

class ReminderFallback(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        ReminderScheduler.reconcile(applicationContext)
        return Result.success()
    }
}

class ReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        reconcile()
        Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Result.retry()
    }

    private suspend fun reconcile() {
        val context = applicationContext
        val app = context as DocuminderApp
        val now = Instant.now()
        app.database.withTransaction { reconcileVault(app, now) }
        context.getSharedPreferences(ReminderScheduler.CHECK_PREFS, Context.MODE_PRIVATE)
            .edit().putLong(ReminderScheduler.LAST_CHECK, now.toEpochMilli()).apply()
        ExpiryWidget.refresh(context)
    }

    private suspend fun reconcileVault(app: DocuminderApp, now: Instant) {
        val context = applicationContext
        val dao = app.database.vault()
        val zone = ZoneId.systemDefault()
        val documents = app.documents.all()
        val planned = documents.flatMap { record -> ReminderPlan.forDocument(record, zone).map { Planned(it, record, it.key) } }
        val baseKeys = planned.flatMapTo(mutableSetOf()) { it.occurrence.keys }
        val snoozed = app.snoozes.pending(baseKeys).toMap()
        val deliveries = planned + planned.mapNotNull { item ->
            val snooze = item.occurrence.keys.mapNotNull { key -> snoozed[key]?.let { key to it } }
                .maxByOrNull { it.second } ?: return@mapNotNull null
            item.copy(occurrence = ReminderPlan.snoozed(snooze.first, snooze.second))
        }
        val occurrences = deliveries.map { it.occurrence }
        val active = occurrences.flatMapTo(mutableSetOf()) { it.keys }
        val retained = documents.filter { it.archived || it.needsVerification }
            .flatMapTo(active.toMutableSet()) { ReminderPlan.retainedKeys(it, zone) }
        val delivered = dao.delivered().toSet()
        val manager = context.getSystemService(NotificationManager::class.java)
        (delivered - active).forEach { manager.cancel(it, ReminderScheduler.NOTIFICATION_ID) }
        (delivered - retained).chunked(500).forEach { dao.forgetDeliveries(it) }

        if (ReminderScheduler.canNotify(context)) {
            val openApp = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val due = ReminderPlan.due(occurrences, delivered, now).mapTo(mutableSetOf()) { it.key }
            for (item in deliveries.filter { it.occurrence.key in due }) {
                val key = item.occurrence.key
                val snooze = PendingIntent.getBroadcast(context, 0,
                    Intent(context, SnoozeReceiver::class.java).setAction(ReminderScheduler.ACTION_SNOOZE)
                        .setData(Uri.parse("documinder-internal://snooze/$key"))
                        .putExtra(ReminderScheduler.OCCURRENCE_KEY, item.originalKey)
                        .putExtra(ReminderScheduler.NOTIFICATION_TAG, key),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val renew = PendingIntent.getActivity(context, 0,
                    Intent(context, MainActivity::class.java).setData(Uri.parse("documinder-internal://renew/${item.document.id}"))
                        .putExtra(ReminderScheduler.OPEN_RENEWAL, item.document.id)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL)
                    .setSmallIcon(R.drawable.ic_reminder)
                    .setContentTitle("Document reminder")
                    .setContentText("Open Documinder to review your documents.")
                    .setContentIntent(openApp)
                    .addAction(R.drawable.ic_reminder, "Snooze 1 hour", snooze)
                    .addAction(R.drawable.ic_reminder, "Mark as renewed", renew)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                    .build()
                manager.notify(key, ReminderScheduler.NOTIFICATION_ID, notification)
                dao.recordDeliveries(item.occurrence.keys.map(::Delivered))
            }
        }
        ReminderScheduler.schedule(context, ReminderPlan.next(occurrences, now))
    }

    private data class Planned(val occurrence: Occurrence, val document: Document, val originalKey: String)
}

class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderScheduler.ACTION_SNOOZE) return
        val key = intent.getStringExtra(ReminderScheduler.OCCURRENCE_KEY) ?: return
        val tag = intent.getStringExtra(ReminderScheduler.NOTIFICATION_TAG) ?: return
        val work = OneTimeWorkRequestBuilder<SnoozeWorker>()
            .setInputData(workDataOf(ReminderScheduler.OCCURRENCE_KEY to key, ReminderScheduler.NOTIFICATION_TAG to tag))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("snooze-$tag", ExistingWorkPolicy.KEEP, work)
    }
}

class SnoozeWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as DocuminderApp
        val key = inputData.getString(ReminderScheduler.OCCURRENCE_KEY) ?: return Result.failure()
        val tag = inputData.getString(ReminderScheduler.NOTIFICATION_TAG) ?: return Result.failure()
        val zone = ZoneId.systemDefault()
        return try {
            val scheduled = app.database.withTransaction {
                val stillActive = app.documents.all().any { doc ->
                    ReminderPlan.forDocument(doc, zone).any { key in it.keys }
                }
                if (stillActive) app.snoozes.save(key, Instant.now().plusSeconds(3600))
                stillActive
            }
            if (scheduled) {
                app.getSystemService(NotificationManager::class.java).cancel(tag, ReminderScheduler.NOTIFICATION_ID)
                ReminderScheduler.reconcile(app)
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

internal class Snoozes(private val dao: VaultDao, private val cipher: VaultCipher) {
    suspend fun save(key: String, whenToNotify: Instant) {
        val payload = whenToNotify.toString().encodeToByteArray()
        try { dao.saveItem(VaultItem(KIND, key, cipher.encrypt("snooze:$key", payload))) }
        finally { payload.fill(0) }
    }

    suspend fun pending(active: Set<String>): List<Pair<String, Instant>> = buildList {
        for (row in dao.items(KIND)) {
            if (row.id in active) {
                val plain = cipher.decrypt("snooze:${row.id}", row.payload)
                try { add(row.id to Instant.parse(plain.decodeToString())) }
                finally { plain.fill(0) }
            } else {
                dao.deleteItem(KIND, row.id)
            }
        }
    }

    private companion object { const val KIND = "snooze" }
}
