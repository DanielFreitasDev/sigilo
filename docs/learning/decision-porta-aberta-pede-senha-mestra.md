---
name: Ajuste que abre uma porta para depois pede a senha mestra
description: Ativar biometria, liberar capturas e escolher o destino do backup automático exigem a senha mestra; fechar uma porta não exige nada
type: project
category: decision
date: 2026-11-29
---
Com o cofre aberto, um ajuste só pede a senha mestra de novo se deixar um caminho de volta para quem não é o dono. Hoje são três: ativar a biometria, liberar capturas de tela e ligar (ou trocar o destino de) o backup automático. Todos passam por `ConfirmMasterPasswordDialog`, com o mesmo freio de tentativas do desbloqueio.

**Problema/Contexto:** quem pega o celular com o cofre aberto já vê o que está na tela; nenhum ajuste muda isso. O que muda é o depois. Na 1.1.0, essa pessoa (sabendo o PIN do aparelho) cadastrava a própria digital no Android, religava a biometria no Sigilo e passava a abrir o cofre quando quisesse. A documentação dizia "sem o dedo do dono", mas o Android não diz ao app de quem é o dedo: qualquer digital cadastrada serve.
**Alternativas descartadas:** pedir a senha em todo ajuste de segurança (o prazo de bloqueio vai no máximo a 15 minutos e a tela apagada tranca na hora: o atrito não compra nada); pedir também para desligar proteções já fechando portas (desativar a biometria e voltar a bloquear capturas nunca pedem nada). O convite de biometria logo depois de criar ou restaurar o cofre não pede a senha de novo: ela acabou de ser digitada.
**Como aplicar:** ajuste novo que faça o cofre abrir de outro jeito, sair do aparelho sozinho ou ficar visível para outros apps entra em `ProtectedAction`. O texto do diálogo diz a consequência em uma frase.
**Evidência:** commits `4eae1c8` e `d9c3c7f`; `SettingsUiTest` e `BackupUiTest` (senha certa, errada, cancelar, cinco erros trancam o cofre). O terceiro ajuste entrou por apontamento do revisor independente.
