---
name: Backup vazio quando o cofre trancava durante a escolha da pasta
description: O resultado do seletor de arquivos precisa ser tratado na Activity, não numa tela do Compose
type: project
category: bug
date: 2026-11-29
---
A gravação do backup é feita pelo `BackupManager`, no nível do app, e o seletor de destino é registrado na `MainActivity`. Desde que ele lê o arquivo em disco na hora de gravar (`VaultRepository.storedFile()`), não há mais bytes guardados em memória à espera do seletor.

**Problema/Contexto:** a primeira versão guardava os bytes do backup num `remember` da tela de Ajustes e tratava o resultado com `rememberLauncherForActivityResult`. Se o cofre trancasse (ou a tela girasse) com o seletor aberto, a tela era desmontada, o resultado se perdia e ficava no destino um arquivo de 0 bytes, sem aviso.
**Por que importa:** o usuário acreditaria ter um backup. É a pior falha possível num cofre sem recuperação de senha.
**Como aplicar:** qualquer fluxo que saia para uma tela do sistema e volte com resultado deve sobreviver a trancar o cofre: estado no `AppContainer`, registro na Activity, resultado como `AppNotice`. Se os bytes não estiverem mais em memória, o arquivo criado é apagado e o aviso é de falha.
**Evidência:** achado da revisão independente de 29/11/2026; `BackupExportTest` (substituído por `BackupManagerTest` na mesma data); exportação e restauração validadas no emulador na mesma data.
