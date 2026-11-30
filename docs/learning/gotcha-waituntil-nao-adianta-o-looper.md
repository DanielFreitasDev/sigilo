---
name: waitUntil da regra de teste não faz o ViewModel andar
description: rule.waitUntil com condição que não consulta a árvore da tela não adianta o Looper do Robolectric; corrotinas em Dispatchers.Main ficam paradas
type: project
category: gotcha
date: 2026-11-29
---
Num teste de tela, para esperar algo que NÃO está na árvore da tela (uma preferência gravada, o estado do cofre), use `awaitUntil` da `ScreenTestBase`. `rule.waitUntil` só serve quando a condição consulta a árvore (`onNodeWithText` e afins).

**Problema/Contexto:** o `viewModelScope` roda em `Dispatchers.Main`, que no Robolectric é o Looper principal em modo pausado: as tarefas postadas só rodam quando alguém adianta o Looper. Consultar a árvore de semântica faz isso por tabela (ela espera a tela ficar ociosa). Uma condição como `runBlocking { settings.current() }.biometricEnabled` não consulta a árvore, o Looper não anda, a corrotina do ViewModel nunca retoma depois do Argon2id e o teste estoura o tempo com o app certo. As ações lançadas de um `rememberCoroutineScope` não sofrem disso, porque rodam no despachante de teste do Compose; por isso testes antigos com a mesma cara passavam.
**Por que importa:** o sintoma é um teste que falha por tempo esgotado e leva a procurar defeito no código de produção. Aqui custou uma refatoração desnecessária antes de a causa aparecer.
**Como aplicar:** `awaitUntil(what = "...") { condição }`; ele adianta o Looper a cada volta. Num teste de ViewModel sem tela nenhuma, chame também `Snapshot.sendApplyNotifications()` a cada volta, senão os `snapshotFlow` não reagem (veja `UnlockLockoutTest.pump`). Depois de uma ação que desabilita um campo enquanto trabalha, espere o campo voltar a aceitar texto, e não um contador que é gravado antes de o trabalho terminar.
**Evidência:** `SettingsUiTest` (os testes da confirmação da senha mestra falhavam com `rule.waitUntil` e passam com `awaitUntil`); uma sonda mostrou o estado correto depois de adiantar o Looper à mão; o teste das cinco senhas erradas falhou 1 vez em 2 rodadas completas até esperar o campo habilitado.
