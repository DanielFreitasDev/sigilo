---
name: Validar biometria e Keystore no emulador
description: Passos para cadastrar uma digital simulada, exercitar o desbloqueio biométrico pelo adb e o que ainda só o aparelho real confirma
type: reference
category: reference
date: 2026-11-29
---
O Keystore, a biometria e o Argon2id nativo só existem num Android de verdade; os testes Robolectric usam dublês.

**Pré-requisito:** o emulador precisa de KVM (`/dev/kvm`). Nesta máquina isso exigiu ligar "SVM Mode" na BIOS; sem ele o emulador roda por emulação pura e a primeira derivação de chave leva mais de 10 s.
**Cadastrar a digital:**
1. `adb shell locksettings set-pin 1111`
2. `adb shell am start -a android.settings.FINGERPRINT_ENROLL`, digitar o PIN, aceitar os termos.
3. Repetir `adb emu finger touch 1` até aparecer "Fingerprint added".

**Usar:** com o diálogo de biometria do app aberto, `adb emu finger touch 1`.
**Depois de reiniciar o emulador:** desbloqueie a tela com o PIN antes de abrir o app, senão ele não inicia. Para ver o vidro fosco, use `-gpu host`. Os dois detalhes estão em `gotcha-emulador-pin-e-desfoque.md`.
**Limite:** o build de release bloqueia capturas de tela (`FLAG_SECURE`); confira os textos com `adb exec-out uiautomator dump /dev/tty`. Esse dump também é o que pega botão sem rótulo (`gotcha-fab-estendido-sem-rotulo.md`).
**Testar a atualização:** instale o APK da versão anterior (`dist/sigilo-<versão>.apk`), crie um cofre com histórico e biometria, e instale o release novo por cima com `adb install -r`. Confira a digital, a senha mestra e o histórico. No release o `run-as` não funciona (o app não é depurável); para olhar os arquivos use `adb shell su 0 ...`, que o emulador permite.
**O que o emulador não confirma:** o chip StrongBox (a reserva para o TEE só é exercitada de verdade num aparelho cujo chip falhe) e o Google Drive como destino do backup automático. Esses dois pontos continuam a conferir num celular real. O emulador não tem hardware seguro: a chave do Keystore fica em software (`KeyInfo.securityLevel` 0), e o teste instrumentado só aceita esse nível quando a placa é a do emulador (`ranchu`).
**Evidência:** em 29/11/2026, AVD `sigilo_api36` (API 36, Android 16, google_apis x86_64): ativar biometria, trancar e abrir com a digital funcionaram no build de desenvolvimento; os 8 testes instrumentados passaram; a 1.1.0 instalada sobre a 1.0.0 abriu o cofre pela digital e pela senha mestra, com o histórico intacto. A lista do que o emulador não confirma segue o que a documentação de segurança (`docs/SEGURANCA.md`) declara como pendente.
