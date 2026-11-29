---
name: Lint barra caminho vetorial longo, então o ícone com guilhochê é imagem
description: O lint reprova VectorPath com mais de 800 caracteres; o ícone com milhares de pontos virou WebP por densidade, e a tela de abertura usa vetor com arcos
type: project
category: gotcha
date: 2026-11-29
---
Desenho com muitos pontos (o guilhochê) vai como WebP por densidade de tela, não como `VectorDrawable`. Só o que tem poucos pontos fica em vetor.

**Problema/Contexto:** as linhas finas do guilhochê somam milhares de pontos. Num vetor, o caminho (`pathData`) fica enorme, pesa para o Android abrir, e o lint (`VectorPath`, que reprova caminhos de mais de 800 caracteres, valor informado nesta sessão) falha o build, porque os avisos do projeto são erro.
**Por que importa:** a primeira ideia, manter tudo em vetor para ter um arquivo só, não passa no lint e nem seria bom para o app.
**Como aplicar:** o ícone do app tem o fundo e a versão monocromática em vetor (a monocromática usa arcos, `A` no `pathData`, em vez de milhares de pontos) e o desenho principal como `ic_launcher_foreground.webp` em cada `mipmap-*`. A tela de abertura usa `ic_splash.xml` (com variante em `drawable-night`), em vetor e sem as faixas de guilhochê: o Android mostra esse ícone em 288 dp, e a imagem de 108 dp ampliada saía borrada. Tudo isso é gerado por `scripts/generate_brand_assets.py`: mude o script e rode de novo, não edite os arquivos à mão.
**Evidência:** corpos dos commits `90e2022` e `4472dcf`; `app/src/main/res/drawable/ic_launcher_monochrome.xml` e `ic_splash.xml` (arcos) e os `.webp` em `mipmap-*`. O limite exato de 800 caracteres não foi conferido na documentação do lint.
