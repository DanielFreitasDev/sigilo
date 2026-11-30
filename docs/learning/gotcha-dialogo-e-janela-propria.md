---
name: Diálogo e folha são janelas próprias do Android
description: O que se aplica à árvore das telas (cobertura, recuo do teclado) não alcança AlertDialog nem ModalBottomSheet; use os componentes de ui/components/Windows.kt
type: project
category: gotcha
date: 2026-11-29
---
`AlertDialog` e `ModalBottomSheet` abrem uma janela à parte. Um `Box` por cima das telas não os cobre, e a janela de um diálogo não muda de tamanho quando o teclado sobe.

**Problema/Contexto:** dois defeitos da 1.2.0 vieram daqui, e os dois passaram pelos testes de JVM. (1) A cobertura do cofre com o app fora da frente (`OpenVault` em `SigiloRoot.kt`) deixava de fora a folha de senhas sugeridas, o diálogo de apagar e o diálogo da senha mestra, que mostra a senha em claro se o dono tocou no olho. (2) Com a fonte do sistema em 200%, o teclado cobria os botões do diálogo da senha mestra. A primeira correção só deixou o conteúdo rolar: o teste passou e, no emulador, nada mudou, porque a janela não encolhia e o conteúdo nunca tinha motivo para rolar.
**Por que importa:** a cobertura existe para que nada do cofre seja desenhado antes de a decisão de trancar valer; um diálogo esquecido reabre isso sem nenhum teste falhar.
**Como aplicar:** diálogo e folha passam por `SigiloAlertDialog` e `SigiloBottomSheet`, que leem `LocalConcealed` e somem enquanto o cofre está coberto; o `OwnWindowsTest` barra o uso direto dos componentes do Material. Diálogo com campo de texto leva `DialogProperties(decorFitsSystemWindows = false)` e `Modifier.safeDrawingPadding()`, com o conteúdo rolável: assim ele desconta o teclado. Para testar o teclado na JVM, entregue o recuo à janela do diálogo (`dispatchApplyWindowInsets` com `WindowInsets.Type.ime()`) e meça onde os botões terminam; conferir que "existe um nó rolável" não prova nada.
**Evidência:** `ConcealOnBackgroundTest` (três testes falham sem o `LocalConcealed`) e `SettingsUiTest` ("com o teclado aberto e a fonte ampliada...", que falha sem a correção com "termina em 634 e o teclado começa em 425"); no emulador (API 36), a 200%, os botões ficaram em y 1153 a 1391 com o teclado em y 1515, e a captura no release continuou preta.

Um terceiro efeito, achado na revisão seguinte: a tela que está saindo de cena no `AnimatedContent` continua montada por um quadro e lê o estado atual. Como a cobertura é retirada assim que o cofre tranca, nesse quadro um diálogo ou uma folha voltava a existir, ao lado da tela de desbloqueio. Por isso `SigiloRoot` passa `concealed || stage != Stage.OPEN` ao cofre aberto, e `ConcealOnBackgroundTest` tem dois testes quadro a quadro para isso.
