package org.documinder.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.documinder.android.data.Validity

private const val countdownWindowDays = 365L

internal fun expiryCountdownProgress(daysRemaining: Long): Float =
    1f - daysRemaining.coerceIn(0, countdownWindowDays).toFloat() / countdownWindowDays

@Composable
internal fun ExpiryCountdownBar(daysRemaining: Long, status: Validity) {
    val colors = MaterialTheme.colorScheme
    val fill = when (status) {
        Validity.EXPIRED -> colors.error
        Validity.SOON -> colors.tertiary
        else -> colors.primary
    }
    val track = colors.outlineVariant
    val progress = expiryCountdownProgress(daysRemaining)
    // The card's countdown text gives the exact number of days.
    Canvas(Modifier.fillMaxWidth().height(3.dp)) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(track, cornerRadius = radius)
        val width = size.width * progress
        if (width > 0f) {
            val start = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
            drawRoundRect(fill, topLeft = Offset(start, 0f), size = Size(width, size.height), cornerRadius = radius)
        }
    }
}

@Composable
internal fun ReminderTimeline(offsets: Set<Int>, showHeading: Boolean = true) {
    if (offsets.isEmpty()) return
    val points = remember(offsets) { (offsets + 0).sortedDescending() }
    val colors = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showHeading) Text("Reminder schedule", Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val minCellWidth = 62.dp * fontScale.coerceAtLeast(1f)
            val cells = (maxWidth / minCellWidth).coerceIn(1f, points.size.toFloat())
            val cellWidth = maxWidth / cells
            LazyRow(Modifier.fillMaxWidth()) {
                itemsIndexed(points, key = { _, offset -> offset }) { index, offset ->
                    val expiryReminder = offset == 0 && 0 in offsets
                    val label = when {
                        expiryReminder -> "Expiry\nreminder"
                        offset == 0 -> "Expiry"
                        offset < 0 -> "${-offset}d after"
                        else -> "${offset}d"
                    }
                    val spokenLabel = when {
                        expiryReminder -> "Reminder on expiry day"
                        offset == 0 -> "Expiry day"
                        offset == -1 -> "1 day after expiry"
                        offset == 1 -> "1 day before expiry"
                        offset < 0 -> "${-offset} days after expiry"
                        else -> "$offset days before expiry"
                    }
                    Column(
                        Modifier.width(cellWidth).clearAndSetSemantics { contentDescription = spokenLabel },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                            val center = Offset(size.width / 2, size.height / 2)
                            val start = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width
                            val end = size.width - start
                            if (index > 0) drawLine(colors.outlineVariant, Offset(start, center.y), center, 2.dp.toPx())
                            if (index < points.lastIndex) drawLine(colors.outlineVariant, center, Offset(end, center.y), 2.dp.toPx())
                            drawCircle(if (offset == 0) colors.error else colors.primary,
                                radius = if (offset == 0) 6.dp.toPx() else 5.dp.toPx(), center = center)
                        }
                        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
