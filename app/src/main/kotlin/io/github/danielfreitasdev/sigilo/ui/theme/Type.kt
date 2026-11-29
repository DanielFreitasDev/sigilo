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

/*
 * Três vozes, cada uma com um papel:
 *  - Fraunces (serifada): títulos de tela e números de destaque. É o traço de gravura da marca.
 *  - Manrope: toda a interface, do corpo de texto aos botões.
 *  - JetBrains Mono: senhas, em largura fixa, para cada caractere ficar inconfundível.
 *
 * As três são fontes variáveis (um arquivo cobre todos os pesos) e vão dentro do app, que não tem
 * acesso à internet para baixá-las.
 *
 * O eixo de peso precisa ser pedido explicitamente; sem isso o Android desenha o peso padrão do
 * arquivo, seja qual for o FontWeight declarado.
 */
private fun variable(resId: Int, weight: FontWeight) =
    Font(resId, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

/**
 * A Fraunces tem, além do peso, três eixos próprios: tamanho óptico (`opsz`: quanto maior, mais
 * fino o contraste entre hastes grossas e finas), suavidade das terminações (`SOFT`) e as formas
 * excêntricas (`WONK`), que ficam desligadas.
 */
private fun fraunces(weight: Int, opticalSize: Float, softness: Float) = Font(
    resId = R.font.fraunces,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight),
        FontVariation.Setting("opsz", opticalSize),
        FontVariation.Setting("SOFT", softness),
        FontVariation.Setting("WONK", 0f)
    )
)

/** Serifada para tamanhos grandes: a marca e os títulos de abertura. */
val FrauncesDisplay = FontFamily(fraunces(weight = 560, opticalSize = 144f, softness = 30f))

/** Serifada para títulos de tela e de seção. */
val FrauncesTitle = FontFamily(fraunces(weight = 540, opticalSize = 60f, softness = 50f))

val Manrope = FontFamily(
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

private val DisplayWeight = FontWeight(560)
private val TitleWeight = FontWeight(540)
private val base = Typography()

internal val SigiloTypography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = FrauncesDisplay, fontWeight = DisplayWeight, letterSpacing = (-0.02).em),
    displayMedium = base.displayMedium.copy(fontFamily = FrauncesDisplay, fontWeight = DisplayWeight, letterSpacing = (-0.02).em),
    displaySmall = base.displaySmall.copy(fontFamily = FrauncesDisplay, fontWeight = DisplayWeight, letterSpacing = (-0.015).em),
    headlineLarge = base.headlineLarge.copy(fontFamily = FrauncesTitle, fontWeight = TitleWeight, letterSpacing = (-0.015).em),
    headlineMedium = base.headlineMedium.copy(fontFamily = FrauncesTitle, fontWeight = TitleWeight, letterSpacing = (-0.01).em),
    headlineSmall = base.headlineSmall.copy(fontFamily = FrauncesTitle, fontWeight = TitleWeight, letterSpacing = (-0.01).em),
    titleLarge = base.titleLarge.copy(fontFamily = FrauncesTitle, fontWeight = TitleWeight, letterSpacing = (-0.005).em),
    titleMedium = base.titleMedium.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold, letterSpacing = 0.em),
    titleSmall = base.titleSmall.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold, letterSpacing = 0.em),
    bodyLarge = base.bodyLarge.copy(fontFamily = Manrope, fontWeight = FontWeight.Medium, letterSpacing = 0.em),
    bodyMedium = base.bodyMedium.copy(fontFamily = Manrope, fontWeight = FontWeight.Medium, letterSpacing = 0.em),
    bodySmall = base.bodySmall.copy(fontFamily = Manrope, fontWeight = FontWeight.Medium, lineHeight = 18.sp, letterSpacing = 0.em),
    labelLarge = base.labelLarge.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold, letterSpacing = 0.em),
    labelMedium = base.labelMedium.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold, letterSpacing = 0.01.em),
    labelSmall = base.labelSmall.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold, letterSpacing = 0.08.em)
)

val PasswordTextStyle = TextStyle(
    fontFamily = JetBrainsMono,
    fontWeight = FontWeight.Medium,
    fontSize = 17.sp,
    lineHeight = 26.sp,
    letterSpacing = 0.02.em
)

/** Algarismos de mesma largura, para números que mudam (contagens, prazos) não "dançarem". */
const val TABULAR_FIGURES = "tnum"
