---
name: Cópia isolada de subagente nasce do origin/main, não do main local
description: O git worktree de um subagente parte do origin/main; commits locais ainda não enviados não aparecem nele
type: project
category: gotcha
date: 2026-11-29
---
Logo ao criar um `git worktree` para um agente, confira `git log --oneline -1` e traga o commit certo com `git merge --ff-only <commit>`. O agente deve fazer isso antes de ler ou escrever qualquer coisa.

**Problema/Contexto:** o worktree nasce do `origin/main`. Se o `main` local tem commits que ainda não foram enviados, a cópia nasce atrasada: o agente lê arquivos antigos e pode escrever documentação ou código sobre uma base que já mudou, sem perceber.
**Por que importa:** o resultado parece correto e só se descobre no merge, com conflitos, ou, pior, com texto que descreve o código velho.
**Como aplicar:** o prompt do agente deve trazer o hash do commit esperado e a instrução de rodar o fast-forward e conferir. Se o fast-forward não for possível (a cópia divergiu), o agente para e relata, sem fazer merge nem rebase por conta própria. Não use `git pull` nem `reset --hard` para isso.
**Evidência:** em 2026-11-29 a cópia desta tarefa estava em `c021b8a` e `git merge --ff-only 5ec801d` a levou ao commit esperado ("feat(app): redesenha a interface em torno do selo de jade"); a conferência com `git log --oneline -1` foi feita depois.

A cópia isolada também nasce sem o `local.properties`, que não é versionado: nela o Gradle só acha o SDK do Android com `ANDROID_HOME` definido (`ANDROID_HOME=$HOME/Android/Sdk ./gradlew ...`). Visto em 2026-11-29, na revisão independente das correções da auditoria.
