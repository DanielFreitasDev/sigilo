package io.github.danielfreitasdev.sigilo.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

internal val DarkScheme = darkColorScheme(
    primary = Color(0xFFA99BFF),
    onPrimary = Color(0xFF1A1050),
    primaryContainer = Color(0xFF2C2570),
    onPrimaryContainer = Color(0xFFE4DFFF),
    secondary = Color(0xFF67E3F0),
    onSecondary = Color(0xFF003740),
    secondaryContainer = Color(0xFF0E3A45),
    onSecondaryContainer = Color(0xFFB8F3FA),
    tertiary = Color(0xFF6EE7B7),
    onTertiary = Color(0xFF00382A),
    tertiaryContainer = Color(0xFF0D3B2E),
    onTertiaryContainer = Color(0xFFB6F5DC),
    error = Color(0xFFFF8A9B),
    onError = Color(0xFF55101F),
    errorContainer = Color(0xFF4A1622),
    onErrorContainer = Color(0xFFFFD9DE),
    background = Color(0xFF0A0D14),
    onBackground = Color(0xFFE8ECF8),
    surface = Color(0xFF0A0D14),
    onSurface = Color(0xFFE8ECF8),
    surfaceVariant = Color(0xFF1C2233),
    onSurfaceVariant = Color(0xFFA3ADC9),
    surfaceContainerLowest = Color(0xFF070910),
    surfaceContainerLow = Color(0xFF10141F),
    surfaceContainer = Color(0xFF141927),
    surfaceContainerHigh = Color(0xFF1A2032),
    surfaceContainerHighest = Color(0xFF222A40),
    outline = Color(0xFF5E6A8E),
    outlineVariant = Color(0xFF252D44),
    inverseSurface = Color(0xFFE8ECF8),
    inverseOnSurface = Color(0xFF151A28),
    inversePrimary = Color(0xFF5B4BDB),
    surfaceTint = Color(0xFFA99BFF)
)

internal val LightScheme = lightColorScheme(
    primary = Color(0xFF5B4BDB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE6E2FF),
    onPrimaryContainer = Color(0xFF1B1259),
    secondary = Color(0xFF007A8C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFF4FA),
    onSecondaryContainer = Color(0xFF00363F),
    tertiary = Color(0xFF0A8A5F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCDF5E3),
    onTertiaryContainer = Color(0xFF003824),
    error = Color(0xFFC62842),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDADF),
    onErrorContainer = Color(0xFF5C0F1E),
    background = Color(0xFFF5F6FB),
    onBackground = Color(0xFF131728),
    surface = Color(0xFFF5F6FB),
    onSurface = Color(0xFF131728),
    surfaceVariant = Color(0xFFE4E7F2),
    onSurfaceVariant = Color(0xFF545D7A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEEF0F8),
    surfaceContainerHighest = Color(0xFFE6E9F4),
    outline = Color(0xFF7B85A5),
    outlineVariant = Color(0xFFD9DDEB),
    inverseSurface = Color(0xFF1C2233),
    inverseOnSurface = Color(0xFFF0F2FA),
    inversePrimary = Color(0xFFA99BFF),
    surfaceTint = Color(0xFF5B4BDB)
)

/** Cores da identidade do Sigilo que não cabem nos papéis do Material 3. */
@Immutable
data class SigiloColors(
    /** Gradiente da marca (decorativo: ícone, brilhos, anéis). */
    val brand: List<Color>,
    /** Gradiente dos botões principais; escuro o bastante para texto branco (contraste ≥ 4,5:1). */
    val action: List<Color>,
    /** Manchas de luz do fundo animado. */
    val aurora: List<Color>,
    val glass: Color,
    val glassBorder: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    /** Números e símbolos de uma senha ganham cor própria, para não confundir 0 com O ou 1 com l. */
    val passwordDigit: Color,
    val passwordSymbol: Color,
    /** Do vermelho ao verde, uma cor por nota de força (0 a 4). */
    val strength: List<Color>,
    /** Pares de cores dos avatares dos itens. */
    val avatars: List<List<Color>>
)

private val Avatars = listOf(
    listOf(Color(0xFF7C5CFF), Color(0xFF4F8CFF)),
    listOf(Color(0xFF0EA5B7), Color(0xFF2563EB)),
    listOf(Color(0xFF0E9F6E), Color(0xFF0D7FA8)),
    listOf(Color(0xFFE0518A), Color(0xFF8B5CF6)),
    listOf(Color(0xFFE2703A), Color(0xFFD9466F)),
    listOf(Color(0xFF5B6CFF), Color(0xFF9C4DEB))
)

internal val DarkSigiloColors = SigiloColors(
    brand = listOf(Color(0xFF8E72FF), Color(0xFF4F8CFF), Color(0xFF22D3EE)),
    action = listOf(Color(0xFF7357F6), Color(0xFF3F6BF2)),
    aurora = listOf(Color(0x667C5CFF), Color(0x4022D3EE), Color(0x4D3B6BFF)),
    glass = Color(0xB8141927),
    glassBorder = Color(0x26FFFFFF),
    success = Color(0xFF6EE7B7),
    warning = Color(0xFFFFC857),
    danger = Color(0xFFFF8A9B),
    passwordDigit = Color(0xFF67E3F0),
    passwordSymbol = Color(0xFFFFB86B),
    strength = listOf(Color(0xFFFF6B81), Color(0xFFFF9F5A), Color(0xFFFFD166), Color(0xFF7BE495), Color(0xFF34E0C4)),
    avatars = Avatars
)

internal val LightSigiloColors = SigiloColors(
    brand = listOf(Color(0xFF7C5CFF), Color(0xFF4F8CFF), Color(0xFF22D3EE)),
    action = listOf(Color(0xFF6A4DF0), Color(0xFF3B63EA)),
    aurora = listOf(Color(0x387C5CFF), Color(0x3322D3EE), Color(0x294F8CFF)),
    glass = Color(0xD9FFFFFF),
    glassBorder = Color(0xFFFFFFFF),
    success = Color(0xFF0A8A5F),
    warning = Color(0xFF9A6700),
    danger = Color(0xFFC62842),
    passwordDigit = Color(0xFF0369A1),
    passwordSymbol = Color(0xFFC2410C),
    strength = listOf(Color(0xFFD92D4A), Color(0xFFD9622B), Color(0xFFB7860B), Color(0xFF2E9E5B), Color(0xFF0B9A86)),
    avatars = Avatars
)

val LocalSigiloColors = staticCompositionLocalOf { DarkSigiloColors }
