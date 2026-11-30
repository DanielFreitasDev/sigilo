---
name: Revisão independente até uma rodada sem defeito de produção
description: Na auditoria da 1.2.0, cinco rodadas seguidas acharam defeito na correção da rodada anterior; só a sexta aprovou o código sem ressalva de produção
type: project
category: decision
date: 2026-11-30
---
Correção de segurança só é dada por pronta depois de uma revisão, feita por quem não a escreveu, que não ache defeito no código de produção. Achou, corrige-se e revisa-se de novo.

**Problema/Contexto:** na auditoria da 1.2.0 cada rodada de revisão independente achou problema na resposta à rodada anterior. A primeira achou uma regressão de severidade alta (a cópia interna ilegível impedia de abrir o cofre). A segunda, três médios (diálogos fora da cobertura, backup "em dia" sem permissão, correção sem teste no ponto de uso). A terceira, um médio (diálogos reaparecendo no quadro em que o cofre tranca). A quarta reprovou o perdão da tentativa com erro de leitura (perdoava o que não tinha sido contado e podia derrubar o app). A quinta achou o mesmo defeito na troca de senha mestra, em código antigo. Só a sexta aprovou a produção, com duas lacunas de teste.
**Por que importa:** parar na primeira ou na segunda rodada teria publicado um cofre com pelo menos um defeito médio introduzido pela própria correção. As correções de efeitos colaterais são as mais arriscadas: são pequenas, feitas com pressa e mexem em tratamento de erro.
**Alternativas descartadas:** uma revisão única no fim (não vê o que a correção dos achados dela quebra); o autor revisar a própria correção (em todas as rodadas o autor tinha rodado os testes e achado que estava certo).
**Como aplicar:** o revisor recebe o código e a pergunta, nunca a conclusão do autor; desfaz cada mudança de produção e confere se o teste falha; e a rodada seguinte cobre só os commits novos, com prazo curto (as últimas levaram de 5 a 7 minutos). O critério de parada é uma rodada sem defeito de produção, e não um número de rodadas. Achado só em teste pode ser corrigido depois da tag, porque não muda o APK.
**Evidência:** `docs/AUDITORIA.md`, seção 2.3 e achados `REV-01`, `R2-01` a `R2-10`, `R3-01` a `R3-08`, `R4-01` a `R4-06`, `R5-01` a `R5-03` e `R6-01` a `R6-04`.
