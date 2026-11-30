---
name: Recuperação pela cópia apagava a única versão boa
description: Gravar o cofre recuperado com o modo da troca de senha mestra apagava vault.bak antes do rename; cada situação tem seu modo em PreviousVersion
type: project
category: bug
date: 2026-11-29
---
A cópia `vault.bak` tem três tratamentos, um por situação, e trocar um pelo outro perde dados ou ressuscita uma senha. Use o valor certo de `PreviousVersion` (`core/vault/VaultStorage.kt`) e não reaproveite um modo "parecido".

**Problema/Contexto:** até a 1.1.0 a gravação tinha um booleano, `keepPrevious`. Com `false` (troca de senha mestra e restauração) a cópia antiga é apagada ANTES de o arquivo novo assumir o lugar, porque ela abriria com a senha antiga. A recuperação de um principal danificado usava o mesmo `false`: nesse caminho a cópia é a ÚNICA versão boa, e entre apagá-la e trocar o principal o conteúdo só existia em `vault.tmp`, que nenhuma leitura consulta. Uma queda do app ou um erro de E/S ali perdia o cofre.
**Por que importa:** é o cenário que a cópia existe para salvar. A correção seguinte (trocar a cópia que não é deste cofre ao abrir) introduziu o defeito espelhado: lia a cópia sem tratar erro de leitura, e uma cópia ilegível impedia de abrir um principal íntegro.
**Como aplicar:** `KEEP` no dia a dia; `DISCARD` quando o cabeçalho muda (senha mestra, restauração); `UNTOUCHED` na recuperação. Tudo o que mexe na cópia fora de uma gravação é arrumação opcional: nunca pode impedir a abertura. Um modo novo ou uma leitura nova da cópia pede um teste que mata o processo em `WriteStep.MAIN_ABOUT_TO_BE_REPLACED` e outro com a cópia ilegível.
**Evidência:** commits `20d404f` e `94c2cf7`; testes `morte do processo durante a recuperacao pela copia nao perde o cofre` e `copia de seguranca que nao se deixa ler nao impede de abrir o principal integro` em `VaultRepositoryTest`. O primeiro defeito foi achado por um auditor lendo o código; o segundo, por um revisor que não escreveu a correção.
