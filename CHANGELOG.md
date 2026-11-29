# Mudanças

O formato segue o [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/) e as versões seguem o
[Versionamento Semântico](https://semver.org/lang/pt-BR/).

## [1.0.0] - 2026-11-29

Primeira versão.

### Adicionado

- Cofre local cifrado com AES-256-GCM e chave derivada da senha mestra por Argon2id.
- Itens com usuário, endereço, anotações, senha atual e histórico de todas as senhas anteriores.
- Validade por item, com destaque para o que está vencendo ou vencido.
- Troca de senha guiada, com aviso quando a senha nova repete uma já usada no item.
- Sugestões de senha aleatórias (quatro níveis de dificuldade) ou construídas sobre uma palavra,
  com trocadilhos.
- Medidor de força com tempo estimado de quebra, incluindo dicionários em português.
- Desbloqueio por senha mestra ou por biometria ligada ao Android Keystore.
- Bloqueio automático, bloqueio de capturas de tela e limpeza da área de transferência.
- Backup cifrado em arquivo e restauração no primeiro acesso.
- Temas claro e escuro.

[1.0.0]: https://github.com/DanielFreitasDev/sigilo/releases/tag/v1.0.0
