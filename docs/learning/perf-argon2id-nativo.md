---
name: Argon2id nativo em vez de Java puro
description: Bouncy Castle leva segundos no Android; argon2kt (C) leva 170 ms com os mesmos parâmetros
type: project
category: perf
date: 2026-11-29
---
O app deriva a chave com a implementação de referência em C (argon2kt); a do Bouncy Castle fica como referência nos testes e reserva.

**Medição:** emulador x86_64 com KVM (API 36, 4 núcleos), Argon2id 64 MiB, t=3, p=4. Nativo: 170 ms. Bouncy Castle: 1.313 ms já aquecido dentro do teste e de 4 a 5 s na primeira execução dentro do app de release.
**Por que importa:** cada desbloqueio por senha mestra paga esse tempo. Com a versão Java a escolha seria entre esperar segundos ou enfraquecer os parâmetros.
**Como aplicar:** `NativeArgon2id` cai no Bouncy Castle se a biblioteca nativa não carregar (é o que acontece nos testes Robolectric). As duas dão o mesmo resultado byte a byte. A regra `-keep class com.lambdapioneer.argon2kt.**` no R8 é necessária: o código em C chama métodos Kotlin pelo nome.
**Evidência:** `NativeArgon2idTest` (instrumentado, 4 testes, inclui o vetor oficial e a comparação com o Bouncy Castle); log `SigiloBench` da execução de 29/11/2026.
