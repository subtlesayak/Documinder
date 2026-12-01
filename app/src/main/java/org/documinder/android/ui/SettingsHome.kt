package org.documinder.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import org.documinder.android.R
import org.documinder.android.data.DateOrder
import org.documinder.android.reminders.ReminderScheduler
import org.documinder.android.security.PrivacyOptions

internal enum class SettingsPage(val label: String) {
    DATE_ORDER("Date order"), APPEARANCE("Appearance"), REMINDERS("Reminder health"),
    PRIVACY("Privacy and backup"), TEMPLATES("Templates")
}

@Composable
internal fun SettingsHome(
    modifier: Modifier,
    privacy: PrivacyOptions,
    dateOrder: DateOrder,
    useDeviceColors: Boolean,
    customTemplateCount: Int,
    open: (SettingsPage) -> Unit
) {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val notificationsEnabled = remember(context, lifecycle) { ReminderScheduler.canNotify(context) }
    val version = remember(context) {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }
    val colors = MaterialTheme.colorScheme

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Card(
            onClick = { open(SettingsPage.PRIVACY) },
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(colors.primaryContainer, colors.onPrimaryContainer)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIcon(SettingsPage.PRIVACY, colors.primary, colors.onPrimary)
                    Text(SettingsPage.PRIVACY.label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    SettingsChevron(colors.onPrimaryContainer)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PrivacyStatus(if (privacy.lock) "App lock on" else "App lock off")
                    PrivacyStatus(if (privacy.protectScreen) "Screenshots blocked" else "Screenshots allowed")
                }
            }
        }
        SettingsGroup("App preferences") {
            SettingsOption(SettingsPage.APPEARANCE, if (useDeviceColors) "Device colors" else "Documinder colors", open)
            SettingsDivider()
            SettingsOption(SettingsPage.DATE_ORDER, "${dateOrder.label} · ${dateOrder.example}", open)
        }
        SettingsGroup("Reminders and templates") {
            SettingsOption(SettingsPage.REMINDERS,
                if (notificationsEnabled) "Notifications on" else "Notifications off", open)
            SettingsDivider()
            val templates = when (customTemplateCount) {
                0 -> "Manage custom templates"
                1 -> "1 custom template"
                else -> "$customTemplateCount custom templates"
            }
            SettingsOption(SettingsPage.TEMPLATES, templates, open)
        }
        if (version != null) {
            Text("${stringResource(R.string.app_name)} $version",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PrivacyStatus(label: String) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerLowest, contentColor = colors.onSurface,
        shape = MaterialTheme.shapes.small) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun SettingsGroup(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun SettingsOption(page: SettingsPage, summary: String, open: (SettingsPage) -> Unit) {
    val colors = MaterialTheme.colorScheme
    ListItem(
        headlineContent = { Text(page.label) },
        supportingContent = { Text(summary) },
        leadingContent = { SettingsIcon(page, colors.secondaryContainer, colors.onSecondaryContainer) },
        trailingContent = { SettingsChevron(colors.onSurfaceVariant) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .clickable(role = Role.Button) { open(page) },
        colors = ListItemDefaults.colors(containerColor = colors.surfaceContainerLow)
    )
}

@Composable
private fun SettingsChevron(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val near = if (layoutDirection == LayoutDirection.Ltr) size.width * 0.38f else size.width * 0.62f
        val far = size.width - near
        val middle = Offset(far, size.height / 2)
        val stroke = 2.dp.toPx()
        drawLine(tint, Offset(near, size.height * 0.26f), middle, stroke, StrokeCap.Round)
        drawLine(tint, middle, Offset(near, size.height * 0.74f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun SettingsIcon(page: SettingsPage, container: Color, tint: Color) {
    Surface(color = container, shape = MaterialTheme.shapes.medium) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(22.dp)) {
                scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
                    val stroke = Stroke(1.7f, cap = StrokeCap.Round)
                    when (page) {
                        SettingsPage.PRIVACY -> {
                            drawArc(tint, 180f, 180f, false, Offset(7f, 3f), Size(10f, 12f), style = stroke)
                            drawRoundRect(tint, Offset(4f, 10f), Size(16f, 11f), CornerRadius(2f), style = stroke)
                            drawLine(tint, Offset(12f, 14.5f), Offset(12f, 17.5f), 1.7f, StrokeCap.Round)
                        }
                        SettingsPage.APPEARANCE -> {
                            drawCircle(tint, 8f, Offset(12f, 12f), style = stroke)
                            drawArc(tint, 270f, 180f, true, Offset(4f, 4f), Size(16f, 16f))
                        }
                        SettingsPage.DATE_ORDER -> {
                            drawRoundRect(tint, Offset(3.5f, 5f), Size(17f, 15.5f), CornerRadius(2f), style = stroke)
                            drawLine(tint, Offset(4f, 10f), Offset(20f, 10f), 1.7f)
                            for (x in listOf(8f, 16f)) {
                                drawLine(tint, Offset(x, 3f), Offset(x, 7f), 1.7f, StrokeCap.Round)
                            }
                            drawLine(tint, Offset(8f, 15f), Offset(14f, 15f), 1.7f, StrokeCap.Round)
                        }
                        SettingsPage.REMINDERS -> {
                            val bell = Path().apply {
                                moveTo(4.5f, 17.5f)
                                lineTo(7f, 14.5f)
                                lineTo(7f, 9.5f)
                                cubicTo(7f, 3.5f, 17f, 3.5f, 17f, 9.5f)
                                lineTo(17f, 14.5f)
                                lineTo(19.5f, 17.5f)
                                close()
                            }
                            drawPath(bell, tint, style = stroke)
                            drawArc(tint, 0f, 180f, false, Offset(9f, 17.5f), Size(6f, 6f), style = stroke)
                        }
                        SettingsPage.TEMPLATES -> {
                            drawRoundRect(tint, Offset(5f, 6f), Size(12f, 15f), CornerRadius(2f), style = stroke)
                            drawLine(tint, Offset(9f, 3f), Offset(20f, 3f), 1.7f, StrokeCap.Round)
                            drawLine(tint, Offset(20f, 3f), Offset(20f, 17f), 1.7f, StrokeCap.Round)
                            drawLine(tint, Offset(8.5f, 11f), Offset(13.5f, 11f), 1.7f, StrokeCap.Round)
                            drawLine(tint, Offset(8.5f, 15f), Offset(13.5f, 15f), 1.7f, StrokeCap.Round)
                        }
                    }
                }
            }
        }
    }
}
