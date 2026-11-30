---
name: Teste do componente não prova que a tela o usa
description: Correção feita num ponto de uso precisa de teste que falhe ao desfazê-la ali; nesta auditoria quatro correções tinham teste só da peça isolada
type: project
category: gotcha
date: 2026-11-29
---
Ao corrigir, desfaça a mudança de produção e veja qual teste falha. Se nenhum falhar, o teste prova outra coisa.

**Problema/Contexto:** o revisor independente desfez cada correção da auditoria e achou quatro que não derrubavam nenhum teste. Em todas, o teste exercitava a peça e não quem a chama: o repositório recebia a contagem de pedidos de trancar à mão, enquanto a correção de verdade estava no `UnlockViewModel`; o `withEncoded` zerava os bytes, mas nada obrigava o `seal()` a usá-lo; o `rememberReveal` ocultava em 30 segundos, mas as três telas podiam trocá-lo por um estado comum; e o primeiro teste do diálogo com teclado conferia "é rolável", que era verdade com o defeito presente.
**Por que importa:** num cofre, a correção que some num refactor sem nenhum teste falhar é uma vulnerabilidade que volta em silêncio.
**Como aplicar:** três saídas, da mais forte para a mais fraca. Tornar o caminho errado impossível (o `encode` do `VaultContentCodec` virou privado: só existe o caminho que zera). Testar pela tela ou pelo ViewModel que usa a peça (`UnlockLockoutTest` segura a gravação da tentativa e o pedido de digital; `EntryManagementUiTest` revela e avança 30 segundos). Varrer o código quando a regra é "sempre use X" (`OwnWindowsTest`). Quando o comportamento certo não depende da linha em questão, diga isso em vez de fingir cobertura: o esmaecer instantâneo ao trancar não tem teste que falhe sem ele, porque as telas já descartam os dados ao trancar.
**Evidência:** relatório do segundo revisor (achados R2-03, R2-07 e R2-08 em `docs/AUDITORIA.md`); as mutações refeitas depois das correções derrubam `UnlockLockoutTest` (3 testes), `PasswordChangeFlowUiTest` (2), `EntryManagementUiTest` (1) e `SecretFieldTest` (1).
