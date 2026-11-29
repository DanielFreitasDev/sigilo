---
name: ExtendedFloatingActionButton esconde o texto dos leitores de tela
description: Com icon e text separados, o botão espera a descrição no ícone; o texto visível não chega à acessibilidade
type: project
category: gotcha
date: 2026-11-29
---
Todo botão de ação com ícone precisa de um rótulo que o leitor de tela encontre: `contentDescription` no ícone, ou texto que entre na árvore de semântica do botão.

**Problema/Contexto:** o botão "Nova senha" foi feito com `ExtendedFloatingActionButton` recebendo `icon` e `text` em parâmetros separados. Nesse arranjo o botão espera a descrição no ícone, e o texto visível não serviu de nome do botão para os leitores de tela. O defeito foi achado porque o roteiro do emulador procura os elementos pela árvore de acessibilidade (`uiautomator dump`): o botão não aparecia pelo nome.
**Por que importa:** um botão sem nome é inutilizável com TalkBack e invisível para qualquer teste que procure por texto. Visualmente não há nada errado.
**Como aplicar:** hoje a ação principal da aba é um botão redondo ao lado da cápsula de navegação, com `contentDescription = current.label` (`ui/components/Chrome.kt`). Ao criar outro botão só de ícone, passe o rótulo e confira com `adb exec-out uiautomator dump /dev/tty` (veja `reference-validacao-no-emulador.md`).
**Evidência:** corpo do commit `02ae60c` ("o botão 'Nova senha' não tinha rótulo para leitores de tela"); `Chrome.kt`, ícone da ação com `contentDescription`. Observado em 2026-11-29 no emulador: o `uiautomator dump` mostrava o botão sem texto nem descrição enquanto ele era um `ExtendedFloatingActionButton` com `icon` e `text`.
