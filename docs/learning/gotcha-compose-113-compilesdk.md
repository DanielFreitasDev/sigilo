---
name: Compose 1.13 exige compileSdk 37.1 ou mais novo
description: O BOM 2026.11.01 falha em checkAarMetadata com a plataforma 37.0; é preciso a 37.2
type: project
category: gotcha
date: 2026-11-29
---
O projeto compila contra a plataforma Android 37.2 (`compileSdk` 37 com `minorApiLevel` 2).

**Problema/Contexto:** `:app:checkDebugAarMetadata` falhou: "requires ... to compile against version 37.1 or later". A máquina só tinha a 37.0.
**Como aplicar:** instale com `sdkmanager "platforms;android-37.2"`. No Gradle, a versão menor é declarada por `compileSdk { version = release(37) { minorApiLevel = 2 } }`. Isso só define quais APIs o código enxerga; o comportamento em execução continua sendo o do `targetSdk` (36).
**Evidência:** saída do build de 29/11/2026; `app/build.gradle.kts`, `gradle/libs.versions.toml`.
