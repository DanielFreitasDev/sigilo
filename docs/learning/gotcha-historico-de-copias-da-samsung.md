---
name: Histórico de cópias da Samsung guarda a senha depois da limpeza
description: Em aparelho Samsung, clearPrimaryClip() não tira a senha do histórico de cópias do sistema, e não há API para um app apagar um item dele; o app só pode avisar
type: project
category: gotcha
date: 2026-11-30
---
Num Samsung, a limpeza da área de transferência só apaga a cópia atual. A senha continua no histórico de cópias do sistema (o painel "Área de transferência" do teclado da Samsung), sem prazo para sumir, e o app não tem como tirá-la de lá. O que o app pode fazer é dizer a verdade ao dono a cada cópia.

**Problema/Contexto:** o dono copiou uma senha na 1.2.0, viu "A área de transferência é limpa em 30 s", esperou e encontrou a senha no teclado da Samsung. O sistema da Samsung (One UI) grava num histórico à parte o que passa por `setPrimaryClip`, e `clearPrimaryClip()` não mexe nesse histórico. Pelos relatos públicos, a marca `EXTRA_IS_SENSITIVE` também não impede a gravação: gerenciadores que a usam têm a mesma queixa. Trocar de teclado não muda nada: o histórico é do sistema, não do teclado. A Samsung confirmou o comportamento em abril de 2025 e disse que não há ajuste para apagar sozinho.
**Por que importa:** a mensagem do app prometia uma limpeza que, num Samsung, não tira a senha do alcance de quem pega o celular destrancado. Os testes e o emulador (Android puro) nunca mostrariam isso: lá a limpeza funciona.
**Como aplicar:** `SecureClipboard.historyOutlivesClear` diz se o aparelho é desse tipo (hoje, fabricante "samsung"), e todo aviso de cópia passa por `showCopied` (`ui/AppLocals.kt`), que acrescenta o alerta. Um ponto novo que copie um segredo usa `showCopied`, nunca `showSnackbar` direto. Não tente apagar o histórico por API oculta da Samsung nem enchendo o histórico de cópias falsas: não há como validar sem o aparelho e a segunda destrói o histórico do dono. O caminho que evita o problema de verdade é não usar a área de transferência (preenchimento automático), que é uma funcionalidade nova e depende de decisão do dono.
**Evidência:** relato do dono em 30/11/2026, num Samsung com a 1.2.0; `PasswordChangeFlowUiTest` (dois testes "em aparelho Samsung..." falham sem o `showCopied`) e `SecureClipboardTest` ("so em aparelho Samsung..."); confirmação pública da Samsung em https://us.community.samsung.com/t5/Suggestions/Implement-Auto-Delete-Clipboard-History-to-Prevent-Sensitive/td-p/3200743 e relatos iguais com outros gerenciadores em https://community.bitwarden.com/t/autoclear-clipboard-doesnt-clear-clipboard-history/68811.

**Não conferido:** nenhum aparelho Samsung estava ligado ao computador. Não foi medido se a cópia atual some no prazo num Samsung (colar com toque longo depois de 30 s), nem a partir de qual versão da One UI o histórico existe; o alerta vale para todo Samsung por precaução.
