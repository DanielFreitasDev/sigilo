---
name: CI falha com 429 do Maven Central ao baixar dependência
description: O executor do GitHub às vezes é limitado pelo Maven Central (HTTP 429); não é defeito do código, basta rodar de novo o job
type: project
category: gotcha
date: 2026-11-30
---
Um job do CI que falha em `Could not GET ... Received status code 429 from server: Too Many Requests` não indica defeito: rode de novo o job que falhou.

**Problema/Contexto:** os executores do GitHub Actions saem de endereços compartilhados, e o Maven Central limita os pedidos por endereço. O cache do Gradle no CI cobre quase tudo, mas um artefato que não esteja nele é baixado na hora; se o limite estourar nesse instante, a tarefa do Gradle falha. Com a verificação de dependências ligada, o artefato não pode vir de outro lugar nem ser pulado.
**Por que importa:** na publicação da 1.2.0, o `main` ficou com o CI vermelho por isso, logo depois de uma execução verde no mesmo código. Sem ler o log, parece regressão.
**Como aplicar:** `gh run view <id> --log-failed` e procurar "429". Sendo isso, `gh run rerun <id> --failed`. Não mexa em `gradle/verification-metadata.xml` nem acrescente repositórios para "resolver".
**Evidência:** execução 46400459332 (commit `0b5caf0`): a primeira tentativa falhou em `:app:generateDebugUnitTestLintModel`, ao baixar `org.robolectric:nativeruntime-dist-compat:1.0.20`, com 429; a segunda passou nos dois jobs sem nenhuma mudança no código.
