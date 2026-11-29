---
name: captureToImage de diálogo devolve a janela principal no Robolectric
description: Para medir a imagem de um diálogo ou folha em teste, desenhe a view do Compose da própria janela num bitmap
type: project
category: gotcha
date: 2026-11-29
---
No Robolectric, `captureToImage()` num nó que está numa janela secundária (diálogo, folha de baixo) devolve o conteúdo da janela principal. A imagem do diálogo sai desenhando a view dele direto num bitmap.

**Problema/Contexto:** o teste de legibilidade mede o contraste de cada texto na imagem renderizada. Nas telas com diálogo, a "imagem do diálogo" era a tela de trás, e as medidas não diziam nada sobre o que o dono vê.
**Por que importa:** o teste passaria (ou falharia) por causa da tela errada, sem nenhum sinal.
**Como aplicar:** `LegibilityTestBase.drawWindow` pega a view pelo `ViewRootForTest` do nó raiz da janela e a desenha num `Bitmap`. É API interna do Compose (`@OptIn(InternalComposeUiApi)`): ao atualizar o Compose, rode `LegibilityScreensTest` e olhe a contagem de janelas que cada teste imprime. O teste exige `@GraphicsMode(NATIVE)`.
**Evidência:** `app/src/test/.../ui/LegibilityTestBase.kt` (comentário de `drawWindow`); relato do agente que escreveu os testes em 2026-11-29, que conferiu o resultado olhando a imagem do diálogo de apagar item.
