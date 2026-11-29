package io.github.danielfreitasdev.sigilo.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.danielfreitasdev.sigilo.R

/**
 * As duas fontes são variáveis: um único arquivo cobre todos os pesos. Vão dentro do app porque
 * ele não tem acesso à internet para baixá-las.
 *
 * O eixo de peso precisa ser pedido explicitamente; sem isso o Android desenha o peso padrão do
 * arquivo (no Manrope, o mais fino), seja qual for o FontWeight declarado.
 */
private fun variable(resId: Int, weight: FontWeight) =
    Font(resId, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

val Manrope = FontFamily(
    variable(R.font.manrope, FontWeight.Normal),
    variable(R.font.manrope, FontWeight.Medium),
    variable(R.font.manrope, FontWeight.SemiBold),
    variable(R.font.manrope, FontWeight.Bold),
    variable(R.font.manrope, FontWeight.ExtraBold)
)

/** Fonte de largura fixa para senhas: cada caractere fica inconfundível e alinhado. */
val JetBrainsMono = FontFamily(
    variable(R.font.jetbrains_mono, FontWeight.Medium),
    variable(R.font.jetbrains_mono, FontWeight.Bold)
)

private val base = Typography()

internal val SigiloTypography = Typography(
    displayLarge = base.displayLarge.copy(
        fontFamily = Manrope,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.03).em
    ),
    displayMedium = base.displayMedium.copy(
        fontFamily = Manrope,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.03).em
    ),
    displaySmall = base.displaySmall.copy(
        fontFamily = Manrope,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.03).em
    ),
    headlineLarge = base.headlineLarge.copy(
        fontFamily = Manrope,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.02).em
    ),
    headlineMedium = base.headlineMedium.copy(
        fontFamily = Manrope,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.02).em
    ),
    headlineSmall = base.headlineSmall.copy(
        fontFamily = Manrope,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.02).em
    ),
    titleLarge = base.titleLarge.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold, letterSpacing = (-0.01).em),
    titleMedium = base.titleMedium.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold),
    titleSmall = base.titleSmall.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold),
    bodyLarge = base.bodyLarge.copy(fontFamily = Manrope, fontWeight = FontWeight.Medium),
    bodyMedium = base.bodyMedium.copy(fontFamily = Manrope, fontWeight = FontWeight.Medium),
    bodySmall = base.bodySmall.copy(fontFamily = Manrope, fontWeight = FontWeight.Medium),
    labelLarge = base.labelLarge.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold),
    labelMedium = base.labelMedium.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold),
    labelSmall = base.labelSmall.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold)
)

val PasswordTextStyle =
    TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.02.em
    )
