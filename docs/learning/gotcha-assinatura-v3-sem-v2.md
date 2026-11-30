---
name: Com o esquema v3 ligado, o APK sai sem o v2
description: Com minSdk 28 ou mais e enableV3Signing, o AGP grava só a assinatura v3; um APK assim atualiza um instalado com v2 se o certificado for o mesmo
type: project
category: gotcha
date: 2026-11-29
---
O APK de release da 1.2.0 em diante tem só a assinatura v3. Isso é esperado, e não impede atualizar quem tem a 1.1.0 (v2): o Android compara o certificado de quem assinou, não o esquema.

**Problema/Contexto:** `enableV2Signing = true` junto com `enableV3Signing = true` não produz um APK "v2 + v3". Com o `minSdk` do app (31), o AGP 9.5.3 omite o v2, porque todo Android a partir do 9 confere o v3 primeiro; o `apksigner sign` direto se comporta igual. O `apksigner verify -v` mostra "v2 false, v3 true", o que parece erro de configuração para quem esperava os dois.
**Por que importa:** o v3 existe para permitir a troca da chave de assinatura no futuro (`apksigner rotate`), sem desinstalar o app, o que apagaria o cofre. A dúvida natural é se a mudança de esquema quebra a atualização; quebrar significaria o dono ter de desinstalar.
**Como aplicar:** nas notas de uma release, informe o esquema e a impressão digital do certificado, que continua a mesma. Antes de publicar uma mudança em `signingConfigs`, repita o teste de atualização no emulador (`reference-validacao-no-emulador.md`). Baixar o `minSdk` para menos de 28 traria o v2 de volta.
**Evidência:** commit `c64197c`; no emulador (API 36), em 29/11/2026, o APK candidato da 1.2.0 (só v3) instalou com `adb install -r` por cima da 1.1.0 publicada (só v2): "Success", `vault.sgl` e `vault.bak` idênticos byte a byte antes e depois, cofre aberto pela digital e pela senha mestra. Fora do emulador isso ainda não foi conferido.
