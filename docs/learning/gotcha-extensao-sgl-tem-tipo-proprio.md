---
name: O Android dá à extensão .sgl o tipo de outro formato
description: O gerenciador de arquivos informa application/vnd.stardivision.writer-global para .sgl; o filtro de "Abrir com" precisa desse tipo além de application/octet-stream
type: project
category: gotcha
date: 2026-11-29
---
Um arquivo `.sgl` não chega ao app como "dados binários" quando vem do gerenciador de arquivos: chega como `application/vnd.stardivision.writer-global`.

**Problema/Contexto:** a tabela de tipos do Android associa `.sgl` a um formato antigo de editor de texto (StarOffice). O MediaStore e o app Arquivos usam essa tabela. O filtro do manifesto aceitava só `application/octet-stream`, na suposição de que o Android não conhecia a extensão: tocar no backup recebido não oferecia o Sigilo, e só o botão "Restaurar um backup" funcionava. O teste de JVM montava o intent com `octet-stream` e passava.
**Por que importa:** receber o arquivo e tocar nele é o caminho mais simples de trocar de aparelho, que o dono pediu.
**Como aplicar:** o filtro de `MainActivity` leva os dois tipos, e `MainActivityIntentTest` confere os dois e recusa os que não são de backup. Qualquer app pode mandar um arquivo desses tipos, então o conteúdo continua sendo entrada não confiável. Se a extensão do backup mudar um dia, confira antes o tipo que o Android dá a ela: `adb shell content query --uri content://media/external/downloads --projection _display_name:mime_type`.
**Evidência:** no emulador (API 36), `content query` mostra `mime_type=application/vnd.stardivision.writer-global` para todo `.sgl` em Downloads; antes da correção, `cmd package query-activities` com esse tipo não achava nenhuma activity; depois, o toque no app Arquivos abriu o Sigilo direto na tela de restaurar. O gerenciador de arquivos de outras fabricantes não foi conferido.
