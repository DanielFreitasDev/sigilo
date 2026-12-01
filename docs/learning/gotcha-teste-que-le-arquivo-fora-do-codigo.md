---
name: Teste que lê documento ou script de build não roda de novo quando só esse arquivo muda
description: O Gradle só conhece as entradas declaradas da tarefa de teste; um teste que abre docs/SEGURANCA.md ou CHANGELOG.md com File() passa com o resultado velho se só o arquivo mudar
type: project
category: gotcha
date: 2026-12-01
---
Teste que confere um arquivo fora de `src/` precisa desse arquivo declarado como entrada da tarefa de teste (`inputs.file(...)` em `core/build.gradle.kts`). Senão, mudar só o arquivo deixa a tarefa "em dia", e o Gradle mostra o resultado da execução anterior.

**Problema/Contexto:** `WordPresetsTest` passou a ler a tabela de entropia de `docs/SEGURANCA.md`. Para conferir que o teste pegava uma tabela errada, a linha da Híbrida foi alterada à mão e o teste rodado de novo: passou. Não era o teste: a tarefa `:core:test` nem rodou, porque o documento não era entrada dela.
**Por que importa:** quem muda só a documentação, ou desfaz uma correção para ver o teste falhar, conclui errado que está tudo certo. No CI não acontece, porque cada execução parte do zero.
**Como aplicar:** ao escrever um teste que lê arquivo do repositório, acrescente o arquivo às entradas da tarefa de teste do módulo. Ao desfazer algo para ver um teste falhar, confira que a tarefa rodou de verdade (`--rerun` também resolve, para uma conferência pontual). `VersionConsistencyTest` (lê `CHANGELOG.md` e `app/build.gradle.kts`) e `StableDependenciesTest` (lê o catálogo de versões) leem arquivos de fora e ainda não os declaram.
**Evidência:** em 2026-12-01, com a tabela trocada de 31 para 32 e sem a declaração, `:core:test --tests '*WordPresetsTest*'` terminou com sucesso; com `inputs.file(layout.projectDirectory.file("../docs/SEGURANCA.md"))`, o mesmo comando falhou com "expected:<[28, 32, 40, 46]> but was:<[28, 31, 40, 46]>".
