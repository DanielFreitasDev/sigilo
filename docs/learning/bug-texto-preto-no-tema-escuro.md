---
name: Texto preto no tema escuro nas telas fora de um Surface
description: A cor padrão de texto do Compose é preta; telas que não passam por Surface ou Scaffold ficavam com letra preta no escuro
type: project
category: bug
date: 2026-11-29
---
O tema fornece a cor padrão do conteúdo: `SigiloTheme` publica `LocalContentColor` com `onBackground`. Nenhuma tela depende de estar dentro de um `Surface` ou `Scaffold` para ter texto legível.

**Problema/Contexto:** na 1.0.0, as telas de boas-vindas e de desbloqueio desenhavam texto sem cor explícita e sem `Surface` por perto. O `LocalContentColor` do Compose tem preto como valor padrão, e só `Surface` e `Scaffold` o trocam pela cor do tema. No tema escuro o resultado era letra preta sobre fundo quase preto. Os temas, os esquemas de cor e o compilador não acusam nada.
**Por que importa:** o defeito só aparece olhando a tela no tema escuro, e justo nas duas telas por onde o dono entra no app.
**Como aplicar:** não mexa na cor de cada `Text`: mantenha o `LocalContentColor` fornecido em `ui/theme/Theme.kt`. Tela nova: confira nos dois temas, em capturas ou no emulador. Par de cores novo entra em `contrastPairs` (`ui/theme/Color.kt`), que `ThemeContrastTest` percorre nos dois temas. Esse teste cobre pares declarados; texto que ficou sem cor é pego por `LegibilityScreensTest`, que desenha cada tela e mede o contraste na imagem.
**Evidência:** corpo do commit `02ae60c` (a causa e a correção); `Theme.kt`, comentário junto de `LocalContentColor provides scheme.onBackground`. Prova de que o teste pega o defeito (2026-11-29): com `color = Color.Black` forçado no título do cofre vazio, `LegibilityScreensTest` falhou no tema escuro com 1,08:1 (texto `#000000` sobre `#0B0D0C`) e continuou passando no claro.
