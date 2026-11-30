---
name: Cópia de segurança velha ressuscitava a senha mestra antiga
description: Na troca de senha mestra e na restauração, o vault.bak é apagado antes de o arquivo novo assumir o lugar
type: project
category: bug
date: 2026-11-29
updated: 2026-11-29
---
Com `PreviousVersion.DISCARD` (até a 1.1.0, `keepPrevious = false`), `VaultStorage.write` apaga `vault.bak` (e sincroniza o diretório) antes do rename do principal e só depois grava a cópia nova, também de forma atômica. Esse modo vale só quando o cabeçalho muda; a recuperação de um principal danificado usa outro (veja `bug-recuperacao-apagava-a-copia.md`).

**Problema/Contexto:** a versão 1.0.0 renomeava o principal e só depois copiava para o `.bak`. Se o processo morresse entre os dois passos, o `.bak` ficava com o cofre antigo. No próximo desbloqueio com a senha antiga, o principal respondia "senha errada", `openFromDisk` tentava a cópia (precisa tentar: chave embrulhada corrompida é indistinguível de senha errada), ela abria e era gravada por cima do principal. A troca de senha era desfeita em silêncio.
**Por que importa:** a cópia de segurança é tentada a cada senha errada, então qualquer `.bak` com conteúdo anterior a uma troca de senha é uma porta para a senha antiga.
**Como aplicar:** nunca reordene a gravação para deixar um `.bak` antigo coexistir com um principal novo de outro cabeçalho. Falha ao regravar o `.bak` depois do principal não falha a operação; o que sobra é ficar sem cópia. `VaultRepository.persist` adota a sessão nova se a gravação lançar com o arquivo novo já em disco, para memória e disco não ficarem com cabeçalhos diferentes. Arquivo de versão mais nova (`UnsupportedVaultVersionException`) nunca é trocado pela cópia.
**Evidência:** revisão independente de 29/11/2026; testes `VaultRepositoryTest` "morte do processo logo depois de gravar a troca de senha mestra..." e "...a restauracao..." falham com a ordem antiga (conferido). O cofre fixo `core/src/test/resources/fixtures/vault-1.0.0.sgl` (nunca regerar) prova que a 1.1.0 abre os arquivos da 1.0.0.
