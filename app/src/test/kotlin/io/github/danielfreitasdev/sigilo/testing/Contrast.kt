package io.github.danielfreitasdev.sigilo.testing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.pow

/** Medidor de contraste da WCAG 2.x, escrito aqui de propósito: não depende do que o Compose calcula. */
object Contrast {
    /** Luminância relativa de um canal sRGB de 0 a 255. */
    private fun channel(value: Int): Double {
        val c = value / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    /** Luminância relativa de uma cor sRGB opaca em 0xRRGGBB. */
    fun luminance(rgb: Int): Double {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    /** Razão de contraste entre duas cores 0xRRGGBB, de 1 (iguais) a 21 (preto sobre branco). */
    fun ratio(first: Int, second: Int): Double {
        val a = luminance(first)
        val b = luminance(second)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    fun ratio(first: Color, second: Color): Double = ratio(first.toArgb() and 0xFFFFFF, second.toArgb() and 0xFFFFFF)
}
