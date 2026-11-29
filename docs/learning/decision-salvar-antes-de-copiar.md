---
name: A senha nova só é copiada depois de salva
description: Na troca de senha o botão é "Salvar e copiar"; não existe copiar a senha nova antes de gravar
type: project
category: decision
date: 2026-11-29
---
Na tela de troca, a senha nova vai para a área de transferência somente depois de gravada no cofre.

**Problema/Contexto:** o fluxo natural seria copiar a senha nova, trocá-la no sistema e só então voltar para salvar. Se o usuário demorasse mais que o bloqueio automático (1 minuto por padrão), o cofre trancava, a tela era desmontada e a senha nova, já aceita pelo sistema, não estava salva em lugar nenhum.
**Por que importa:** é exatamente o caso de uso principal do app (trocas periódicas obrigatórias).
**Como aplicar:** não reintroduza um "copiar" para a senha ainda não salva. A senha anterior continua acessível: fica no topo do histórico, com botão de copiar, para ser informada no campo "senha atual" do sistema.
**Evidência:** achado da revisão independente de 29/11/2026; teste `SigiloAppTest` "cadastra um item e ao trocar a senha a anterior vai para o historico" confere a área de transferência depois de salvar.
