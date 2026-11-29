---
name: Cofre em arquivo único cifrado
description: Por que o cofre é um arquivo AES-GCM inteiro em memória, e não Room com SQLCipher
type: project
category: decision
date: 2026-11-29
---
O cofre é um único arquivo cifrado, carregado inteiro em memória enquanto aberto. Não há banco de dados.

**Problema/Contexto:** a alternativa usual para Android é Room com SQLCipher (banco SQLite cifrado).
**Por que importa:** o formato do arquivo é um contrato: cofres e backups existentes precisam continuar abrindo.
**Como aplicar:** mantenha esta abordagem enquanto o cofre for pessoal (centenas de itens). Reavalie só se o conteúdo crescer a ponto de regravar o arquivo inteiro pesar. Qualquer mudança de formato exige nova versão em `VaultFile` e leitor da antiga.
**Motivos da escolha:** (1) nenhum metadado fica em claro, nem o nome dos itens; (2) o backup é o próprio arquivo; (3) tudo roda e é testado na JVM, sem biblioteca nativa de banco; (4) a gravação atômica com cópia anterior é simples de provar correta.
**Evidência:** `core/.../crypto/VaultFile.kt`, `core/.../vault/VaultStorage.kt`; testes `VaultFileTest` (adulteração byte a byte) e `VaultRepositoryTest` (recuperação pela cópia anterior).
