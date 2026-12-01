---
name: Léxico próprio, com gênero e categoria, em vez de uma lista de palavras pronta
description: As frases com sentido precisam saber o gênero e a categoria de cada palavra, o que nenhuma lista pública traz; a lista foi escrita para o projeto e conferida por script
type: project
category: decision
date: 2026-11-30
---
A lista de palavras do gerador (`core/src/main/resources/lexicon/`, mais de 4.700 palavras) foi escrita para o projeto. Cada substantivo tem gênero e categoria, cada adjetivo tem classe, e os verbos trazem a terceira pessoa.

**Problema/Contexto:** o dono pediu combinações naturais ("CaféComCanela", "MontanhaVerde!29"), e não palavras emendadas. Concordância ("montanha verde", "pincel amarelo", "no jardim", "na varanda") e sentido ("suco de manga", e não "suco de martelo") exigem palavras classificadas.
**Alternativas descartadas:** as listas prontas para frases-senha em português (Diceware, BIP-39) não têm gênero nem categoria, e trariam mais uma licença para acompanhar. Derivar a lista dos dicionários de frequência que o app já carrega traria verbos conjugados, gírias, nomes próprios e palavrões.
**Como aplicar:** os arquivos guardam as palavras com acento, para poderem ser lidas e revistas; a leitura tira os acentos. `Lexicon.parse` recusa palavra repetida e forma que pertença a duas classes (o substantivo "torta" e o feminino do adjetivo "torto", o verbo "lavar" e o substantivo "lava"): com uma forma em duas classes, dois moldes de frase chegariam à mesma senha e a entropia contada seria maior que a real. Ao acrescentar palavras, evite as que viram outra sem o acento e as que servem de xingamento. Uma palavra nova muda o tamanho das listas, então rode `WordPresetsTest`.
**Evidência:** a primeira versão da lista tinha 32 entradas recusadas por essas regras (entre elas "castanho", "torto", "sábio", "segurar/segura" e "fritar/frita"). `LexiconTest` e `NaturalGrammarTest` conferem as regras e a concordância; `WordPresetsTest` mede que, sem maiúsculas e sem separador, menos de um par de palavras em dez mil se emenda de dois jeitos.
