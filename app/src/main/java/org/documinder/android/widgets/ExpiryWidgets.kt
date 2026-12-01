package org.documinder.android.widgets

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CancellationException
import org.documinder.android.DocuminderApp
import org.documinder.android.MainActivity
import org.documinder.android.data.Validity

class ExpiryWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ExpiryWidget(countdown = false)
}

class CountdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ExpiryWidget(countdown = true)
}

internal class ExpiryWidget(private val countdown: Boolean) : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as DocuminderApp
        val today = LocalDate.now()
        val data = try { app.documents.all().filterNot { it.archived || it.needsVerification } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
        val count = data?.count { it.validity(today) == Validity.SOON }
        val next = data?.mapNotNull { it.expiry }?.filter { it >= today }?.minOrNull()
        val days = next?.let { ChronoUnit.DAYS.between(today, it) }
        val caption = when {
            data == null -> "Open Documinder"
            !countdown -> when (count) {
                0 -> "Nothing due soon"
                1 -> "1 document due soon"
                else -> "$count documents due soon"
            }
            days == null -> "No upcoming dates"
            days == 0L -> "Due today"
            days == 1L -> "1 day"
            else -> "$days days"
        }
        val openApp = Intent(context, MainActivity::class.java)
        provideContent { GlanceTheme { Content(if (countdown) "Next expiration" else "Upcoming expirations", caption, openApp) } }
    }

    @Composable
    private fun Content(title: String, text: String, openApp: Intent) {
        val colors = GlanceTheme.colors
        Column(
            modifier = GlanceModifier.fillMaxSize().appWidgetBackground().background(colors.widgetBackground)
                .clickable(actionStartActivity(openApp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.Start
        ) {
            Text(title, style = TextStyle(color = colors.onSurfaceVariant, fontWeight = FontWeight.Medium, fontSize = 12.sp))
            Spacer(GlanceModifier.height(5.dp))
            Text(text, style = TextStyle(color = colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 18.sp), maxLines = 2)
        }
    }

    companion object {
        suspend fun refresh(context: Context) {
            ExpiryWidget(countdown = false).updateAll(context)
            ExpiryWidget(countdown = true).updateAll(context)
        }
    }
}
