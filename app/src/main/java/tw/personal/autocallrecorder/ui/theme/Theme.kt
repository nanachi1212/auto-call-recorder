package tw.personal.autocallrecorder.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Color(0xFF1A4B84),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF001C3B),
    secondary = Color(0xFF006E58),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFBEF2E1),
    onSecondaryContainer = Color(0xFF002119),
    tertiary = Color(0xFFB3261E),
    surface = Color(0xFFF8FAFD),
    surfaceVariant = Color(0xFFE9EEF6),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9C7FF),
    onPrimary = Color(0xFF003062),
    primaryContainer = Color(0xFF00468A),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFF6CDAB9),
    onSecondary = Color(0xFF00382C),
    secondaryContainer = Color(0xFF005141),
    onSecondaryContainer = Color(0xFFBEF2E1),
    tertiary = Color(0xFFF2B8B5),
    surface = Color(0xFF101318),
    surfaceVariant = Color(0xFF232830),
)

@Composable
fun AutoCallRecorderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
