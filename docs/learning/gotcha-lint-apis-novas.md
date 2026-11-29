---
name: Lint barra APIs acima do minSdk e avisos são erro
description: readNBytes (API 33) passou na compilação e nos testes; só o lint pegou
type: project
category: gotcha
date: 2026-11-29
---
Rode `:app:lintDebug` antes de dar algo por pronto: ele é a única verificação que conhece o `minSdk` 31.

**Problema/Contexto:** `InputStream.readNBytes(int)` só existe no Android a partir da API 33. Compilou, os testes Robolectric (API 36) passaram e o app teria travado ao restaurar backup no Android 12.
**Como aplicar:** o lint roda com `warningsAsErrors`. Para a constante `RECEIVER_NOT_EXPORTED` e casos parecidos, use as versões `ContextCompat`. Textos lidos fora da composição usam `LocalResources.current`, não `LocalContext.current.getString`.
**Evidência:** relatório do lint de 29/11/2026 (7 erros, 9 avisos; zero depois das correções).
