---
name: Garantir um caractere de cada tipo e embaralhar enviesava a senha aleatória
description: O método dava mais chance às senhas com os tipos bem distribuídos; o gerador passou a sortear tudo e refazer enquanto faltar um tipo
type: project
category: bug
date: 2026-11-30
---
A senha aleatória é sorteada inteira do alfabeto ligado e refeita enquanto faltar algum tipo pedido (`Draw.block`). Assim toda senha válida tem a mesma chance, e a entropia é a conta exata das senhas possíveis.

**Problema/Contexto:** até a 1.2.0 o gerador sorteava um caractere de cada tipo, completava com caracteres de qualquer tipo e embaralhava. Parece neutro, mas a chance de uma senha ficava proporcional ao produto de quantos caracteres de cada tipo ela tem. Com quatro posições, só números e símbolos, as senhas com dois de cada saíam 49,2% das vezes; o certo é 42,0%. A auditoria da 1.2.0 tinha registrado "sem viés".
**Por que importa:** não chegava a enfraquecer uma senha (custa um ou dois bits em cem), mas a entropia documentada não era a real, e o pedido do dono para o gerador novo citava a prevenção de viés.
**Como aplicar:** para sortear com uma exigência ("ao menos um de cada"), sorteie sem a exigência e descarte o que não a cumpre; não construa a senha já cumprindo. O mesmo `Draw.block` faz o reforço aleatório do modo Personalizada. A contagem das senhas válidas é por inclusão e exclusão (`Draw.countBlocks`).
**Evidência:** `PasswordGeneratorTest`, teste "toda senha aleatoria valida tem a mesma chance de sair" (100 mil amostras: 42,0% com a correção; a conta do método antigo dá 49,2%); `EntropyTest`, teste do trecho de caracteres sorteados (30 textos válidos, 2.000 de cada em 60 mil).
