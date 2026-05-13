package xyz.human01.router.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF0E7490),
    secondary = Color(0xFF22D3EE),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF22D3EE),
    secondary = Color(0xFF67E8F9),
)

@Composable
fun Human01Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        content = content,
    )
}
