<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/banner-dark.webp">
    <img src="docs/assets/banner-light.webp" alt="Sigilo: cofre de senhas offline para Android, com o selo de jade e a fechadura ao centro" width="100%">
  </picture>
</p>

<p align="center">
  <a href="https://github.com/DanielFreitasDev/sigilo/actions/workflows/ci.yml"><img src="https://github.com/DanielFreitasDev/sigilo/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="https://github.com/DanielFreitasDev/sigilo/releases/latest"><img src="https://img.shields.io/github/v/release/DanielFreitasDev/sigilo?color=0E6B4E&label=vers%C3%A3o" alt="Última versão"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white" alt="Android 12 ou mais novo">
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 2.4">
  <img src="https://img.shields.io/badge/internet-nenhuma-0E6B4E" alt="Sem acesso à internet">
  <a href="LICENSE"><img src="https://img.shields.io/badge/licen%C3%A7a-MIT-7FDDB6" alt="Licença MIT"></a>
</p>

<p align="center">
  <b>Cofre de senhas para Android: local, offline e com o histórico de cada senha.</b><br>
  Feito para quem precisa trocar senhas de tempos em tempos e nunca pode repetir uma que já usou.
</p>

<p align="center">
  <a href="#instalar">Instalar</a> ·
  <a href="#o-que-ele-faz">Recursos</a> ·
  <a href="#identidade">Identidade</a> ·
  <a href="#segurança">Segurança</a> ·
  <a href="#backup-e-troca-de-aparelho">Backup</a> ·
  <a href="#desenvolver">Desenvolver</a>
</p>

<p align="center">
  <img src="docs/screenshots/escuro-desbloqueio.webp" width="23%" alt="Tela de desbloqueio no tema escuro, com o selo de jade e o campo da senha mestra">
  <img src="docs/screenshots/escuro-cofre.webp" width="23%" alt="Lista do cofre no tema escuro, com um selo de guilhochê diferente em cada item">
  <img src="docs/screenshots/escuro-detalhe.webp" width="23%" alt="Detalhe de um item no tema escuro, com força da senha, validade e histórico">
  <img src="docs/screenshots/escuro-gerador.webp" width="23%" alt="Gerador de senhas no tema escuro, com os seis modos, as opções e as sugestões com nota de força, tempo de quebra e bits">
</p>
<p align="center">
  <img src="docs/screenshots/claro-boas-vindas.webp" width="23%" alt="Tela de boas-vindas no tema claro">
  <img src="docs/screenshots/claro-cofre.webp" width="23%" alt="Lista do cofre no tema claro, com um item perto do vencimento">
  <img src="docs/screenshots/claro-detalhe.webp" width="23%" alt="Detalhe de um item no tema claro, com o histórico de senhas">
  <img src="docs/screenshots/claro-ajustes.webp" width="23%" alt="Ajustes no tema claro, com a seção Backup e troca de aparelho">
</p>

## Por que existe

Alguns sistemas obrigam a trocar a senha a cada dois meses e recusam qualquer senha que já tenha sido
usada. O resultado é conhecido: senhas inventadas na pressa, a anterior esquecida justo quando o
sistema a pede, e nenhuma lembrança do que já foi usado.

O Sigilo resolve esse ciclo. Ele lembra a senha atual, guarda todas as anteriores, avisa quando o
prazo está chegando e sugere a próxima.

## O que ele faz

| | |
| --- | --- |
| **Histórico por item** | Cada item tem a senha atual e todas as anteriores, com o período em que cada uma valeu. |
| **Validade** | Informe de quanto em quanto tempo o sistema exige troca. O que está vencendo ou vencido vai para o topo da lista. |
| **Troca guiada** | A tela de troca deixa a senha atual à mão, sugere a nova e avisa se ela já foi usada naquele item. |
| **Gerador com seis modos** | Aleatória, Memorável (`GatoBola47`), Natural (`MontanhaVerde!29`), Personalizada, Híbrida (`C@f3.Com.C@n3la#825`) e Frase-senha (`cavalo-bateria-grampo-janela`), cada um em quatro níveis de dificuldade. |
| **Frases que fazem sentido** | O modo Natural monta frases em português com concordância, a partir de uma lista própria de mais de 4.700 palavras: `AnelDePrata`, `GatoPretoNaVaranda`, `TortaDeLimaoGelada`. |
| **Com as suas palavras** | No modo Personalizada, `cachorro` vira `C@ch0rro` mais um reforço sorteado, e `café com canela` vira `Cafe.Com.Canela` com as trocas e os números que você pedir. |
| **Tudo ajustável** | Maiúsculas, minúsculas, números, símbolos, quantidade de palavras, separador, posição dos números e trocas de letras. O que você desliga não aparece na senha. |
| **Força de verdade** | Nota, tempo estimado de quebra e bits, reconhecendo palavras em português, nomes e trocadilhos previsíveis. Senha com palavras é medida supondo que o atacante conhece o método, e vem com alerta quando é fraca. |
| **Senha mestra ou biometria** | A digital abre o cofre por uma chave guardada no chip de segurança do aparelho. |
| **Backup automático** | Um arquivo cifrado, regravado a cada mudança do cofre e conferido depois de gravar. |
| **Troca de aparelho** | O mesmo arquivo restaura o cofre num celular novo. |
| **Claro e escuro** | Dois temas, com a mesma identidade. |

### Como fica a troca de senha

1. Abra o item e toque em **Trocar senha**.
2. Escolha uma sugestão (ou digite a sua) e toque em **Salvar e copiar**. A senha nova já está
   guardada e na área de transferência; a anterior foi para o histórico.
3. No sistema, cole a nova. Se ele pedir a senha atual, ela está no topo do histórico do item, com
   um botão de copiar.

A senha nova só é copiada depois de salva. Assim, se o cofre trancar enquanto você está no outro
app, nada se perde.

## Identidade

"Sigilo" vem do latim *sigillum*, o pequeno selo que lacrava as cartas. A marca é o **selo de jade**:
um disco de borda ondulada com uma fechadura, cercado por **guilhochê**, o desenho de linhas finas
entrelaçadas das cédulas e dos passaportes, criado para dificultar a falsificação.

- **Um selo por item.** Cada item do cofre ganha um guilhochê gerado a partir do nome dele. O mesmo
  nome dá sempre o mesmo desenho, então dá para reconhecer um item sem depender de cor.
- **Uma cor de marca.** O jade, sobre neutros. O âmbar sinaliza atenção e o vermelho, perigo. Fora
  isso só a nota de força (do vermelho ao jade) e a cor dos números e símbolos de uma senha usam
  outras cores. Os pares de texto e fundo das telas são medidos contra a WCAG 2.2 (norma de
  acessibilidade): 4,5:1 de contraste para texto.
- **Três fontes, dentro do app**, porque ele não tem internet para baixá-las: Fraunces (com
  serifa) nos títulos, Manrope na interface e JetBrains Mono nas senhas.
- **Barras de vidro fosco** flutuam sobre o conteúdo, com a navegação em cápsula e o botão
  **Nova senha** ao lado dela.

O ícone do app, a tela de abertura e as imagens deste README saem de
`scripts/generate_brand_assets.py`, com a mesma geometria que o app desenha em tempo real.

## Segurança

```mermaid
flowchart LR
    S["Senha mestra"] -- "Argon2id<br>64 MiB · 3 iterações" --> K["Chave da senha"]
    K -- "abre" --> V["Chave do cofre<br>32 bytes aleatórios"]
    B["Digital"] -- "Android Keystore<br>(StrongBox ou TEE)" --> V
    V -- "AES-256-GCM" --> C[("Itens, senhas<br>e históricos")]
```

- **Sem internet.** O app não declara a permissão `INTERNET`: o próprio Android o impede de abrir
  qualquer conexão. Ele declara só duas permissões: `USE_BIOMETRIC` (digital) e
  `HIDE_OVERLAY_WINDOWS` (veja "Discreto").
- **Tudo cifrado.** Nem o nome dos itens fica em claro. Um bit alterado no arquivo é detectado.
- **Biometria amarrada à criptografia.** A chave só funciona logo depois de uma digital válida, e é
  invalidada se alguém cadastrar uma digital nova no aparelho. Ela fica no chip de segurança
  dedicado (StrongBox) quando o aparelho tem; se o chip falhar, cai para o ambiente seguro padrão
  do processador (TEE).
- **O que abre uma porta pede a senha mestra.** Ativar a biometria, liberar capturas de tela, ligar
  o backup automático, salvar uma cópia e enviar o cofre para outro aparelho só acontecem com a
  senha mestra, mesmo com o cofre já aberto. Quem pega o celular destrancado não sai dali com um
  jeito próprio de voltar, nem com uma cópia do cofre.
- **Tranca sozinho.** Ao ficar em segundo plano (1 minuto por padrão) e na hora quando a tela apaga.
  O prazo é conferido também por um relógio que continua contando com o aparelho dormindo.
- **Freio contra palpites.** Depois de quatro erros, cada nova tentativa impõe uma espera crescente,
  medida por um relógio que não se altera mudando a hora do aparelho. Uma senha mestra nova precisa
  ter 15 caracteres e nota "Forte".
- **Discreto.** Bloqueia capturas de tela, esconde o cofre da lista de apps recentes, limpa a área
  de transferência e fica fora do preenchimento automático e do backup do Google. Os campos de
  senha não guardam histórico de "desfazer", o teclado é avisado para não aprender o que você
  digita, e uma senha revelada volta a se ocultar sozinha em 30 segundos. A limpeza da área de
  transferência continua valendo mesmo se o Android encerrar o app, e o app pede ao Android que
  nenhum outro app desenhe por cima das telas dele.
- **Build conferido.** O build confere o SHA-256 de cada dependência, e o CI reprova um APK que peça
  qualquer permissão além das duas do app.

O modelo de ameaças completo, incluindo **o que o app não consegue proteger**, está em
[docs/SEGURANCA.md](docs/SEGURANCA.md). A auditoria de segurança feita antes da 1.2.0, com cada
achado, a correção e o teste que a prova, está em [docs/AUDITORIA.md](docs/AUDITORIA.md). Para
relatar uma falha, veja [SECURITY.md](SECURITY.md).

> [!WARNING]
> **Não existe recuperação de senha mestra.** Se você esquecê-la, ninguém abre o cofre. Faça o
> backup cifrado e guarde a senha mestra em lugar seguro.

## Instalar

1. Baixe o `sigilo-<versão>.apk` da página de
   [releases](https://github.com/DanielFreitasDev/sigilo/releases/latest).
2. Abra o arquivo no celular. O Android vai pedir para autorizar a instalação de apps dessa origem.

Requer Android 12 ou mais novo.

## Backup e troca de aparelho

O backup é o próprio arquivo do cofre, com extensão `.sgl`. Ele só abre com a **senha mestra que
valia quando foi feito**. Por isso pode ficar em qualquer lugar.

> [!IMPORTANT]
> O Android não avisa nenhum app antes de uma formatação. A única proteção é manter o backup em
> dia. A tela inicial avisa quando nunca houve backup, quando há alterações que ainda não estão
> nele e quando o backup automático falhou.

Em **Ajustes → Backup e troca de aparelho**:

- **Backup automático.** Você escolhe um arquivo de destino uma vez, pelo seletor de arquivos do
  Android. O app o regrava a cada mudança no cofre, com cerca de 2 segundos de atraso para juntar
  alterações seguidas. Fica sempre uma única cópia, a mais recente: não há histórico de versões do
  backup. O app continua sem internet. Se o arquivo estiver numa pasta do Google Drive, quem o
  envia para a nuvem é o app do Drive.
- **Salvar uma cópia agora.** Exportação manual para um arquivo à sua escolha.
- **Enviar para outro aparelho.** Passa o arquivo cifrado pelo compartilhamento do Android (Quick
  Share, por exemplo). Enviar não conta como backup, porque o app não sabe se o arquivo chegou.

Toda gravação de backup é lida de volta e comparada byte a byte com o cofre; só então conta como
backup. Se o provedor do destino não permitir a releitura, a gravação vale sem essa conferência.

### Trocar de celular

1. No aparelho antigo, confira em **Ajustes** se o último backup é recente e use **Enviar para
   outro aparelho** (ou **Salvar uma cópia agora** e leve o arquivo como preferir).
2. No aparelho novo, instale o Sigilo (veja [Instalar](#instalar)).
3. Toque no arquivo recebido e escolha **Restaurar backup do Sigilo**, ou abra o app e escolha
   **Restaurar um backup** na primeira tela.
4. Digite a senha mestra que valia quando o backup foi feito.

A restauração só acontece num Sigilo que ainda não tem cofre. Depois dela, o app oferece ativar a
digital de novo, e o backup automático precisa ser configurado outra vez neste aparelho: o destino
dele não viaja no arquivo.

## Perguntas frequentes

**Esqueci a senha mestra. E agora?**
Não há como abrir o cofre. Se você tem um backup feito com uma senha mestra que ainda lembra, limpe
os dados do app nas configurações do Android e restaure esse backup.

**Por que não sincroniza na nuvem?**
Dá para sincronizar com segurança, mas um servidor é mais uma peça para manter e atacar, e exigiria
dar ao app acesso à internet. O backup automático em arquivo entrega a recuperação sem nada disso. Se
você quiser a cópia na nuvem, aponte o destino para uma pasta que o app do seu provedor sincronize.

**Troquei a senha mestra. Meus backups antigos ainda abrem?**
Sim, com a senha da época em que foram feitos. O backup automático passa a gravar o cofre com a
senha nova.

**As senhas feitas com palavras são seguras?**
Depende de quanto é sorteado, e o app mostra a conta. Cada palavra sorteada da lista vale cerca de
12 bits: uma frase-senha de quatro palavras passa de 48 bits, o que no cenário do medidor resiste
séculos. Já uma frase curta como `MontanhaVerde!29` é fraca, mesmo com maiúscula, número e símbolo,
porque sai de um método com poucas combinações; ela aparece com essa nota e com um alerta.

**E as senhas com uma palavra minha?**
São as mais fracas, e o app mostra isso: elas são medidas supondo que o atacante conhece a palavra.
A força vem só do reforço sorteado, que cresce com a dificuldade escolhida.

**Trocar letras por símbolos (a por @, e por 3) deixa a senha mais forte?**
Quase nada. Os programas de quebra de senha conhecem todas essas trocas. Elas servem para cumprir a
exigência de número e símbolo de um sistema sem desfigurar a palavra, e o app conta como força só o
pouco que a escolha de quais letras trocar acrescenta.

**Por que a nota de uma senha que parece boa saiu baixa?**
O medidor estima o esforço de um atacante esperto, que conhece dicionários, nomes, datas e
trocadilhos comuns. Tamanho e variedade de caracteres, sozinhos, enganam.

## Desenvolver

Pré-requisitos: JDK 17 ou mais novo (validado com o 25) e o Android SDK com a plataforma 37.2.
O script da identidade, opcional, precisa de Python 3 e do Pillow.

```bash
./gradlew :app:assembleDebug                 # APK de desenvolvimento
./gradlew spotlessCheck :core:test :app:testDebugUnitTest :app:lintDebug   # verificação completa
./gradlew :app:connectedDebugAndroidTest     # testes que precisam de emulador ou aparelho
./gradlew spotlessApply                      # formata o código
python3 scripts/generate_brand_assets.py     # regera ícone, tela de abertura e imagens do README
```

O projeto tem dois módulos:

- **`core/`**: Kotlin puro, sem Android. Criptografia, formato do cofre, gerador e medidor de força.
  Tudo aqui é testado direto na JVM.
- **`app/`**: o aplicativo Android em Jetpack Compose, a biometria e a integração com o sistema. A
  identidade visual fica em `ui/theme/` (cores e fontes), `ui/brand/` (selo e guilhochê) e
  `ui/components/` (barras de vidro, botões e controles).

Os testes cobrem o formato do arquivo (inclusive adulteração byte a byte), o vetor oficial do
Argon2id, a recuperação de arquivo corrompido, o gerador, o medidor de força, o backup e os fluxos
de tela de ponta a ponta. Um cofre gravado pela 1.0.0 fica guardado em
`core/src/test/resources/fixtures/`, como prova de que as versões novas continuam abrindo o que a
antiga gravou.

O que recebe arquivo de fora passa por **fuzzing** (teste com milhares de entradas geradas e
deformadas de propósito): toda inversão de um bit do cofre da 1.0.0 tem de ser recusada, e nenhum
conteúdo fabricado pode derrubar a leitura. A regressão roda na suíte normal em poucos segundos; a
campanha longa fica em `core/src/test/kotlin/.../core/fuzz/FuzzCampaign.kt`, para rodar à mão antes
de uma release.

O build confere o SHA-256 de cada dependência e plugin contra `gradle/verification-metadata.xml`.
Ao mudar qualquer versão em `gradle/libs.versions.toml`, regenere o arquivo e leia o diff antes de
commitar (uma linha nova que você não esperava é exatamente o que a conferência existe para mostrar):

```bash
./gradlew --no-configuration-cache --write-verification-metadata sha256 \
  spotlessCheck :core:test :app:testDebugUnitTest :app:lintDebug \
  :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest
```

Com o cache do Gradle já aquecido, alguns arquivos de metadados não são baixados de novo e ficam de
fora da lista. Para um arquivo completo, rode o comando com `GRADLE_USER_HOME` apontando para uma
pasta vazia. Não use `--dependency-verification=off`.

A legibilidade também é testada: cada tela é desenhada nos dois temas e o contraste de cada texto
é medido na imagem, contra o fundo que ele tem atrás. Outro teste amplia a fonte do sistema para
200% e confere que nenhum rótulo curto é cortado.

Se a geometria do selo mudar em `ui/brand/`, mude também `scripts/generate_brand_assets.py` e
rode-o de novo: é ele que gera o ícone, a tela de abertura e as imagens do README.

### Gerar a versão de release

O APK de release é assinado com uma chave que **não fica no repositório**. Crie um arquivo
`keystore.properties` na raiz (ele é ignorado pelo Git):

```properties
storeFile=/caminho/para/sua-chave.jks
storePassword=...
keyAlias=...
keyPassword=...
```

```bash
./gradlew clean :app:assembleRelease --no-build-cache
```

O APK sai assinado com o esquema v3 do Android (confira com `apksigner verify -v --print-certs`).

O APK registra o commit de que foi gerado. Para comparar com o arquivo da página da release, gere
a partir da tag da versão, sem alterações pendentes. Mesmo assim o SHA-256 pode não bater: o R8, que
encolhe o código, alterna entre duas formas equivalentes de um método interno. Nesse caso, compare o
conteúdo dos dois arquivos com `unzip -v`: só `classes.dex` e `assets/dexopt/baseline.prof` podem
diferir.

> [!IMPORTANT]
> O Android só aceita atualizar um app assinado com a mesma chave. Sem ela, instalar uma versão nova
> exige desinstalar a antiga, o que apaga o cofre.

## Tecnologia

Somente versões estáveis, conferidas no Maven oficial em 29/11/2026.

| Peça | Versão |
| --- | --- |
| Kotlin | 2.4.21 |
| Android Gradle Plugin / Gradle | 9.5.3 / 9.9.3 |
| Jetpack Compose (BOM) / Material 3 | 2026.11.01 / 1.5.0 |
| Navigation 3 | 1.2.2 |
| DataStore | 1.3.0 |
| Haze (vidro fosco) | 2.1.0 |
| argon2kt / Bouncy Castle | 1.6.0 / 1.87 |
| zxcvbn4j | 1.9.0 |
| Robolectric | 4.18.1 |

## Licença

[MIT](LICENSE).

A lista de palavras do gerador (`core/src/main/resources/lexicon/`) foi escrita para o projeto e
segue a mesma licença.

Componentes de terceiros: Jetpack Compose, AndroidX, Kotlin e kotlinx (Apache 2.0); Bouncy Castle,
argon2kt e zxcvbn4j (MIT); Haze (Apache 2.0); dicionários em português do zxcvbn-ts (MIT, com palavras
comuns derivadas do OpenSubtitles via OPUS, ODC-BY); fontes Fraunces, Manrope e JetBrains Mono (SIL
OFL 1.1); Protocol Buffers, embutido no DataStore (BSD de 3 cláusulas). Os textos de todas as licenças
estão em [app/src/main/assets/licenses/](app/src/main/assets/licenses/) e vão dentro do APK.
