---
name: Nota de força derivada do tempo de quebra
description: A nota (Muito fraca a Excelente) vem do tempo offline exibido, não do score 0 a 4 do zxcvbn
type: project
category: decision
date: 2026-11-29
---
A etiqueta de força é calculada a partir do mesmo tempo de quebra mostrado ao lado dela (`StrengthLevel.of`), e não do `score` do zxcvbn.

**Problema/Contexto:** com o score do zxcvbn, uma senha aparecia como "Excelente · 11 dias para quebrar". O score 4 começa em 10^10 tentativas, o que no cenário offline de 10 mil tentativas por segundo dá 11 dias.
**Por que importa:** duas informações contraditórias na mesma linha destroem a confiança no medidor.
**Como aplicar:** se mudar o cenário de ataque exibido, mude os cortes de `StrengthLevel` junto. A exigência da senha mestra ("Forte" ou melhor) usa a mesma escala.
**Evidência:** captura da tela de sugestões em 29/11/2026; `StrengthEstimatorTest`, teste "a nota acompanha o tempo de quebra mostrado ao usuario".
