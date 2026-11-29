---
name: Emulador com PIN não abre apps depois de reiniciar, e o desfoque pede GPU
description: Sem desbloquear a tela, o app não inicia ("Activity class does not exist"); o RenderEffect só aparece com -gpu host
type: project
category: gotcha
date: 2026-11-29
---
Depois de reiniciar um emulador que tem PIN, desbloqueie a tela antes de rodar o app ou os testes instrumentados. Para ver o vidro fosco (desfoque), inicie o emulador com a placa de vídeo da máquina.

**Problema/Contexto:** (1) com PIN configurado, o armazenamento do usuário continua cifrado até a primeira vez que a tela é desbloqueada depois do boot. Até lá, iniciar o app falha com "Activity class does not exist", que parece erro de instalação ou de manifesto. (2) As barras de vidro usam o `RenderEffect` do Android (pela biblioteca Haze). Com `-gpu swiftshader_indirect` (renderização por software) o desfoque não aparece; com `-gpu host` aparece.
**Por que importa:** os dois sintomas fazem perder tempo procurando um defeito no código que não existe. O segundo ainda engana na revisão visual: sem desfoque, as barras parecem véus lisos.
**Como aplicar:** `adb shell locksettings set-pin 1111` continua necessário para cadastrar a digital (veja `reference-validacao-no-emulador.md`); depois de cada reinício do emulador, desbloqueie a tela com o PIN antes de abrir o app. Revisão visual das barras de vidro: `emulator -avd <nome> -gpu host`.
**Evidência:** observado em 2026-11-29 no emulador `sigilo_api36` (API 36): `adb shell am start` respondia "Activity class does not exist" até a tela ser desbloqueada com o PIN, e as barras só apareceram desfocadas depois de reiniciar o emulador com `-gpu host`. O uso de `RenderEffect` pelo Haze está comentado em `gradle/libs.versions.toml`.
