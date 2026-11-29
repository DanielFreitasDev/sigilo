---
name: Desfazer devolve a senha apagada de um campo
description: O TextFieldState do Compose guarda histórico de desfazer, e clearText() entra nele; em campo de senha, limpe com wipe() e nunca só com clearText()
type: project
category: gotcha
date: 2026-11-29
---
Num campo de senha, `clearText()` não apaga a senha: ela continua no histórico de "desfazer" do `TextFieldState`, e desfazer a limpeza a devolve ao campo. Use `wipe()` (`ui/components/Controls.kt`), que limpa o texto e o histórico, e mostre a senha sempre pelo `SecretField`, que não deixa histórico se formar.

**Problema/Contexto:** o `TextFieldState` (Compose Foundation 1.13) registra cada edição para o atalho de desfazer de um teclado físico (Ctrl+Z), e não abre exceção para campo de senha. `clearText()` é só mais uma edição. Até a 1.1.0, a tela de desbloqueio limpava o campo com `clearText()` depois de abrir o cofre, e o `UnlockViewModel` (preso à Activity) sobrevivia ao bloqueio com o histórico inteiro. O mesmo valia para a criação do cofre, a restauração e a troca de senha mestra.
**Por que importa:** com o aparelho desbloqueado e o Sigilo trancado, desfazer no campo vazio devolvia a senha mestra digitada da última vez. Dali, o ícone do olho a mostrava e o botão abria o cofre.
**Como aplicar:** todo campo que recebe segredo usa `SecretField`; todo código que limpa um desses campos chama `wipe()`. Para tirar os caracteres do campo, use `secretChars()`, que não passa por `String`. `undoState` é API experimental do Compose: ao atualizar o Compose, rode `SecretFieldUndoTest`; o primeiro teste dele é um controle que avisa se a plataforma mudou de comportamento.
**Limite do teste:** o Robolectric não entrega o atalho ao campo (o Ctrl+Z vira a letra "z", porque o mapa de teclas simulado ignora o Ctrl). Os testes conferem a causa (`undoState.canUndo`), e o atalho de verdade é conferido no emulador com `adb shell input keycombination 113 54`.
**Evidência:** `SecretFieldUndoTest` (9 testes); com a limpeza do histórico desligada, 5 deles falham. No emulador (API 36, 29/11/2026), no build da 1.1.0: abrir o cofre com a senha, trancar, focar o campo vazio e enviar Ctrl+Z trouxe a senha mestra de volta, o ícone do olho a mostrou em claro e o botão abriu o cofre sem ninguém digitar; o mesmo com uma senha errada e na criação do cofre. No build corrigido, três Ctrl+Z seguidos deixam o campo vazio, e o campo "Usuário" continua desfazendo normalmente (prova de que o atalho chega ao app).
