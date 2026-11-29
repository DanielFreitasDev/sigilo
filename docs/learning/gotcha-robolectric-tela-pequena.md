---
name: Tela padrão do Robolectric esconde botões
description: Sem qualifiers, os testes de tela rodam em 320x470 dp e cliques em nós fora da vista não fazem nada
type: project
category: gotcha
date: 2026-11-29
---
Testes de tela declaram uma tela de celular atual nos `qualifiers` e rolam até o nó antes de clicar.

**Problema/Contexto:** seis testes falharam por tempo esgotado logo após `performClick()`. O botão existia na árvore, mas estava abaixo da dobra na tela padrão do Robolectric, e o clique não chegava a ele.
**Como aplicar:** `@Config(qualifiers = "w411dp-h914dp-normal-long-notround-any-420dpi-keyshidden-nonav")` e `performScrollTo().performClick()` em telas roláveis. Itens de `LazyColumn` fora da vista nem existem na árvore.
**Evidência:** `SigiloAppTest`: 6 falhas antes, 11 de 11 passando depois (29/11/2026).
