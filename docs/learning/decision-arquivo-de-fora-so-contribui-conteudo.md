---
name: Arquivo de fora só contribui com conteúdo conferido
description: A restauração gera cabeçalho e chave novos e valida o conteúdo; o cofre do aparelho nunca é recusado por conteúdo
type: project
category: decision
date: 2026-11-29
---
"Abriu com a senha" só prova que quem gravou o arquivo sabia a senha. Um backup pode ter sido fabricado por outra pessoa, que informa a senha junto. Por isso a restauração aproveita só o conteúdo, e só depois de conferido; e o cofre que já está no aparelho segue a regra oposta: nunca é recusado por conteúdo.

**Problema/Contexto:** até a 1.1.0 restaurar adotava para sempre o sal, o custo de derivação e a chave do cofre do arquivo (podiam vir com o mínimo aceito, 8 MiB e 1 iteração, ou com uma chave conhecida por quem fabricou), e o conteúdo entrava sem conferência. Um item com identificador `respiro` (igual à chave de uma parte fixa da lista da tela inicial) derrubava a tela a cada abertura, sem saída dentro do app.
**Decisão:** `restore` gera cabeçalho e chave novos com os parâmetros deste aparelho; `VaultContentCodec.decode` recebe a origem (`ContentOrigin`) e, para `IMPORTED`, exige o que o app sempre garantiu ao gravar (`VaultEntry.isWellFormed`, versão a partir de 1). Para `LOCAL`, não recusa nada: deixar o dono sem acesso seria pior que qualquer valor estranho. Em troca, o que consome o conteúdo aguenta valores absurdos (chaves da lista com prefixo, conta da validade com limites).
**Alternativas descartadas:** validar também o cofre local (um defeito na validação trancaria o dono para fora); comparar o sal para decidir se a cópia interna é "do mesmo cofre" (impediria recuperar um principal com o sal danificado).
**Como aplicar:** campo novo no modelo entra em `isWellFormed` se o app o garante ao gravar, e ganha um caso em `backup fabricado com item fora do que o app grava e recusado inteiro`. Tela nova que use o identificador de um item como chave usa um prefixo próprio.
**Evidência:** commits `40d5291` e `8de5e18`; `VaultRepositoryTest` (restauração gera sal e chave novos; nove formas de item fabricado são recusadas; o cofre local com os mesmos valores abre) e `ForgedVaultUiTest`. O revisor independente conferiu que nada do que a 1.0.0 e a 1.1.0 gravam é recusado.
