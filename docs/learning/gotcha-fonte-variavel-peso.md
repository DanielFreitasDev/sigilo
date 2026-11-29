---
name: Fonte variável ignora o FontWeight
description: Font(resId, weight) do Compose não aplica o eixo de peso; sem FontVariation tudo sai no peso padrão do arquivo
type: project
category: gotcha
date: 2026-11-29
---
Para fonte variável em `res/font`, passe `variationSettings = FontVariation.Settings(FontVariation.weight(n))` explicitamente.

**Problema/Contexto:** com `Font(R.font.manrope, FontWeight.Bold)` todo o texto saiu finíssimo (peso 200, o padrão do arquivo Manrope). A sobrecarga de `Font` sem `variationSettings` não deriva o eixo a partir do peso.
**Por que importa:** o erro não aparece em compilação nem em teste, só olhando a tela.
**Como aplicar:** use o auxiliar `variable(resId, weight)` (privado) de `ui/theme/Type.kt` ao acrescentar pesos ou fontes. A Fraunces, também variável, tem além do peso os eixos `opsz`, `SOFT` e `WONK`, definidos em `fraunces(...)` no mesmo arquivo.
**Evidência:** capturas do emulador antes e depois da correção em 29/11/2026; `app/.../ui/theme/Type.kt`.
