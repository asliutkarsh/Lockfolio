package dev.paperkeep.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import dev.paperkeep.app.R
import dev.paperkeep.core.ItemType

/** Paper and bottle green. The types of items bring the other colours. */
private val Light = lightColorScheme(
    primary = Color(0xFF1D5B4B), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE7DD), onPrimaryContainer = Color(0xFF0B3A2D),
    secondary = Color(0xFF4A635B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE8E2), onSecondaryContainer = Color(0xFF1B2F28),
    tertiary = Color(0xFF7A4A00), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCE7C6), onTertiaryContainer = Color(0xFF4F2F00),
    background = Color(0xFFF4F7F5), onBackground = Color(0xFF16201C),
    surface = Color(0xFFF4F7F5), onSurface = Color(0xFF16201C),
    surfaceVariant = Color(0xFFE4EBE7), onSurfaceVariant = Color(0xFF515E59),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFE4EBE7),
    outline = Color(0xFF75827D), outlineVariant = Color(0xFFD3DCD7),
    inverseSurface = Color(0xFF24302B), inverseOnSurface = Color(0xFFEDF2EF), inversePrimary = Color(0xFF9AD6C0),
    error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF5F1412),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9AD6C0), onPrimary = Color(0xFF05382B),
    primaryContainer = Color(0xFF1C4A3C), onPrimaryContainer = Color(0xFFC4EBDD),
    secondary = Color(0xFFB1CCC1), onSecondary = Color(0xFF1C352D),
    secondaryContainer = Color(0xFF2A3B34), onSecondaryContainer = Color(0xFFD3E5DC),
    tertiary = Color(0xFFF0C27B), onTertiary = Color(0xFF422B00),
    tertiaryContainer = Color(0xFF4A3410), onTertiaryContainer = Color(0xFFFFDDAA),
    background = Color(0xFF0F1412), onBackground = Color(0xFFE6ECE9),
    surface = Color(0xFF0F1412), onSurface = Color(0xFFE6ECE9),
    surfaceVariant = Color(0xFF2A332F), onSurfaceVariant = Color(0xFFA8B4AF),
    surfaceContainerLowest = Color(0xFF0B0F0D), surfaceContainerLow = Color(0xFF171D1A), surfaceContainer = Color(0xFF1A211E),
    surfaceContainerHigh = Color(0xFF222A26), surfaceContainerHighest = Color(0xFF2C3531),
    outline = Color(0xFF7F8C86), outlineVariant = Color(0xFF35403B),
    inverseSurface = Color(0xFFE6ECE9), inverseOnSurface = Color(0xFF24302B), inversePrimary = Color(0xFF1D5B4B),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF5F1412), onErrorContainer = Color(0xFFF9DEDC),
)

@Composable
fun PaperkeepTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

/** The colour of a type of item: the paper, and the ink on it. */
class Tint(val paper: Color, val ink: Color)

val ItemType.tint: Tint
    @Composable @ReadOnlyComposable
    get() {
        val isDark = isSystemInDarkTheme()
        return when (this) {
            ItemType.IDENTITY -> if (isDark) Tint(Color(0xFF1C3350), Color(0xFFA9C9F8)) else Tint(Color(0xFFDBE7FA), Color(0xFF1F4E93))
            ItemType.CARD -> if (isDark) Tint(Color(0xFF342859), Color(0xFFCDBCF9)) else Tint(Color(0xFFE8E0FA), Color(0xFF593A9C))
            ItemType.BANK -> if (isDark) Tint(Color(0xFF1C3A26), Color(0xFFA6D9B2)) else Tint(Color(0xFFDAEDDC), Color(0xFF226338))
            ItemType.INSURANCE -> if (isDark) Tint(Color(0xFF11393D), Color(0xFF94D5DB)) else Tint(Color(0xFFD3EDEF), Color(0xFF0F5C63))
            ItemType.VEHICLE -> if (isDark) Tint(Color(0xFF4A2716), Color(0xFFF4BA9E)) else Tint(Color(0xFFFAE2D7), Color(0xFF8F3E1A))
            ItemType.WARRANTY -> if (isDark) Tint(Color(0xFF3D3009), Color(0xFFE9CB79)) else Tint(Color(0xFFF8EAC6), Color(0xFF6E4E00))
            ItemType.NOTE -> if (isDark) Tint(Color(0xFF2C3431), Color(0xFFC4CECA)) else Tint(Color(0xFFE3E8E6), Color(0xFF47524E))
            ItemType.CUSTOM -> if (isDark) Tint(Color(0xFF462038), Color(0xFFF1B3CF)) else Tint(Color(0xFFF8DEEA), Color(0xFF8A2B5A))
        }
    }

val ItemType.icon: Int
    get() = when (this) {
        ItemType.IDENTITY -> R.drawable.ic_identity
        ItemType.CARD -> R.drawable.ic_card
        ItemType.BANK -> R.drawable.ic_bank
        ItemType.INSURANCE -> R.drawable.ic_insurance
        ItemType.VEHICLE -> R.drawable.ic_vehicle
        ItemType.WARRANTY -> R.drawable.ic_warranty
        ItemType.NOTE -> R.drawable.ic_note
        ItemType.CUSTOM -> R.drawable.ic_custom
    }
