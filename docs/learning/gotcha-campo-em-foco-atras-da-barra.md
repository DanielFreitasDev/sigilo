---
name: Campo em foco fica atrás da barra flutuante ou do teclado
description: Com o conteúdo rolando por baixo das barras de vidro, "trazer para a vista" mira a área de rolagem inteira e deixa o campo encoberto
type: project
category: gotcha
date: 2026-11-29
---
`FloatingScaffold` precisa de duas coisas para o campo em foco ficar à vista: `imePadding()` na raiz e um `BringIntoViewSpec` que mire a faixa livre entre as barras.

**Problema/Contexto:** nas telas de formulário o conteúdo passa por baixo do vidro, e a ação principal fica presa ao pé. A área de rolagem, então, é maior que a parte visível. Quando um campo ganha foco, o Compose rola o mínimo para ele caber na área de rolagem, o que o deixava atrás do botão preso ao pé. Sem `imePadding()`, ficava atrás do teclado.
**Por que importa:** o dono digita a confirmação da senha mestra sem ver o campo. Não aparece em teste de JVM, porque o Robolectric não tem teclado.
**Como aplicar:** não troque as barras flutuantes por margens fixas. Tela nova de formulário usa `FloatingScaffold`, que já fornece `LocalBringIntoViewSpec` (classe `BetweenChrome` em `ui/components/Chrome.kt`). Confira no emulador com o teclado aberto.
**Evidência:** commit `9e6333c`; capturas do emulador `sigilo_api36` em 2026-11-29, na tela de troca da senha mestra: antes, o campo "Confirmar senha mestra" aparecia pela metade atrás do botão; depois, inteiro acima dele.
