---
name: Fonte do sistema ampliada corta rótulos que dividem uma faixa
description: Com a fonte em 200%, opções de seletor e legendas do resumo eram cortadas; o teste só mede certo no modo gráfico nativo do Robolectric
type: project
category: gotcha
date: 2026-11-29
---
Rótulos curtos lado a lado, em partes iguais, usam `fittingStyle` (`ui/components/FittingText.kt`): se o mais largo não cabe, todos encolhem juntos.

**Problema/Contexto:** com "Tamanho da fonte" do Android em 200%, "Extrema" virava "Extre…" no seletor de dificuldade e "vencendo" e "vencidas" eram cortadas no resumo do cofre. Texto que quebra em várias linhas se resolve sozinho; rótulo de linha única, numa faixa de largura fixa, não.
**Por que importa:** o dono não tem como rolar para ler o resto de um rótulo.
**Como aplicar:** em faixa nova com rótulos de linha única, calcule o estilo com `fittingStyle(rótulos, estilo, largura)`. A medida é repetida em mais de uma passada, porque a largura não cai na mesma proporção do tamanho da letra. O teste `LargeFontUiTest` roda com `@GraphicsMode(NATIVE)`: no modo padrão do Robolectric a largura das letras é inventada. Nele, não use `didOverflowWidth` em texto com reticências (acusa corte até quando sobra espaço); compare `multiParagraph.maxIntrinsicWidth` com a largura da caixa e veja `isLineEllipsized`.
**Evidência:** `LargeFontUiTest` falhava com "Extrema" (pedia 274 px, tinha 238, com reticências) e "vencendo" (pedia 303 px, tinha 228) e passou a passar com a correção; capturas do emulador com `font_scale 2.0` em 2026-11-29, antes e depois.
