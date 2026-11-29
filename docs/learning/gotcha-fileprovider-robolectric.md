---
name: FileProvider guarda a pasta da authority entre testes do Robolectric
description: O segundo teste que compartilha um arquivo falha com "Failed to find configured root"
type: project
category: gotcha
date: 2026-11-29
---
Em teste Robolectric que chama `FileProvider.getUriForFile`, limpe o cache estático do `FileProvider` no `@Before`.

**Problema/Contexto:** o `FileProvider` do `androidx.core` guarda, num `HashMap` estático (`sCache`), as pastas configuradas de cada authority. O Robolectric reaproveita a classe entre os testes da mesma configuração, mas dá a cada teste uma pasta de dados nova. O primeiro teste que compartilha passa; os seguintes recebem `IllegalArgumentException: Failed to find configured root`, porque a pasta guardada é a do primeiro.
**Por que importa:** parece defeito do `res/xml/backup_share_paths.xml` ou do manifesto, mas no aparelho a pasta não muda e o código está certo.
**Como aplicar:** `FileProvider::class.java.getDeclaredField("sCache")`, `isAccessible = true`, e `clear()` no mapa antes de cada teste (veja `BackupManagerTest.setUp`). Não mude o código de produção por causa disso.
**Evidência:** `BackupManagerTest` em 29/11/2026: o teste de compartilhar passava sozinho e falhava quando outro teste de compartilhar rodava antes; com a limpeza, 20 de 20 em três execuções seguidas.
