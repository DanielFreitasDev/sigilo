---
name: Validar biometria e Keystore no emulador
description: Passos para cadastrar uma digital simulada e exercitar o desbloqueio biométrico pelo adb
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
**Limite:** o build de release bloqueia capturas de tela (`FLAG_SECURE`); confira os textos com `adb exec-out uiautomator dump /dev/tty`.
**Evidência:** em 29/11/2026, AVD `sigilo_api36` (API 36, google_apis x86_64): ativar biometria, trancar e abrir com a digital funcionaram no build de desenvolvimento.
