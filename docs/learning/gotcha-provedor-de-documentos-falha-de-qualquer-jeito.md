---
name: Provedor de documentos falha de jeitos fora do contrato
description: IllegalStateException e NullPointerException atravessam o Binder; toda chamada ao destino do backup precisa de limite de tempo e de virar falha avisada
type: project
category: gotcha
date: 2026-11-29
---
Trate o destino do backup como código de outra pessoa que pode lançar qualquer exceção, travar em qualquer chamada ou mentir. No `BackupManager`, toda chamada ao provedor passa por `withProvider` (limite de tempo, qualquer erro vira `null`), e o laço do backup automático nunca pode morrer.

**Problema/Contexto:** o contrato do `ContentResolver` fala em `IOException`, `SecurityException` e `FileNotFoundException`, mas um provedor com defeito lança `IllegalStateException` ou `NullPointerException`, que atravessam o Binder com o mesmo tipo. Capturar só as exceções previstas deixava a de fora encerrar o laço do backup automático: nenhum aviso, e nada mais era gravado. Depois do limite de 90 s da gravação, apagar o documento e ler o nome dele chamavam o mesmo provedor travado, sem limite. E um erro no meio da releitura contava como "conferido".
**Por que importa:** o defeito não aparece com um arquivo local; aparece com a nuvem sem resposta, que é quando o backup importa. O resultado era o pior possível para um backup: a tela dizendo "em dia" sem haver arquivo íntegro no destino.
**Como aplicar:** chamada nova ao provedor entra por `withProvider`. Só a recusa ao ABRIR para leitura vale como "o provedor não deixa reler"; erro no meio da leitura é falha. Fora de uma gravação (a conferência ao abrir o app), "não consegui ler" não é "está diferente": só regrave quando a releitura mostrar que o arquivo sumiu ou mudou, porque a gravação substitui o arquivo no lugar. Veja também `gotcha-limite-de-tempo-nao-interrompe-provedor.md`.
**Evidência:** commits `74d95b9` e `8305f2c`; `BackupProviderFailuresTest` (15 testes; 12 dos 13 primeiros falhavam antes da correção).
