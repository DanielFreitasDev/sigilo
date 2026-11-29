---
name: Uma cor de marca só, o jade
description: A identidade usa o jade sobre neutros; âmbar e vermelho ficam para atenção e perigo, porque o dono rejeitou as cores demais da 1.0.0
type: project
category: decision
date: 2026-11-29
---
A paleta tem uma cor de marca, o jade (`7FDDB6` no escuro, `0E6B4E` no claro), sobre neutros levemente esverdeados. Âmbar significa atenção, vermelho significa perigo. Nenhuma cor é decorativa.

**Problema/Contexto:** a 1.0.0 tinha gradientes roxo, azul e ciano, avatares coloridos e fundo animado. O dono rejeitou esse "carnaval de cores". Uma cor só deixa o significado das outras claro: se o âmbar aparece, algo pede atenção.
**Por que importa:** cada cor nova decorativa tira o sentido do âmbar e do vermelho, que são os avisos de senha perto de vencer e de erro. Os papéis "secundário" e "terciário" do Material repetem tons do jade, e não há cor dinâmica do papel de parede (`Theme.kt`: o cofre deve ter sempre a mesma cara, para o dono reconhecer o app ao digitar a senha mestra).
**Como aplicar:** não acrescente cor de marca. As exceções de hoje têm função: a nota de força vai do vermelho ao jade (a nota máxima é a cor da marca) e números e símbolos de uma senha têm cor própria, para não confundir 0 com O ou 1 com l. Par de cores novo entra em `contrastPairs` (`ui/theme/Color.kt`), com 4,5:1 para texto e 3:1 para contornos.
**Evidência:** corpo do commit `5ec801d`; comentário de abertura e valores de `ui/theme/Color.kt`. A rejeição do visual da 1.0.0 foi instrução explícita do dono em 2026-11-29.
