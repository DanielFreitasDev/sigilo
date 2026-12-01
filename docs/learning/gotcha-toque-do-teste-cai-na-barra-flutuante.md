---
name: Toque do teste de tela cai na barra de navegação flutuante
description: Depois de performScrollTo, o nó pode ficar por baixo da barra flutuante; performClick toca nela e troca de aba, e o teste falha longe da causa
type: project
category: gotcha
date: 2026-11-30
---
Em página comprida, toque nos controles pela ação de clique da semântica (`performSemanticsAction(SemanticsActions.OnClick)`), e não por `performClick()`.

**Problema/Contexto:** `performScrollTo()` rola só o bastante para o nó entrar na área de rolagem, que passa por baixo da barra de navegação flutuante. `performClick()` toca nas coordenadas do nó, acerta a barra e troca de aba. O teste só falha no passo seguinte, com "could not find any node" para um controle que existe, ou passa sem testar nada: a lista de sugestões fica vazia e `all { ... }` de uma lista vazia é verdadeiro.
**Por que importa:** o sintoma aponta para o controle seguinte, e não para o toque que errou. Na tela de verdade não há defeito: o dono rola a página.
**Como aplicar:** a `SuggestionsTestBase` já fazia isso para as linhas de sugestão (`pickSuggestion`); `GeneratorModesUiTest.tap` faz para os demais controles. Ao conferir uma lista depois de um toque, confira também o tamanho dela.
**Evidência:** três testes de `GeneratorModesUiTest` falharam assim em 2026-11-30, todos depois de abrir "Mais opções" (a página ficou mais comprida), e passaram com a ação da semântica, sem mudança no código do app.
