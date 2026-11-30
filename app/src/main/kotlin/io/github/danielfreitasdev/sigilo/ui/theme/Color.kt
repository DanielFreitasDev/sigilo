package io.github.danielfreitasdev.sigilo.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * Identidade: o selo de jade. "Sigilo" vem do latim sigillum, o pequeno selo que lacrava uma carta.
 *
 * A paleta tem uma única cor de marca, o jade, sobre neutros levemente esverdeados (obsidiana no
 * escuro, papel no claro). As outras duas cores só aparecem quando significam algo: âmbar para
 * atenção e vermelho para perigo. Nenhuma cor é decorativa.
 *
 * Todo par (texto, fundo) usado nas telas é conferido por ThemeContrastTest contra a WCAG 2.2:
 * 4,5:1 para texto e 3:1 para contornos e ícones.
 */

private val Jade = Color(0xFF7FDDB6)
private val JadeDeep = Color(0xFF0E6B4E)

internal val DarkScheme = darkColorScheme(
    primary = Jade,
    onPrimary = Color(0xFF00301F),
    primaryContainer = Color(0xFF103B2C),
    onPrimaryContainer = Color(0xFFB4F0D6),
    secondary = Color(0xFFA9CDBB),
    onSecondary = Color(0xFF14362A),
    secondaryContainer = Color(0xFF21302A),
    onSecondaryContainer = Color(0xFFCFE9DC),
    // Sem terceira cor de marca: o papel "terciário" do Material repete o secundário.
    tertiary = Color(0xFFA9CDBB),
    onTertiary = Color(0xFF14362A),
    tertiaryContainer = Color(0xFF21302A),
    onTertiaryContainer = Color(0xFFCFE9DC),
    error = Color(0xFFFF9A92),
    onError = Color(0xFF5F1412),
    errorContainer = Color(0xFF4A1917),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0B0D0C),
    onBackground = Color(0xFFECEFED),
    surface = Color(0xFF0B0D0C),
    onSurface = Color(0xFFECEFED),
    surfaceVariant = Color(0xFF1F2422),
    onSurfaceVariant = Color(0xFFA7B0AB),
    surfaceDim = Color(0xFF0B0D0C),
    surfaceBright = Color(0xFF2D3431),
    surfaceContainerLowest = Color(0xFF070908),
    surfaceContainerLow = Color(0xFF141816),
    surfaceContainer = Color(0xFF191D1B),
    surfaceContainerHigh = Color(0xFF1F2422),
    surfaceContainerHighest = Color(0xFF272D2A),
    outline = Color(0xFF7A847F),
    outlineVariant = Color(0xFF2D3431),
    inverseSurface = Color(0xFFECEFED),
    inverseOnSurface = Color(0xFF1A1E1C),
    inversePrimary = JadeDeep,
    scrim = Color(0xFF000000),
    surfaceTint = Jade
)

internal val LightScheme = lightColorScheme(
    primary = JadeDeep,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDEEDD),
    onPrimaryContainer = Color(0xFF063D2B),
    secondary = Color(0xFF3F6654),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDFEAE4),
    onSecondaryContainer = Color(0xFF1B3A2D),
    tertiary = Color(0xFF3F6654),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDFEAE4),
    onTertiaryContainer = Color(0xFF1B3A2D),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF5F6F4),
    onBackground = Color(0xFF111412),
    surface = Color(0xFFF5F6F4),
    onSurface = Color(0xFF111412),
    surfaceVariant = Color(0xFFE8EBE7),
    onSurfaceVariant = Color(0xFF55605A),
    surfaceDim = Color(0xFFE1E5E0),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEEF0ED),
    surfaceContainerHigh = Color(0xFFE8EBE7),
    surfaceContainerHighest = Color(0xFFE1E5E0),
    outline = Color(0xFF77817B),
    outlineVariant = Color(0xFFDADFDA),
    inverseSurface = Color(0xFF1F2422),
    inverseOnSurface = Color(0xFFEEF1EE),
    inversePrimary = Jade,
    scrim = Color(0xFF000000),
    surfaceTint = JadeDeep
)

/** Cores da identidade do Sigilo que não cabem nos papéis do Material 3. */
@Immutable
data class SigiloColors(
    val isDark: Boolean,
    /** Atenção: senha perto de vencer, aviso que pede leitura. */
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    /** Do vermelho ao jade, uma cor por nota de força (0 a 4). A nota máxima é a cor da marca. */
    val strength: List<Color>,
    /** Números e símbolos de uma senha ganham cor própria, para não confundir 0 com O ou 1 com l. */
    val passwordDigit: Color,
    val passwordSymbol: Color,
    /** Relevo do selo da marca: do ponto de luz à sombra. */
    val seal: List<Color>,
    /** Cor do buraco da fechadura e das gravações sobre o selo. */
    val sealInk: Color,
    /** Véu que tinge o conteúdo desfocado atrás das barras de vidro. */
    val glass: Color,
    /** Fio de luz na borda do vidro. */
    val glassEdge: Color
)

internal val DarkSigiloColors = SigiloColors(
    isDark = true,
    warning = Color(0xFFF2C25B),
    warningContainer = Color(0xFF3A2E12),
    onWarningContainer = Color(0xFFF6D48A),
    strength = listOf(Color(0xFFFF9A92), Color(0xFFFFAD73), Color(0xFFF2C25B), Color(0xFFB5DB7C), Jade),
    passwordDigit = Jade,
    passwordSymbol = Color(0xFFF2C25B),
    seal = listOf(Color(0xFFB9F5DC), Color(0xFF7FDDB6), Color(0xFF3FA883)),
    sealInk = Color(0xFF06231A),
    glass = Color(0xB8141816),
    glassEdge = Color(0x24FFFFFF)
)

internal val LightSigiloColors = SigiloColors(
    isDark = false,
    warning = Color(0xFF855600),
    warningContainer = Color(0xFFFBEBC8),
    onWarningContainer = Color(0xFF5F3E00),
    strength = listOf(Color(0xFFB3261E), Color(0xFFA8480A), Color(0xFF855600), Color(0xFF456F12), JadeDeep),
    passwordDigit = JadeDeep,
    passwordSymbol = Color(0xFF855600),
    seal = listOf(Color(0xFF3FB389), Color(0xFF16805E), Color(0xFF0A5A41)),
    sealInk = Color(0xFFF5F6F4),
    glass = Color(0xC7FFFFFF),
    glassEdge = Color(0xFFFFFFFF)
)

val LocalSigiloColors = staticCompositionLocalOf { DarkSigiloColors }

/** Par (texto, fundo) de um tema, com o contraste mínimo exigido. Lido só pelo teste de contraste. */
internal data class ContrastPair(val name: String, val foreground: Color, val background: Color, val minimum: Double)

private const val TEXT = 4.5
private const val GRAPHIC = 3.0

/**
 * Todos os pares de cor que as telas usam. Acrescente aqui ao combinar um papel com um fundo novo:
 * o teste de contraste passa a cobri-lo nos dois temas.
 */
internal fun contrastPairs(scheme: ColorScheme, sigilo: SigiloColors): List<ContrastPair> {
    val surfaces = listOf(
        "background" to scheme.background,
        "surfaceContainerLow" to scheme.surfaceContainerLow,
        "surfaceContainer" to scheme.surfaceContainer,
        "surfaceContainerHigh" to scheme.surfaceContainerHigh,
        "surfaceContainerHighest" to scheme.surfaceContainerHighest
    )
    val overSurfaces = buildList {
        for ((surfaceName, surface) in surfaces) {
            add(ContrastPair("onSurface sobre $surfaceName", scheme.onSurface, surface, TEXT))
            add(ContrastPair("onSurfaceVariant sobre $surfaceName", scheme.onSurfaceVariant, surface, TEXT))
            add(ContrastPair("primary sobre $surfaceName", scheme.primary, surface, TEXT))
            add(ContrastPair("error sobre $surfaceName", scheme.error, surface, TEXT))
            add(ContrastPair("warning sobre $surfaceName", sigilo.warning, surface, TEXT))
            add(ContrastPair("dígito de senha sobre $surfaceName", sigilo.passwordDigit, surface, TEXT))
            add(ContrastPair("símbolo de senha sobre $surfaceName", sigilo.passwordSymbol, surface, TEXT))
            add(ContrastPair("outline sobre $surfaceName", scheme.outline, surface, GRAPHIC))
            sigilo.strength.forEachIndexed { level, color ->
                add(ContrastPair("força $level sobre $surfaceName", color, surface, TEXT))
            }
        }
    }
    // Fundos que as telas também usam e que só recebem o texto padrão e o secundário.
    val textOnlySurfaces = listOf(
        "surfaceBright" to scheme.surfaceBright,
        "surfaceContainerLowest" to scheme.surfaceContainerLowest,
        "secondaryContainer" to scheme.secondaryContainer
    )
    val textOverSurfaces = buildList {
        for ((surfaceName, surface) in textOnlySurfaces) {
            add(ContrastPair("onSurface sobre $surfaceName", scheme.onSurface, surface, TEXT))
            add(ContrastPair("onSurfaceVariant sobre $surfaceName", scheme.onSurfaceVariant, surface, TEXT))
        }
    }
    return overSurfaces + textOverSurfaces + listOf(
        ContrastPair("onPrimary sobre primary", scheme.onPrimary, scheme.primary, TEXT),
        ContrastPair("onPrimaryContainer sobre primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer, TEXT),
        ContrastPair("onSecondary sobre secondary", scheme.onSecondary, scheme.secondary, TEXT),
        ContrastPair("onSecondaryContainer sobre secondaryContainer", scheme.onSecondaryContainer, scheme.secondaryContainer, TEXT),
        ContrastPair("primary sobre secondaryContainer", scheme.primary, scheme.secondaryContainer, TEXT),
        ContrastPair("onError sobre error", scheme.onError, scheme.error, TEXT),
        ContrastPair("onErrorContainer sobre errorContainer", scheme.onErrorContainer, scheme.errorContainer, TEXT),
        ContrastPair("onWarningContainer sobre warningContainer", sigilo.onWarningContainer, sigilo.warningContainer, TEXT),
        ContrastPair("inverseOnSurface sobre inverseSurface", scheme.inverseOnSurface, scheme.inverseSurface, TEXT),
        ContrastPair("inversePrimary sobre inverseSurface", scheme.inversePrimary, scheme.inverseSurface, TEXT),
        ContrastPair("fechadura sobre o selo", sigilo.sealInk, sigilo.seal[1], GRAPHIC),
        ContrastPair("selo sobre background", sigilo.seal[1], scheme.background, GRAPHIC)
    )
}
