---
name: APK de release não sai idêntico a cada build
description: O APK leva o hash do commit e o R8 alterna entre duas saídas equivalentes; o SHA-256 de um build novo pode não bater com o publicado
type: project
category: gotcha
date: 2026-11-29
---
Não afirme que o build é determinístico. O mesmo commit gera um de dois APKs, e um commit diferente gera sempre outro. Publique o SHA-256 do arquivo e diga como conferir o conteúdo.

**Problema/Contexto:** três coisas mudam o APK de release sem mudar o código.
1. O Android Gradle Plugin grava em `META-INF/version-control-info.textproto` o hash do commit atual. Um commit depois, o APK é outro.
2. Num `git worktree` o plugin não acha o repositório e grava `NO_VALID_GIT_FOUND` nesse mesmo arquivo.
3. O R8 9.5.29 (o do AGP 9.5.3) alterna entre duas saídas. Num método interno das corrotinas (`FlowKt__LimitKt.emitAbort`), o último parâmetro sai ora como `Continuation`, ora como `ContinuationImpl`. O código funciona igual, mas o `classes.dex` muda em um byte, e com ele o identificador do mapa de nomes e o `assets/dexopt/baseline.prof`.

**Por que importa:** a release da 1.0.0 disse "o build é determinístico" depois de dois builds iguais. Foi sorte: quem tentar reproduzir tem boa chance de chegar a outro SHA-256 e concluir, errado, que o arquivo foi adulterado.
**Como aplicar:** gere o APK publicado na cópia principal, com `git status` limpo e no commit que recebe a tag (isso resolve 1 e 2). Para o item 3 não há correção conhecida: teste no emulador o arquivo exato que vai ser publicado, e na página da release explique como comparar. Dois APKs do mesmo commit só podem diferir em `classes.dex` e `assets/dexopt/baseline.prof` (`unzip -v` mostra os CRCs), e os dois `classes.dex` em 82 bytes (`cmp -l`). Ao atualizar o AGP, repita o teste com vários `./gradlew clean :app:assembleRelease --no-build-cache`: o defeito pode ter sido corrigido.
**O que não resolveu:** `android.r8.threadPoolSize=1` (R8 com uma thread: de seis builds, dois saíram de um jeito e quatro do outro, e o build ficou 50% mais lento); uma regra `-keepclassmembers` para o método (fixou o tipo de retorno, não o do parâmetro). Rodar só a tarefa do R8 de novo, no mesmo processo do Gradle, repetiu sempre o resultado anterior: o defeito só aparece entre builds completos.
**Evidência:** em 2026-11-29, cerca de vinte builds do zero do mesmo código deram só duas variantes do `classes.dex` (CRCs `d1d0ec5d` e `4f2a91c0`), com o mesmo tamanho. O `diff` dos dois `mapping.txt` mostra uma linha diferente, a `residualsignature` desse método.
