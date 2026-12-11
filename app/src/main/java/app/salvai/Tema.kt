package app.salvai

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Laranja = Color(0xFFE4572E)

private val Claro = lightColorScheme(
    primary = Laranja,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCCF),
    onPrimaryContainer = Color(0xFF3B0D00),
    secondaryContainer = Color(0xFFFFDCCF),
    onSecondaryContainer = Color(0xFF3B0D00),
    surfaceContainerHigh = Color(0xFFF6EEE9),
    surfaceContainerHighest = Color(0xFFF1E7E1),
    background = Color(0xFFF6F3EE),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEDE7E1),
    onSurfaceVariant = Color(0xFF5B514B),
    error = Color(0xFFB3261E),
)

private val Escuro = darkColorScheme(
    primary = Color(0xFFFF8A65),
    onPrimary = Color(0xFF3B0D00),
    primaryContainer = Color(0xFF6A2410),
    onPrimaryContainer = Color(0xFFFFDCCF),
    secondaryContainer = Color(0xFF6A2410),
    onSecondaryContainer = Color(0xFFFFDCCF),
    background = Color(0xFF151210),
    surface = Color(0xFF1E1A17),
    surfaceVariant = Color(0xFF2B2521),
    onSurfaceVariant = Color(0xFFCFC4BC),
)

@Composable
fun TemaSalvai(conteudo: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Escuro else Claro, content = conteudo)
}
