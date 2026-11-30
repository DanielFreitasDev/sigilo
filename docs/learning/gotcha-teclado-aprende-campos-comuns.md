---
name: Compose não avisa o teclado para não aprender
description: Nenhum campo do Compose 1.13 liga IME_FLAG_NO_PERSONALIZED_LEARNING; o app acrescenta a marca na raiz com InterceptPlatformTextInput
type: project
category: gotcha
date: 2026-11-29
---
Todo campo de texto do app precisa estar dentro de `PrivateKeyboard` (`ui/components/PrivateKeyboard.kt`), que hoje envolve a raiz da interface. Uma janela nova montada fora de `SigiloRoot` não herda a proteção.

**Problema/Contexto:** os teclados tratam campo de senha com cuidado, mas aprendem com os outros campos. O Compose 1.13 não tem opção por campo para a marca "sem aprendizado personalizado" (o valor `0x1000000` não aparece no bytecode do foundation). No Sigilo isso alcançava nome, usuário, anotações, busca e a palavra pessoal do gerador, que vira parte de uma senha.
**Por que importa:** a palavra do gerador ia para o dicionário pessoal do teclado, que em alguns teclados sincroniza com a nuvem.
**Como aplicar:** `InterceptPlatformTextInput` na raiz acrescenta a marca ao que cada campo informa ao teclado. É API experimental do Compose: ao atualizar o Compose, rode `PrivateKeyboardTest`, cujo primeiro teste é um controle (um campo do Compose sozinho deixa o teclado aprender). Limite do teste: no Robolectric a janela de um diálogo não ganha foco, então campo dentro de diálogo é conferido no emulador com `adb shell dumpsys input_method` (procure o bit `0x1000000` em `imeOptions`).
**Evidência:** commit `1dd9207`; `PrivateKeyboardTest` (controle sem a proteção; campo protegido; busca; campos do cadastro de item).
