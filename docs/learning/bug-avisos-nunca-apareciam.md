---
name: Avisos do app nunca apareciam na tela
description: Apagar o aviso antes de exibi-lo reiniciava o LaunchedEffect que o exibia; a mensagem de rodapé era cancelada sem ser vista
type: project
category: bug
date: 2026-11-29
---
Um estado que serve de chave de um `LaunchedEffect` não pode ser alterado dentro do próprio efeito antes de o trabalho terminar. O aviso só é dado por visto depois de `showSnackbar` voltar.

**Problema/Contexto:** desde a 1.0.0, `MainScreen` fazia `LaunchedEffect(aviso) { notices.value = null; snackbar.showSnackbar(...) }`. Zerar o aviso mudava a chave do efeito, o Compose cancelava a corrotina em andamento e `showSnackbar` nunca chegava a mostrar nada. "Backup salvo", "falha de gravação" e "cofre recuperado da cópia anterior" nunca apareceram, e nenhum teste olhava para isso.
**Por que importa:** o defeito é silencioso: a ação funciona, só o retorno ao dono some. No backup, é justamente o aviso de falha que ele precisava ver.
**Como aplicar:** colete o fluxo dentro de um efeito de chave estável (`repeatOnLifecycle(STARTED)` + `collect`) e limpe o aviso só depois de exibido, com `compareAndSet(aviso, null)`. Em teste, a mensagem de rodapé some pelo relógio das animações, que só anda se adiantado: use `rule.mainClock.advanceTimeBy(...)` antes de esperar o aviso ser limpo.
**Evidência:** commit `f200190`; `ui/MainScreen.kt`; `NoticesUiTest` (2 testes) falhava com a versão antiga e passa com a nova. No emulador, "Backup salvo" passou a aparecer depois de **Salvar uma cópia agora** (2026-11-29).
