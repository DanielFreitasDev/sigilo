package io.github.danielfreitasdev.sigilo.testing

import android.graphics.Bitmap

/**
 * Mede, numa imagem renderizada, o contraste de um texto contra o que está atrás dele.
 *
 * Não confia no que o código diz que pintou: olha os pixels. Por isso pega o defeito que motivou o
 * redesenho (uma tela que não definia a cor do texto e saía preta sobre fundo escuro) mesmo que o
 * tema esteja certo.
 */
object TextLegibility {
    /** Medição de uma região: cor de fundo (a mais frequente), cor do texto (a que mais contrasta) e a razão. */
    data class Reading(val background: Int, val foreground: Int, val ratio: Double)

    /**
     * @param left,top,right,bottom região em pixels (direita e base exclusivas); é recortada aos limites da imagem.
     * @return `null` se a região recortada ficou vazia.
     */
    fun read(bitmap: Bitmap, left: Int, top: Int, right: Int, bottom: Int): Reading? {
        val x0 = left.coerceIn(0, bitmap.width)
        val y0 = top.coerceIn(0, bitmap.height)
        val x1 = right.coerceIn(0, bitmap.width)
        val y1 = bottom.coerceIn(0, bitmap.height)
        val width = x1 - x0
        val height = y1 - y0
        if (width <= 0 || height <= 0) return null
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, x0, y0, width, height)
        return read(pixels)
    }

    /** Mesma medição sobre pixels já extraídos (ARGB; o canal alfa é ignorado). */
    fun read(pixels: IntArray): Reading {
        val counts = HashMap<Int, Int>()
        for (pixel in pixels) counts.merge(pixel and 0xFFFFFF, 1, Int::plus)
        val background = counts.maxByOrNull { it.value }!!.key
        var foreground = background
        var best = 1.0
        for (color in counts.keys) {
            val ratio = Contrast.ratio(color, background)
            if (ratio > best) {
                best = ratio
                foreground = color
            }
        }
        return Reading(background, foreground, best)
    }
}
