package org.documinder.android.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

private val light = lightColorScheme(
    primary = Color(0xFF126039), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEFD9), onPrimaryContainer = Color(0xFF103B23),
    secondary = Color(0xFF3F6049), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9EFDA), onSecondaryContainer = Color(0xFF175333),
    tertiary = Color(0xFF805300), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFEDCE), onTertiaryContainer = Color(0xFF673B00),
    error = Color(0xFFA12A27), onError = Color.White,
    errorContainer = Color(0xFFFCE0DB), onErrorContainer = Color(0xFF771D18),
    background = Color(0xFFFDFBF6), onBackground = Color(0xFF1B211B),
    surface = Color(0xFFFDFBF6), onSurface = Color(0xFF1B211B),
    surfaceVariant = Color(0xFFE5EBE0), onSurfaceVariant = Color(0xFF444E45),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F5EE),
    surfaceContainer = Color(0xFFF0F1E9), surfaceContainerHigh = Color(0xFFE9EBE2),
    surfaceContainerHighest = Color(0xFFE2E7DD), surfaceDim = Color(0xFFDBE0D6),
    surfaceBright = Color(0xFFFDFBF6), surfaceTint = Color(0xFF126039),
    outline = Color(0xFF6A766B), outlineVariant = Color(0xFFBAC6BA),
    inverseSurface = Color(0xFF2B352D), inverseOnSurface = Color(0xFFF2F6EC),
    inversePrimary = Color(0xFF9ED5AD)
)

private val dark = darkColorScheme(
    primary = Color(0xFFA3D9B0), onPrimary = Color(0xFF103B23),
    primaryContainer = Color(0xFF204E33), onPrimaryContainer = Color(0xFFD2F0D7),
    secondary = Color(0xFFACCDB3), onSecondary = Color(0xFF193825),
    secondaryContainer = Color(0xFF274E35), onSecondaryContainer = Color(0xFFD6EFDA),
    tertiary = Color(0xFFF5BE66), onTertiary = Color(0xFF422900),
    tertiaryContainer = Color(0xFF4F340A), onTertiaryContainer = Color(0xFFFFDCA7),
    error = Color(0xFFFFB4AB), onError = Color(0xFF5C1713),
    errorContainer = Color(0xFF702722), onErrorContainer = Color(0xFFFFDAD4),
    background = Color(0xFF141A15), onBackground = Color(0xFFE5EBE2),
    surface = Color(0xFF141A15), onSurface = Color(0xFFE5EBE2),
    surfaceVariant = Color(0xFF3B493D), onSurfaceVariant = Color(0xFFC4D0C3),
    surfaceContainerLowest = Color(0xFF0F1510), surfaceContainerLow = Color(0xFF1B231C),
    surfaceContainer = Color(0xFF202921), surfaceContainerHigh = Color(0xFF283229),
    surfaceContainerHighest = Color(0xFF323D33), surfaceDim = Color(0xFF141A15),
    surfaceBright = Color(0xFF343E35), surfaceTint = Color(0xFFA3D9B0),
    outline = Color(0xFF9BAA9B), outlineVariant = Color(0xFF485649),
    inverseSurface = Color(0xFFE5EBE2), inverseOnSurface = Color(0xFF273328),
    inversePrimary = Color(0xFF126039)
)

@Composable
internal fun DocuminderTheme(useDeviceColors: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val darkMode = isSystemInDarkTheme()
    val colors = if (useDeviceColors && Build.VERSION.SDK_INT >= 31) {
        if (darkMode) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (darkMode) dark else light
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
internal fun AppearanceSettings(useDeviceColors: Boolean, change: (Boolean) -> Unit) {
    val supported = Build.VERSION.SDK_INT >= 31
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(useDeviceColors && supported, enabled = supported, role = Role.Switch, onValueChange = change),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Use device colors", style = MaterialTheme.typography.titleMedium)
            Text(if (supported) "Match your Android wallpaper colors." else "Available on Android 12 and newer.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(useDeviceColors && supported, onCheckedChange = null, enabled = supported)
    }
}
