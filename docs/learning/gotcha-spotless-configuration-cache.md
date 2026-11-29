---
name: Spotless não vê mudança no .editorconfig com configuration cache
description: Depois de editar .editorconfig, rode o Spotless com --no-configuration-cache
type: project
category: gotcha
date: 2026-11-29
---
O ktlint continua usando as regras antigas do `.editorconfig` até a configuration cache do Gradle ser descartada.

**Problema/Contexto:** o limite de linha foi alterado de 120 para 140 e o `spotlessApply` continuou acusando "Exceeded max line length (120)".
**Como aplicar:** `./gradlew spotlessApply --no-configuration-cache` uma vez depois de mexer no `.editorconfig`.
**Evidência:** execuções de 29/11/2026: com cache, erro citando 120; sem cache, `BUILD SUCCESSFUL`.
