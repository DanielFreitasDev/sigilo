package io.github.danielfreitasdev.sigilo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import io.github.danielfreitasdev.sigilo.data.ThemeMode

private val SigiloShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/**
 * Tema do Sigilo. As cores são fixas, da identidade do app, e não as "cores dinâmicas" tiradas do
 * papel de parede: um cofre precisa ter a mesma cara sempre, para o usuário reconhecer de relance
 * que está digitando a senha mestra no app certo.
 */
@Composable
fun SigiloTheme(themeMode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = themeMode.isDark()
    CompositionLocalProvider(LocalSigiloColors provides if (dark) DarkSigiloColors else LightSigiloColors) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = SigiloTypography,
            shapes = SigiloShapes,
            content = content
        )
    }
}
