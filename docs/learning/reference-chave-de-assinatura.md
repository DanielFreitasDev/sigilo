---
name: Chave de assinatura do release
description: Onde fica a chave que assina o APK e por que perdê-la apaga o cofre de quem atualizar
type: reference
category: reference
date: 2026-11-29
---
A chave de assinatura fica fora do repositório, em `~/.config/sigilo/` na máquina de desenvolvimento: `sigilo-release.jks` e `keystore.properties` (caminho, alias e senhas). O build lê uma cópia de `keystore.properties` na raiz do projeto, ignorada pelo Git.

**Por que importa:** o Android só atualiza um app assinado com a mesma chave. Sem ela, instalar uma versão nova exige desinstalar a antiga, e desinstalar apaga o cofre.
**Como aplicar:** nunca versione esses dois arquivos. Tenha uma cópia deles fora desta máquina. Antes de qualquer release, confira se a impressão digital do certificado continua a mesma: `keytool -list -keystore ~/.config/sigilo/sigilo-release.jks`, ou, sem digitar a senha, `apksigner verify --print-certs` no APK novo e no da versão anterior.
**Evidência:** certificado `CN=Sigilo`, SHA-256 `6A:A1:61:1E:71:18:21:9C:C1:8A:68:DB:3F:F4:34:22:86:92:AF:5B:5A:6E:71:49:76:BD:1E:76:19:96:51:E8`, criado em 29/11/2026.
