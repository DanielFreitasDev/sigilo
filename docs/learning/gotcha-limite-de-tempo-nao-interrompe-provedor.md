---
name: Limite de tempo não interrompe chamada a provedor de documentos
description: withTimeout com runInterruptible não destrava E/S por Binder ou pipe; a chamada presa tem de ser abandonada, não esperada
type: project
category: gotcha
date: 2026-11-29
---
Para limitar uma gravação num documento escolhido pelo usuário, rode a chamada à parte (`async`) e espere só o resultado com `withTimeoutOrNull`. Estourado o limite, a chamada é abandonada.

**Problema/Contexto:** o backup grava pelo `ContentResolver`, que fala com o app dono do destino (Drive, por exemplo) por Binder e pipe. Envolver a chamada em `withTimeout` + `runInterruptible` não adianta: essa E/S não responde à interrupção da thread, então o limite só é percebido quando a chamada volta. Com o provedor travado, a vez de gravar ficava presa para sempre, o dono via "atualizando" sem fim e nem a cópia manual saía.
**Por que importa:** o limite parecia existir e o teste com um dublê "lento" passava. Só um dublê que trava de verdade (um `CountDownLatch` que nunca abre) mostrou o defeito.
**Como aplicar:** `BackupManager.writeVerified` é o modelo. A gravação abandonada continua existindo: enquanto ela estiver ativa, nada novo vai para aquele destino (quando destravasse, poria conteúdo antigo por cima do novo). O controle é por destino, para um provedor travado não impedir a cópia em outro.
**Evidência:** commit `c3af8c5`; `BackupManagerTest`, "provedor travado e abandonado e nao prende os backups seguintes"; achado da revisão final de 2026-11-29.
