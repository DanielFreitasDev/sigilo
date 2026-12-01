---
name: Teste de compartilhar o cofre falha de vez em quando
description: A vigia do arquivo do cofre lê a impressão digital antes de pegar a trava e pode apagar a cópia para compartilhar que acabou de ser criada; visto uma vez, com a máquina carregada
type: project
category: gotcha
date: 2026-11-30
---
Se `BackupManagerTest`, teste "compartilhar entrega o cofre cifrado so para leitura e nao conta como backup", falhar com `FileNotFoundException` na pasta `cache/share`, rode de novo antes de procurar a causa na mudança em curso. A causa provável é uma corrida que já existe no `BackupManager`, ainda sem correção.

**Problema/Contexto:** `watchVaultFile` calcula a impressão digital do cofre (`current`) fora de `shareLock` e só depois pega a trava para comparar com a da cópia compartilhada. Se `shareIntent()` criar a cópia nesse intervalo, a vigia compara a cópia nova com um valor velho, conclui que ela está desatualizada e apaga a pasta. No teste isso acontece quando a vigia ainda está tratando a criação do cofre; no aparelho exigiria compartilhar no mesmo instante de uma gravação.
**Por que importa:** o erro aparece num teste de backup durante uma mudança que não tem nada a ver com backup, e leva a procurar o defeito no lugar errado. No app, o efeito seria um compartilhamento que falha (o lado seguro: nada vaza), e não um arquivo errado.
**Como aplicar:** o conserto provável é ler `vault.storedFile()` e calcular a impressão digital dentro de `shareLock`, na vigia. Não foi feito: mexe no backup, pede leitura de `docs/SEGURANCA.md` e revisão própria, e estava fora do pedido em que apareceu. Isto é uma hipótese tirada da leitura do código: a corrida não foi reproduzida de propósito.
**Evidência:** em 2026-11-30, uma falha em três execuções completas de `:app:testDebugUnitTest` (a que rodou junto com a partida de um emulador); a classe sozinha passou 3 de 3 com `--rerun`. O código está em `BackupManager.shareIntent` e `BackupManager.watchVaultFile`.
