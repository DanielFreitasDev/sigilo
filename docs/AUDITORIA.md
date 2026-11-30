# Auditoria do Sigilo

Auditoria completa do projeto, pedida pelo dono em 29/11/2026: conferir tudo o que já foi pedido,
auditar a segurança como num teste de invasão, corrigir e publicar uma versão nova (a 1.2.0).

Os termos técnicos são explicados na primeira vez em que aparecem. Os identificadores entre
parênteses (`COF-01`, `SUI-01`...) são os dos achados, listados na seção 2.

## Resumo

| | |
| --- | --- |
| Pedidos do dono levantados | 45, em 3 sessões |
| Pedidos confirmados na prática | 45 de 45 |
| Pedidos que precisaram de correção ou de teste novo | 17 (P02, P04, P08, P10 a P14, P16 a P18, P26 a P29, P34 e P35) |
| Achados, ao todo | 1 crítico, 2 altos, 16 médios, 59 baixos e 33 informativos |
| Achados corrigidos nesta versão | 1 crítico, 2 altos, 16 médios, 42 baixos e 2 informativos. Deles, 1 alto, 6 médios e 18 baixos foram defeitos e lacunas que as revisões independentes acharam nas próprias correções, antes de publicar |
| Achados aceitos ou à espera do dono | 17 baixos e 31 informativos (seções 2.4 e 4) |
| Testes automatizados | de 297 para 562 (147 no núcleo, 415 no app), mais 8 em Android emulado |
| Versão publicada | [1.2.0](https://github.com/DanielFreitasDev/sigilo/releases/tag/v1.2.0), publicada em 30/11/2026 |

O achado crítico: a senha mestra digitada para abrir o cofre continuava no histórico de "desfazer"
do campo, e um Ctrl+Z num teclado físico a devolvia com o Sigilo trancado (`SUI-01`). Foi
reproduzido num Android emulado na versão 1.1.0 e conferido como corrigido na 1.2.0.

## Como ler

| Marca | Significado |
| --- | --- |
| `[x]` | Verificado na prática: há teste automatizado, execução do app ou comando com saída que comprova. |
| `[~]` | Parcial: parte comprovada, parte pendente (o texto diz qual). |
| `[ ]` | Pendente: depende do dono (seção 4). |

Severidade dos achados: **Crítica** (expõe senhas ou a senha mestra, ou abre o cofre sem ela, em
cenário realista), **Alta** (enfraquece muito uma proteção central ou causa perda de dados),
**Média** (exige pré-condição forte ou reduz uma defesa secundária), **Baixa** (endurecimento),
**Info** (observação sem risco).

Quem é o atacante, em cada achado:

| Código | Atacante |
| --- | --- |
| A1 | Pessoa com o celular na mão (aparelho destrancado; Sigilo trancado ou aberto) |
| A2 | App malicioso no mesmo aparelho, sem root |
| A3 | Alguém com uma cópia do arquivo do cofre ou de um backup |
| A4 | Root ou imagem forense do aparelho |
| A5 | Cadeia de suprimentos (dependência, plugin, CI ou APK adulterado) |
| A6 | Alguém que entrega um arquivo de backup fabricado |
| A7 | Observador (tela, capturas, apps recentes, teclado, leitores de tela) |

## Backup antes de começar

Nenhum cofre real existe nesta máquina: o cofre do dono vive no celular, que não estava conectado
(`adb devices` vazio). O que havia de valor foi copiado, antes de qualquer outra ação, para
`~/backups/sigilo/2026-11-29-pre-auditoria/` (pasta só do usuário, permissão `700`):

| Item | Por que importa | Conferência |
| --- | --- | --- |
| `~/.config/sigilo/` (chave de assinatura e `keystore.properties`) | Sem a chave, nenhuma atualização instala por cima do app; seria preciso desinstalar, o que apaga o cofre. | SHA-256 da cópia igual ao do original |
| `keystore.properties` da raiz do projeto | Cópia usada pelo build | Idêntico ao de `~/.config/sigilo/` (`cmp`) |
| Repositório inteiro (`git bundle --all`, commit `5f60611`) | Volta ao estado de antes da auditoria | Bundle criado sem erro |
| Emulador `sigilo_api36` (3,1 GB) | Contém o cofre de teste das validações anteriores | Cópia completa da pasta do AVD |
| `vault-1.0.0.sgl` | Arquivo de compatibilidade gravado pela 1.0.0 | Cópia do arquivo versionado |

Os testes desta auditoria usaram só senhas inventadas e dois emuladores novos (`sigilo_auditoria` e
`sigilo_verificador`). O emulador antigo e a chave de assinatura não foram tocados, a não ser para
assinar o APK da release, que é o uso dela.

## Fontes dos pedidos

O projeto nasceu em 29/11/2026. Todo o histórico cabe em três sessões do Claude Code, encontradas
varrendo todas as pastas de `~/.claude/projects/` (17 transcrições de 5 pastas) e o
`~/.claude/history.jsonl`. Só mensagens digitadas pelo dono contam, inclusive as enviadas enquanto o
agente trabalhava (fila de mensagens). Horários locais (UTC−3).

| Sessão | Quando | Onde foi aberta | Assunto |
| --- | --- | --- | --- |
| S1 (`5dca25ea`) | 29/11, 12:10–14:56 | `projetos/mobile` | Criação do app, repositório e release 1.0.0 |
| S2 (`5a3c1f7c`) | 29/11, 15:09–19:28 | `projetos/mobile/sigilo` | Revisão, redesenho, identidade, backup e release 1.1.0 |
| S3 (`eb84b814`) | 29/11, 19:52 em diante | `projetos/mobile/sigilo` | Esta auditoria |

Outras fontes conferidas: os 42 commits anteriores, as tags `v1.0.0` e `v1.1.0`, as duas releases,
issues e pull requests no GitHub (nenhum), `AGENTS.md`, `LEARNING.md` e `docs/learning/`,
`README.md`, `CHANGELOG.md`, `docs/SEGURANCA.md` e marcações `TODO` no código (nenhuma). Uma
mensagem sobre backup foi enviada por engano a uma sessão de outro projeto e reenviada à S2 vinte
segundos depois; conta uma vez. As sessões de outros projetos não trazem pedidos sobre o Sigilo.

### Pedidos que mudaram (vale o mais recente)

| Assunto | Antes | Depois | Vale |
| --- | --- | --- | --- |
| Cores | S1: visual bonito, com efeitos | S2: o resultado da 1.0.0 foi rejeitado ("carnaval de cores"); pediu identidade sóbria | S2: uma cor de marca |
| Nuvem | S1: nuvem só "se for seguro"; senão, só no celular | S2: backup e troca de aparelho | Sem nuvem no app; backup cifrado em arquivo, que o dono guarda onde quiser |
| `sudo` | S1, 12:23: "se precisar do sudo, me diga que eu executo" | S1, 12:27: o usuário passou a ter `sudo` sem senha | Uso liberado |

## 1. Pedidos

Coluna "Evidência": classes de teste em `core/src/test` e `app/src/test` (rodam em
`./gradlew :core:test :app:testDebugUnitTest`) e etapas da validação no emulador (seção 5).
"Ação" diz o que esta auditoria fez; "nenhuma" significa que o pedido já estava atendido e testado.

### S1 — criação do app (29/11, 12:10)

| ID | Pedido | Critério de aceite | Status | Evidência | Ação |
| --- | --- | --- | --- | --- | --- |
| P01 | App Android nativo, em Kotlin, que gerencie as senhas como um cofre | O APK instala num Android 12+ e os fluxos de cofre funcionam | `[x]` | `:app:assembleRelease` gera o APK; `SigiloAppTest` percorre o app pela interface; emulador, etapas A1 a A6 | nenhuma |
| P02 | Só tecnologia moderna e estável: nada alfa, beta ou RC | Nenhuma versão instável no catálogo nem nas dependências resolvidas; versões na última estável | `[x]` | `StableDependenciesTest` (7 testes, com controle negativo); as 27 versões do catálogo conferidas contra o Google Maven e o Maven Central em 29/11: todas na última estável; 0 alfa, beta ou RC entre 187 dependências do app e 241 de teste | teste novo; actions do CI atualizadas para a última estável |
| P03 | Visual muito bonito, moderno e elegante, com efeitos visuais | Identidade própria, efeitos presentes, nenhuma tela com defeito visível | `[x]` | selo e guilhochê (`GuillocheTest`, 28 testes), barras de vidro (Haze); telas capturadas no emulador nos dois temas (seção 5). O julgamento estético final é do dono | nenhuma |
| P04 | Tema claro e tema escuro | Os dois temas existem, são escolhidos nos Ajustes e todas as telas ficam legíveis em ambos | `[x]` | `LegibilityDarkTest` e `LegibilityLightTest` (26 telas e estados cada); `SettingsUiTest` (escolha do tema); emulador | 7 telas e estados a mais na medição |
| P05 | Cadastrar um item: de onde é a senha e a senha atual | Item criado pela interface aparece na lista e fica gravado | `[x]` | `SigiloAppTest` ("cadastra um item..."); `VaultRepositoryTest`; emulador A2 | nenhuma |
| P06 | Histórico de senhas de cada item | A senha trocada vai para o histórico com o período em que valeu | `[x]` | `VaultEntryTest`; `SigiloAppTest`; `EntryManagementUiTest`; emulador A3 | nenhuma |
| P07 | Vários itens | Vários itens convivem, com busca | `[x]` | `VaultRepositoryTest`; `LegibilityScreens` ("cofre com itens"); emulador A2 (3 itens) | nenhuma |
| P08 | Ao trocar a senha, o app sugere uma, com a dificuldade que eu escolher | Quatro níveis selecionáveis na troca e no cadastro; a sugestão escolhida é a senha gravada | `[x]` | `SuggestionDifficultyUiTest` (4); `PasswordGeneratorTest`; emulador A4 | **faltava teste de tela**: escrito |
| P09 | Posso digitar a minha própria senha | A senha digitada é aceita e gravada | `[x]` | `SigiloAppTest`; `PasswordChangeFlowUiTest` | nenhuma |
| P10 | Senha a partir de uma palavra minha, com trocadilhos ("a" vira "@", "i" vira "!") | A palavra continua reconhecível, com trocas, mais um trecho aleatório | `[x]` | `PasswordGeneratorTest` (inclui os exemplos da documentação); `GeneratorSwitchesUiTest`; emulador A4 | **exemplos do README e do código eram inalcançáveis**: corrigidos, com teste |
| P11 | Números, especiais e maiúsculas só se eu quiser | Cada opção desligada some do resultado, nos dois modos | `[x]` | `GeneratorSwitchesUiTest` (14); `PasswordGeneratorTest`; fuzzing do gerador (116 mil execuções, nenhuma violação) | **faltava teste de tela**: escrito |
| P12 | Mostrar a força da senha | Nota visível e coerente no cadastro, na troca e no detalhe | `[x]` | `StrengthEstimatorTest`; `StrengthDisplayUiTest` (9); emulador A5 | **faltava teste de tela**: escrito |
| P13 | Mostrar quanto tempo levaria para quebrar | Tempo estimado visível, mudando com a senha | `[x]` | `CrackTimeTest`; `StrengthDisplayUiTest`; emulador A5 | idem |
| P14 | O sistema do trabalho exige troca a cada dois meses e nunca aceita senha repetida; para trocar é preciso a atual | A tela de troca mostra a senha atual; senha igual à atual não salva; senha do histórico gera aviso; validade em dias com alerta de vencimento | `[x]` | `PasswordChangeFlowUiTest` (8): senha atual oculta, mostrar, copiar, igual à atual, "Salvar mesmo assim", validade a 5, 7 e 8 dias; `VaultEntryTest`; emulador A3 | **faltavam testes de tela**: escritos. Reusar uma senha do histórico avisa e pede confirmação, mas não é impedido: o app registra o que o sistema aceitou (decisão D9) |
| P15 | Muito seguro: senhas invioláveis | Auditoria sem achado crítico ou alto em aberto | `[x]` | seção 2: 1 crítico e 2 altos achados, os três corrigidos e com teste | veja a seção 2 |
| P16 | Sem nuvem, a não ser que fosse seguro | O app não tem permissão de rede | `[x]` | `ManifestPermissionsTest` (7); passo do CI que lê as permissões do APK de release; emulador B6 (`dumpsys package`) | **nada impedia a volta da permissão `INTERNET`**: teste e passo de CI novos |
| P17 | Entrar com senha | Senha mestra abre; senha errada não abre e é freada | `[x]` | `SigiloAppTest`; `UnlockLockoutTest` (7); emulador A6 e B3 | freio reforçado (`AUT-02`) |
| P18 | Ou entrar com a biometria, à minha escolha | Ativar e desativar nos Ajustes; a digital abre; a senha continua valendo | `[x]` | `SettingsUiTest` (12); `KeystoreBiometricUnlockTest` (em JVM e em Android emulado); emulador A6 e U3 | **o interruptor nunca era acionado por teste**: testes novos; ativar passa a pedir a senha mestra (`AUT-01`) |
| P19 | Altamente testado e validado | Suíte completa verde; fluxos conferidos num Android | `[x]` | 562 testes automatizados, 8 instrumentados e duas rodadas no emulador (seção 5) | 297 → 562 testes |
| P20 | Pesquisar e escolher um nome; criar a pasta | O app tem nome e pasta próprios | `[x]` | "Sigilo", do latim *sigillum* (README, seção "Identidade"); `projetos/mobile/sigilo` | nenhuma. A pesquisa do nome não ficou registrada no repositório |
| P21 | Repositório no meu GitHub, tudo no `main` | Repositório existe e o `main` local é igual ao remoto | `[x]` | `gh repo view DanielFreitasDev/sigilo`; `git rev-parse main origin/main` | nenhuma |
| P22 | Release com o APK | Cada versão tem release com o APK e o SHA-256 | `[x]` | releases `v1.0.0`, `v1.1.0` e `v1.2.0`; SHA-256 dos ativos conferido contra o `.sha256` e contra o que o GitHub informa | release 1.2.0 |
| P23 | Seguir o `CLAUDE.md` geral | Commits, contexto e comunicação conforme os guias | `[x]` | os 42 commits anteriores e os desta auditoria seguem o guia (tipo em inglês, assunto em português no presente, até 72 caracteres); `AGENTS.md`, `CLAUDE.md` e `LEARNING.md` coerentes (35 links do índice resolvem) | nenhuma |
| P24 | Repositório moderno e bonito, com imagens; licença permissiva; público | Público, licença MIT, README com imagens que carregam | `[x]` | `gh repo view`: `PUBLIC`, MIT; 8 capturas e as imagens da identidade versionadas | nenhuma |

### S2 — revisão, redesenho e backup (29/11, 15:09)

| ID | Pedido | Critério de aceite | Status | Evidência | Ação |
| --- | --- | --- | --- | --- | --- |
| P25 | Analisar o projeto a fundo e testar cada coisa | Cada área revista e exercitada | `[x]` | esta auditoria (seções 2 e 5) | — |
| P26 | Corrigir a letra preta no tema escuro | Nenhum texto escuro sobre fundo escuro, e um teste que pegaria a volta do defeito | `[x]` | `LegibilityDarkTest`; `LegibilityNegativeControlTest` (texto preto sobre o fundo escuro FAZ a medição falhar) | **a prova de que o medidor pega o defeito era manual**: controle negativo automatizado |
| P27 | Texto legível no claro e no escuro; nenhuma cor atrapalhando a outra | Contraste de 4,5:1 nos pares declarados e 3:1 medido nos pixels de cada tela | `[x]` | `ThemeContrastTest` (83 pares por tema); `Legibility*Test`; `LargeFontUiTest`; emulador F2 | 6 pares usados e não declarados entraram na lista |
| P28 | Sem "carnaval de cores"; cores com sentido | Uma cor de marca; âmbar só para atenção; vermelho só para perigo | `[x]` | `ThemeContrastTest` (5 testes de matizes); `docs/learning/decision-uma-cor-de-marca.md` | teste novo que conta os matizes |
| P29 | Testar de verdade cada parte do visual | Cada tela olhada nos dois temas e com fonte ampliada | `[x]` | emulador F2: cerca de 35 capturas a 100% nos dois temas, todas as telas e diálogos, sem texto ilegível, cortado ou sobreposto, e com uma só cor de marca; a 200%, as telas nos dois temas, sem texto ilegível (restam os ajustes `EFL-03` a `EFL-05`, seção 4) | cor de fundo da tela de abertura corrigida (tinha ficado da paleta antiga) |
| P30 | Conferir se tudo da S1 foi feito e corrigir o que faltar | Cada pedido da S1 com status | `[x]` | tabela acima | — |
| P31 | Entregar commitado, no `main`, com APK e release novos | Release 1.1.0 publicada | `[x]` | release `v1.1.0`; tag no commit `5f60611`, que é o gravado no APK | nenhuma |
| P32 | Foco em UX e UI, com identidade própria | Identidade aplicada de forma consistente | `[x]` | o mesmo do P03 | nenhuma |
| P33 | Ícone novo e identidade no app, no APK e no README | O ícone do APK publicado é o novo | `[x]` | os 5 `ic_launcher_foreground.webp` do APK 1.1.0 têm o SHA-256 dos arquivos do repositório; README com o selo | nenhuma |
| P34 | Backup seguro e recuperação | Backup cifrado, conferido depois de gravar, e restauração que devolve itens e histórico | `[x]` | `BackupManagerTest` (22); `BackupProviderFailuresTest` (15); `BackupUiTest` (24); `VaultRepositoryTest`; emulador F3 e F4: a cópia manual começa com `SGLV`; o automático ficou "Em dia" e foi regravado em menos de 1 s depois de uma mudança; a restauração devolveu os 4 itens e o histórico | **o backup podia parar em silêncio ou contar sem ter gravado** (`BKP-01` a `BKP-06`): corrigido |
| P35 | Forma fácil de transferir para outro telefone | Enviar o arquivo e abri-lo com o Sigilo no aparelho novo | `[x]` | `BackupTransferUiTest` (7); `MainActivityIntentTest` (10); `OnboardingIncomingFileTest` (5); emulador F4: o arquivo recebido abre a tela de restaurar já escolhido; com cofre existente é recusado e o `vault.sgl` fica com o mesmo hash | **a entrada por "abrir com" e os botões não tinham teste**: escritos. **Tocar no arquivo no gerenciador não oferecia o Sigilo** (`EFL-01`): corrigido |
| P36 | Se possível, um aviso antes de formatar o aparelho | O dono é avisado de que precisa do backup | `[x]` | o Android não avisa nenhum app antes de uma formatação; o app avisa na tela inicial quando nunca houve backup, quando há alterações fora dele e quando o automático falhou (`BackupUiTest`; emulador F3) | nenhuma |
| P37 | Bateria de testes; muita segurança | Suíte ampla e auditoria | `[x]` | o mesmo do P15 e do P19 | — |

### S3 — esta auditoria (29/11, 19:52)

| ID | Pedido | Critério de aceite | Status | Evidência | Ação |
| --- | --- | --- | --- | --- | --- |
| P38 | Backup de qualquer dado real antes de tudo; nunca usar dados reais em testes | Cópias conferidas; testes só com dados inventados | `[x]` | seção "Backup antes de começar" | — |
| P39 | `docs/AUDITORIA.md` com o checklist | Este documento | `[x]` | — | — |
| P40 | Validar na prática; todo pedido sem teste ganha um | Cada pedido com teste automatizado ou execução | `[x]` | colunas "Evidência" e "Ação" acima; 17 pedidos ganharam teste novo, correção ou os dois | — |
| P41 | Auditoria de segurança completa | Cada área do pedido coberta, com ferramentas e achados registrados | `[x]` | seção 2 | — |
| P42 | Corrigir tudo com teste, pela causa raiz, sem enfraquecer testes | Cada correção com teste que falha sem ela; nenhum teste antigo afrouxado | `[x]` | seção 2.3; o revisor independente desfez cada correção e viu o teste falhar em 16 de 17 commits (o 17º não tem como ser testado fora de um Android) | — |
| P43 | Publicar: commits pequenos, CHANGELOG, SemVer, push, tag, release, CI verde | Release 1.2.0 com os ativos certos e CI verde | `[x]` | 72 commits (`git log 5f60611..v1.2.0`), cada um com o porquê na mensagem; `CHANGELOG.md` e versão 1.2.0 (`versionCode` 3); pull request nº 2 com o CI verde (execução 46397264648); `main` avançado por fast-forward até `6f24e9e`, com o CI verde de novo (execução 46398613775, os dois jobs); tag `v1.2.0` nesse commit; release com `sigilo-1.2.0.apk` e `sigilo-1.2.0.apk.sha256`. O APK baixado da release é idêntico, byte a byte, ao que foi testado no emulador (SHA-256 `0a76722a…1788`, o mesmo que o GitHub informa). Os commits de registro posteriores à tag levaram o `main` a `0b5caf0`: ali a primeira execução do CI (46400459332) falhou ao baixar uma dependência, porque o Maven Central respondeu 429 (pedidos demais) ao executor do GitHub, e a repetição passou nos dois jobs | — |
| P44 | Manter a compatibilidade com cofres existentes | Cofres da 1.0.0 e da 1.1.0 abrem; a 1.2.0 instala por cima da 1.1.0 | `[x]` | o formato do arquivo não mudou (versão 1); `VaultCompatibilityTest` (cofre gravado pela 1.0.0); fuzzing com toda inversão de bit desse arquivo; "cofre criado com senha mestra de dez caracteres continua abrindo" (`SigiloAppTest`); emulador U1 a U3: a 1.2.0 instalou por cima da 1.1.0 publicada com "Success"; `vault.sgl` e `vault.bak` idênticos byte a byte antes e depois; cofre aberto pela digital e pela senha mestra, com os 3 itens e o histórico | — |
| P45 | Sem `push --force`, sem reescrever histórico, sem apagar dados, sem commitar segredos | Histórico publicado intacto e sem segredos | `[x]` | o `main` só avançou (fast-forward); gitleaks e trufflehog sem achados em todo o histórico; as senhas da chave de assinatura não aparecem no histórico nem nos APKs (busca feita sem exibi-las) | — |

## 2. Auditoria de segurança

### 2.1 Método

Treze frentes independentes na primeira rodada, cada uma com um agente próprio e um relatório com
evidência; depois um revisor que não escreveu nenhuma correção; depois duas rodadas num Android
emulado. Nenhum agente rodou no modelo Fable (regra do dono): revisão de código em Opus, ferramentas
e emulador em Sonnet.

| Frente | O que cobriu |
| --- | --- |
| Criptografia | Algoritmos e modos, cifra autenticada, nonce (o número usado uma vez por mensagem), derivação de chave e parâmetros, aleatoriedade, oráculos, formato do arquivo |
| Cofre e gravação | Gravação atômica, queda em cada ponto, cópia interna, conteúdo decifrado hostil, memória |
| Plataforma Android | Manifesto mesclado, componentes exportados, intents, bloqueio de captura em cada janela, área de transferência, logs, teclado, APK publicado |
| Autenticação e bloqueio | Keystore e biometria, força bruta e freio, política da senha mestra, bloqueio automático, o que sobra depois de trancar |
| Backup e restauração | Arquivo recebido, limite de leitura, restauração, backup automático e cópia manual, compartilhamento |
| Segredos na interface | Onde cada segredo vive e quando é limpo, campos de senha, gerador (viés, entropia), medidor de força |
| Cadeia de suprimentos | CVEs, versões, wrapper do Gradle, repositórios, CI, artefatos publicados, biblioteca nativa |
| Segredos no histórico | Todo o histórico do git, objetos inalcançáveis, APKs, imagens, configurações do GitHub |
| Análise estática | Ferramentas automáticas com triagem de cada alerta |
| Fuzzing | Parser do arquivo, arquivo adulterado, conteúdo hostil, senha, gerador, medidor |
| Emulador | Fluxos e proteções exercitados num Android 16 emulado |

Ferramentas e referências:

| Ferramenta | Versão | Resultado |
| --- | --- | --- |
| Semgrep (`p/kotlin`, `p/java`, `p/security-audit`, `p/secrets`, `p/owasp-top-ten`, `p/mobsfscan`) | 1.187.0 | 14 alertas; 1 grupo real (actions do CI por tag) |
| mobsfscan | 1.2.0 | 15 ocorrências; 1 avaliada (`SAS-01`) e descartada |
| detekt | 1.23.8 | 495 alertas, todos de estilo; 0 de segurança |
| Android Lint, com todas as checagens ligadas | AGP 9.5.3 | 17 avisos, 0 de segurança |
| MobSF (análise estática do APK 1.1.0) | 4.6.9 | 2 informativos |
| CodeQL (`java-security-extended`, 54 arquivos Kotlin) | 2.27.6 | 0 resultados |
| gitleaks e trufflehog (42 commits publicados e 33 inalcançáveis locais) | 8.30.1 e 3.100.1 | 0 achados |
| gitleaks e trufflehog nos commits desta auditoria, antes de publicar | idem | 3 alertas do gitleaks, os três senhas inventadas em testes (`SecretFieldTest`, `UnlockLockoutTest`); 0 do trufflehog |
| osv-scanner e trivy (187 dependências do app, 241 de teste) | 2.7.1 e 0.76.2 | 0 CVEs |
| `apksigner`, `aapt2`, `zipalign` | build-tools 37.0.0 | certificado igual nas três versões; só as duas permissões; alinhamento de 16 KB |
| Fuzzer de mutação próprio, com semente fixa | — | cerca de 79 milhões de execuções; nenhum arquivo adulterado aceito |

Referências consultadas: RFC 9106 (Argon2), NIST SP 800-38D (GCM) e SP 800-63B-4 (senhas), OWASP
MASVS v2, OWASP Password Storage Cheat Sheet, documentação do Android (StrandHogg, Keystore,
BiometricPrompt), do Gradle (verificação de dependências) e das bibliotecas usadas.

Sanitizadores de memória (ASan e afins) não se aplicam: o projeto não tem código nativo próprio. A
única biblioteca nativa é a implementação de referência do Argon2 (pacote `argon2kt`), cujos
binários no APK têm o mesmo hash dos publicados no Maven Central.

### 2.2 Achados corrigidos

Cada linha traz o teste de regressão que falha sem a correção. Os commits estão no `git log` da
versão 1.2.0, com a explicação de cada um.

| ID | Sev. | Atacante | O que era | Correção | Teste de regressão |
| --- | --- | --- | --- | --- | --- |
| SUI-01 | **Crítica** | A1 | O campo de senha guardava no histórico de "desfazer" a senha mestra já usada; com o Sigilo trancado, Ctrl+Z num teclado físico a devolvia ao campo, pronta para revelar ou reenviar. O mesmo na criação do cofre, na restauração e na troca de senha mestra | Campos de senha descartam o histórico a cada edição; toda limpeza apaga texto e histórico (`wipe()`) | `SecretFieldUndoTest` (11); reproduzido e conferido no emulador (seção 5) |
| COF-01 | **Alta** | nenhum (queda do app) | Ao recuperar um arquivo principal danificado, a cópia interna era apagada antes de o principal ser trocado; uma queda nesse instante perdia o cofre inteiro | Modo de gravação próprio para a recuperação, que não toca na cópia | `VaultRepositoryTest`: "morte do processo durante a recuperacao pela copia nao perde o cofre" e mais 4 |
| REV-01 | **Alta** | nenhum (erro de disco) | Regressão introduzida pela correção de `COF-04` e achada na revisão: uma cópia interna ilegível impedia de abrir um principal íntegro | A arrumação da cópia virou opcional de verdade | "copia de seguranca que nao se deixa ler nao impede de abrir o principal integro" |
| AUT-01 | Média | A1, com o cofre aberto e o PIN do aparelho | Ativar a biometria não pedia a senha mestra: dava para cadastrar outra digital e passar a abrir o cofre | Senha mestra exigida, com o freio de tentativas | `SettingsUiTest` (8 testes novos) |
| COF-02 | Média | A6 | A restauração aceitava conteúdo que o app nunca grava (item sem identificador, sem nome, sem senha, validade fora da faixa) | Conteúdo de fora é conferido e recusado inteiro; a conta da validade ganhou limites | "backup fabricado com item fora do que o app grava e recusado inteiro"; `VaultEntryTest` |
| COF-03 | Média | A6 | Um item com identificador igual à chave de uma parte fixa da lista derrubava a tela inicial a cada abertura, sem saída no app | Chaves dos itens com prefixo próprio | `ForgedVaultUiTest` (2) |
| BKP-01 | Média | A2 ou provedor com defeito | Um erro inesperado do app dono do destino encerrava o backup automático em silêncio | Qualquer erro vira falha registrada e avisada; o laço não morre | `BackupProviderFailuresTest` |
| BKP-02 | Média | provedor travado | Depois do limite de 90 s, outras chamadas ao mesmo provedor ficavam sem limite e prendiam a fila | Toda chamada ao provedor tem limite | idem |
| PLA-01, SUI-03 | Média | A7, A4 | O teclado podia aprender o que era digitado nos campos que não são de senha, inclusive a palavra do gerador | Marca "sem aprendizado personalizado" em todo campo | `PrivateKeyboardTest` (4, com controle); emulador F6: a marca está ligada em todos os campos, inclusive os dois de diálogos, e desligada num campo de outro app |
| SUI-02, AUT-05 | Média | A3 | Senha mestra aceita com 10 caracteres, pouco para um arquivo que pode ser atacado fora do aparelho | 15 caracteres para senhas novas (NIST SP 800-63B-4), mantida a nota "Forte" | `SigiloAppTest` e `MasterPasswordUiTest` (3 testes novos) |
| EMU-01 | Média | A1, A7 | Na volta ao app depois do prazo, a lista do cofre continuava ao alcance dos leitores de tela por segundos, e a tela antiga saía esmaecendo | Conteúdo coberto do instante em que o app sai da frente até a decisão; ao trancar, some no primeiro quadro | `ConcealOnBackgroundTest` (3); `AutoLockerTest` (4 novos); emulador U5: em 3 voltas depois de 75 s nada do cofre aparece e não há travamento; voltando em 20 s o cofre continua aberto |
| AUD-01 | Baixa | A2 com serviço de preenchimento automático | A senha oculta continuava em claro numa segunda propriedade da tela, a que o Compose repassa ao preenchimento automático. Achado pelo teste escrito para `SUI-04` | As duas propriedades levam só bolinhas | `SecretFieldTest` (3) |
| REV-04, AUT-07 | Baixa | A1, com o cofre aberto | Liberar capturas de tela e escolher o destino do backup automático não pediam a senha mestra | Os dois passam pelo mesmo diálogo da biometria | `SettingsUiTest`; `BackupUiTest` (2 testes novos) |
| AUT-02 | Baixa | A1 | A espera por tentativas era conferida numa cópia das preferências que demora um instante para ser lida ao abrir o app; a troca de senha mestra nem a consultava | A recusa acontece na mesma gravação que conta a tentativa | `UnlockLockoutTest` (7); `SettingsRepositoryTest` (2 novos) |
| COF-04 | Baixa | quem sabe a senha antiga | Uma cópia interna de outra senha (sobra de uma queda na 1.0.0) podia sobrescrever o principal | A cópia que não é deste cofre é substituída ao abrir | `VaultRepositoryTest` (3 testes) |
| COF-05, REV-02 | Baixa | A1 | Um pedido de trancar que chegasse durante a abertura se perdia | Pedidos de trancar contados desde o começo da tentativa | `VaultRepositoryTest` (4 testes); `UnlockLockoutTest` |
| CRI-02 | Baixa | A3, A6 | A restauração adotava para sempre o sal, o custo de derivação e a chave do arquivo de fora | O cofre restaurado nasce com cabeçalho e chave próprios | "restaurar gera sal e chave novos e usa o custo de derivacao deste aparelho" |
| CRI-03, COF-06 | Baixa | A4 | O conteúdo em claro ficava na memória depois de cifrado ou lido | Bytes zerados logo depois do uso | `VaultContentCodecTest` (4 testes) |
| BKP-03 | Baixa | — | Erro no meio da releitura contava como backup conferido | Só a recusa ao abrir para leitura vale sem conferência | `BackupProviderFailuresTest` |
| BKP-04, REV-05 | Baixa | — | Destino apagado por fora continuava "em dia" | O destino é relido ao abrir o app; só é regravado se sumiu ou mudou | idem (5 testes) |
| BKP-06 | Baixa | — | A cópia manual que falhava apagava o arquivo escolhido, mesmo sendo um backup antigo | Só apaga o que a própria exportação criou vazio ou estragou | idem (3 testes) |
| BKP-08 | Baixa | A2, A6 | Um arquivo recebido no meio da criação do cofre levava a senha já digitada para o campo da senha do backup | Receber um arquivo limpa as senhas digitadas; o erro aparece em qualquer passo | `OnboardingIncomingFileTest` (5) |
| PLA-02, REV-06 | Baixa | A2 com acessibilidade | Senha revelada ia para a árvore de acessibilidade como texto comum | Marcada como dado sensível, no item e no campo | `PasswordTextTest`; `SecretFieldTest` |
| PLA-03, AUT-04 | Baixa | A1, A7 | Com as capturas liberadas, a lista de recentes mostrava o cofre | Prévia sempre escondida no Android 13+ | emulador U7: a imagem que o sistema guarda do app ao sair de cena é um cinza liso (não há como testar fora de um Android) |
| PLA-04, SUP-08, SAS-03 | Baixa | A5 | APK só com assinatura v2, sem possibilidade de trocar a chave | Assinatura v3 | `apksigner verify` (v3, mesmo certificado); emulador U2: instalou por cima da 1.1.0, assinada com v2 |
| AUT-06 | Baixa | A1 | O pedido de biometria dispensava confirmação: rosto de classe forte abriria só de olhar | Confirmação exigida | `KeystoreBiometricUnlockTest` |
| SUI-04 | Baixa | — | A máscara de acessibilidade do campo de senha não tinha teste | Teste que varre a árvore inteira (e achou o `AUD-01`) | `SecretFieldTest` |
| SUI-05 | Baixa | A4 | A senha passava por uma `String` antes de virar vetor, e os campos das telas de item não eram limpos | Leitura direta para vetor; limpeza ao sair da tela | `SecretFieldUndoTest` |
| SUI-06 | Baixa | A7 | Senha revelada ficava à mostra sem prazo | Oculta sozinha em 30 s | `PasswordTextTest` (2 testes) |
| FUZ-01 | Baixa | — | Metade de um emoji numa senha de item era gravada como "?" | Texto acertado ao entrar no cofre | `VaultRepositoryTest`; `VaultEntryTest`; regressão do fuzzing |
| FUZ-02 | Baixa | A6 | Um backup de 16 MiB cheio de lixo esgotava a memória | Leitura sem montar a árvore do JSON | `VaultContentCodecTest` (com medição de memória) |
| EFL-01 | Média | — | Tocar num arquivo de backup no gerenciador de arquivos não oferecia o Sigilo: o Android dá à extensão `.sgl` um tipo próprio, e o app só aceitava "dados binários". Achado na rodada final do emulador | O filtro aceita os dois tipos | `MainActivityIntentTest` (2 testes novos); conferido no emulador com o tipo que o MediaStore informa |
| EFL-02 | Baixa | — | Com a fonte em 200% e o teclado aberto, os botões do diálogo da senha mestra ficavam atrás do teclado | O diálogo desconta o teclado e as barras do sistema; o texto e o campo rolam no espaço que sobra | `SettingsUiTest` ("com o teclado aberto e a fonte ampliada os botoes do dialogo ficam acima do teclado"); emulador: a 200%, com o teclado aberto, os dois botões ficam inteiros acima dele, e a captura de tela no release continua preta |
| R2-01 | Média | A1, A7 | Achado na segunda revisão: a cobertura do cofre com o app fora da frente (`EMU-01`) não alcançava diálogos nem folhas, que são janelas à parte. Ficavam de fora as quatro senhas sugeridas, o diálogo de apagar e o da senha mestra, que mostra a senha em claro se o dono tocou no olho | Diálogos e folhas passam por componentes próprios, que deixam de existir enquanto o cofre está coberto | `ConcealOnBackgroundTest` (3 testes novos); `OwnWindowsTest` (2), que barra o uso direto dos componentes do Material |
| R2-02 | Média | — | Regressão da correção `BKP-04`, achada na segunda revisão: com a permissão sobre o destino perdida, o backup automático continuava "em dia", sem regravar nem avisar | Permissão perdida leva à regravação, que refaz o backup ou falha e avisa | `BackupProviderFailuresTest` (2 testes novos) |
| R2-03 | Média | — | A correção de `COF-05` na tela de desbloqueio não tinha teste: desfazê-la não derrubava nenhum | Testes que seguram a gravação da tentativa e o pedido de digital e trancam no meio | `UnlockLockoutTest` (2 testes novos) |
| R2-04 | Baixa | — | Na troca de senha, o texto copiado era o digitado, e o gravado podia ser outro (metade de um emoji) | A tela copia a senha que o repositório devolve depois de gravar | `PasswordChangeFlowUiTest` |
| R2-05 | Baixa | A4 ou falha de disco | Com a cópia interna ilegível, senha errada virava "erro de armazenamento", que zerava a contagem de tentativas | O repositório responde "senha incorreta"; erro de leitura não zera a contagem | `VaultRepositoryTest`; `UnlockLockoutTest` |
| R2-06 | Baixa | A1 | Sair, voltar antes de o prazo ser lido e sair de novo descobria o conteúdo com o app fora da frente | A leitura só descobre o conteúdo se o app ainda estiver na frente | `AutoLockerTest` |
| R2-07 | Baixa | A4 | Nada obrigava o repositório a usar o caminho que zera os bytes em claro | O outro caminho virou privado: fora do codificador só existe o que zera | garantia do compilador; `VaultContentCodecTest` |
| R2-08 | Baixa | — | Testes que não provavam: o prazo de 30 s tinha teste só no componente isolado, e o esmaecer instantâneo ao trancar não tinha nenhum que falhasse sem ele | Testes de tela para o prazo nos três pontos de uso. O esmaecer continua sem teste que o prove, e o motivo ficou medido: as telas já descartam os dados ao trancar | `EntryManagementUiTest`; `PasswordChangeFlowUiTest`; `ConcealOnBackgroundTest` ("ao trancar com o detalhe aberto...") |
| R2-09 | Baixa | A1 | "Salvar uma cópia agora" e "Enviar para outro aparelho" entregavam o arquivo cifrado sem pedir a senha mestra, ao contrário do backup automático | As duas saídas pedem a senha mestra (D16) | `BackupUiTest` (2); `BackupTransferUiTest` (2) |
| R2-10 | Info | A7 | O olho dos campos de digitação não tinha o prazo de 30 s | Mesmo prazo das senhas guardadas | `SecretFieldTest` |
| R3-01 | Média | A1, A7 | Achado na terceira revisão: no quadro em que o cofre tranca, diálogos e folhas voltavam a existir (a cobertura já tinha saído e a tela do cofre ainda estava montada). As quatro senhas sugeridas e o diálogo da senha mestra reapareciam por um quadro | A tela do cofre que não é mais a tela atual conta como coberta | `ConcealOnBackgroundTest` (2 testes quadro a quadro) |
| R3-02 | Baixa | — | Efeito colateral da correção `R2-05`: com a senha certa e um erro de armazenamento depois da conferência, a tentativa ficava contada e a espera crescia até 30 min | A tentativa que termina em erro de leitura sai da contagem; as anteriores ficam | `UnlockLockoutTest` (2); `SettingsRepositoryTest` (2) |
| R3-03 | Baixa | — | A varredura que barra janelas abertas direto deixava passar o nome completo do pacote, o import com apelido e as dicas flutuantes | A varredura pega os três casos e confere os imports | `OwnWindowsTest` ("a varredura pega...") |
| R3-04 | Baixa | — | Efeito colateral da correção `R2-02`: um provedor que deixa gravar e não deixa ler tinha o backup regravado a cada abertura do app | Só regrava se a permissão guardada também sumiu | `BackupProviderFailuresTest` |
| R3-05 | Baixa | — | O aviso de "igual à senha atual" com metade de um emoji não tinha teste | Teste de tela | `PasswordChangeFlowUiTest` |
| R3-07 | Info | A4 | A senha digitada no diálogo da senha mestra continuava em memória se o cofre trancasse com ele aberto | Apagada quando as telas do cofre são desmontadas | `UnlockLockoutTest` ("o dialogo da senha mestra apaga...") |
| R4-01, R4-02 | Média | — | Achados na quarta revisão, efeitos colaterais da correção `R3-02`: o perdão valia também para uma tentativa que nem tinha sido contada (apagava um erro anterior verdadeiro), e, por gravar nas preferências, podia ele mesmo falhar com o armazenamento ruim e derrubar o app na tela de desbloqueio | Só a tentativa contada é perdoada; se o perdão falha, a tentativa fica contada e a tela mostra o erro | `UnlockLockoutTest` (2 testes novos) |
| R4-03 | Baixa | — | Perdoada a tentativa, a espera anterior, já cumprida, recomeçava | A contagem volta a ser a de antes da tentativa, sem espera a cumprir | `SettingsRepositoryTest` |
| R4-04 | Baixa | — | Um provedor que respondesse "sem permissão" para um arquivo apagado, sem o Android revogar a permissão, deixaria o backup "em dia" sem existir | A recusa só vale como passageira se o provedor ainda informa o nome do documento | `BackupProviderFailuresTest` |
| R4-05 | Baixa | — | A varredura de janelas ainda deixava passar a chamada só com a lambda, os diálogos do sistema de views e uma linha de código começada por asterisco | Fechadas | `OwnWindowsTest` ("a varredura pega cada jeito...") |
| R5-02 | Média | A1, com o cofre aberto e o armazenamento falhando | Achado na quinta revisão, em código anterior à auditoria: a troca de senha mestra zerava a contagem de tentativas sempre que o armazenamento falhava, mesmo se a falha viesse da própria contagem ou de depois de um palpite recusado; e o diálogo da senha mestra não tratava a falha, que derrubava o app | Uma regra só para os três lugares que conferem a senha mestra: a tentativa em curso só sai da contagem se foi contada e se a senha não chegou a ser recusada; as anteriores nunca são apagadas | `UnlockLockoutTest` (4 testes novos) |
| R5-01 | Baixa | — | No desbloqueio, um palpite já recusado sairia da contagem se a releitura das preferências falhasse em seguida (não reproduzido sem injetar a falha) | A mesma regra | `UnlockLockoutTest` ("palpite recusado continua contado...") |
| R5-03 | Baixa | — | A varredura de janelas descartava o código que vinha depois de um comentário de bloco na mesma linha, e não conhecia alguns diálogos do sistema de views | Comentários apagados por trecho; nomes acrescentados | `OwnWindowsTest` |
| R6-01 | Baixa | — | Achado na sexta revisão: o teste da senha atual recusada, na troca de senha mestra, não provocava falha nenhuma; voltar a zerar a contagem inteira passava em todos os testes | O teste faz a releitura das preferências falhar depois da recusa e exige a contagem intacta | `UnlockLockoutTest` |
| R6-02 | Baixa | — | A varredura de janelas tomava por comentário uma barra com asterisco ou duas barras dentro de um texto entre aspas, e escondia o código seguinte | A varredura percorre o texto sabendo o que é comentário, texto entre aspas e código | `OwnWindowsTest` |
| SUP-01 | Média | A5 | Nenhuma conferência do conteúdo das dependências | `gradle/verification-metadata.xml` (596 componentes) | adulterar um hash derruba o build |
| CRI-04 | Baixa | A5 | A igualdade entre o Argon2id nativo e a implementação de referência só era provada à mão, fora do CI: uma atualização da biblioteca que mudasse o resultado deixaria os cofres sem abrir | Job novo no CI roda os testes instrumentados num emulador | o próprio job, que passou no GitHub (D10) |
| SUP-04, SAS-04 | Baixa | A5 | Actions do CI por tag móvel e 3 versões atrás | Última versão estável, fixada pelo commit; Dependabot | os 5 SHAs conferidos no GitHub |
| SUP-07 | Baixa | — | O APK não levava os textos de licença das bibliotecas e das fontes; os das bibliotecas MIT e BSD não estavam nem no repositório | Textos oficiais em `assets/licenses/`, dentro do APK | `ThirdPartyLicensesTest` (4); `unzip -l` do APK |
| SUP-05 | Baixa | A5 | O `gradle-wrapper.jar` era de outra versão do Gradle | Jar oficial da 9.9.3 | SHA-256 igual ao publicado em gradle.org |
| REV-03 | — | — | Teste instável (digitava com o campo desabilitado) | Espera o campo habilitado | o próprio teste |
| REV-08 | — | — | Zerar ao cifrar não tinha teste | Função própria, testada | `VaultContentCodecTest` |

### 2.3 Como as correções foram conferidas

- Cada correção tem um teste que falha sem ela. Para as mais importantes isso foi provado
  desfazendo a correção e rodando o teste (`SUI-01`, `COF-01`, `COF-05`, `EMU-01`).
- Um revisor que não escreveu nenhuma correção examinou os 17 primeiros commits: nenhum reprovado,
  16 com a prova de que o teste falha sem a correção. Ele achou a regressão `REV-01` e as ressalvas
  `REV-02` a `REV-08`, todas tratadas.
- Um segundo revisor, também sem ter escrito nada, examinou os 26 commits feitos depois da primeira
  revisão. Reprovou dois (a cobertura do cofre e a releitura do backup), aprovou sete com ressalva e
  achou três problemas médios e sete menores (`R2-01` a `R2-10`), cada um comprovado com um teste.
  Todos foram corrigidos. Em quatro commits ele mostrou que o teste não falhava com a correção
  desfeita; os testes foram refeitos, e a prova de que falham foi repetida.
- Um terceiro revisor examinou os 13 commits que responderam ao segundo. Não reprovou nenhum e achou
  um problema médio (`R3-01`) e cinco menores, dois deles efeitos colaterais das correções
  anteriores (`R3-02` e `R3-04`). Todos corrigidos, cada um com um teste que falha sem a correção.
- Um quarto revisor examinou os 7 commits seguintes. Reprovou um (o perdão da tentativa com erro de
  leitura, `R4-01` a `R4-03`) e apontou mais dois problemas menores. Todos corrigidos, de novo com a
  prova de que o teste falha sem a correção. A pergunta central que ele respondeu: um palpite errado
  da senha mestra nunca termina em erro de leitura, então o perdão não abre caminho para escapar do
  freio de tentativas.
- Um quinto revisor examinou os 3 commits seguintes e os aprovou. Ao seguir o mesmo raciocínio pelos
  outros lugares que conferem a senha mestra, achou o defeito irmão na troca de senha mestra, em
  código anterior à auditoria (`R5-02`). Corrigido, com os três lugares passando a seguir uma regra
  só.
- Um sexto revisor examinou os 2 commits seguintes e respondeu à pergunta que importava antes de
  publicar: não há sequência de eventos, nas três telas que conferem a senha mestra, em que um palpite
  errado deixe de ser contado, erros anteriores sejam apagados ou uma espera seja encurtada. Aprovou os
  dois commits e apontou duas lacunas nos testes (`R6-01` e `R6-02`), corrigidas no commit seguinte à
  versão, sem tocar no app.
- A suíte travou uma vez. Uma execução completa ficou sete horas parada num teste de tela: a thread
  principal do teste estava estacionada esperando uma gravação nas preferências, e nenhuma outra
  thread tinha trabalho a fazer. O defeito é da base dos testes, e não do app, que nunca estaciona a
  thread principal (não há `runBlocking` no código de produção). Os testes que rodam com o escopo do
  app passaram a esperar sem parar a thread principal, e as tarefas de teste ganharam limite de 20
  minutos. A ordem exata dos eventos é rara e não foi reproduzida de propósito; depois da correção,
  a suíte completa rodou várias vezes seguidas sem travar.
- Uma correção que não resolvia foi pega na conferência prática. A primeira tentativa para o `EFL-02`
  só deixava o conteúdo do diálogo rolar; o teste dela passava, e no emulador os botões continuavam
  atrás do teclado. A correção foi refeita, e o teste novo simula o teclado e falha sem ela.
- O achado crítico foi reproduzido por outro agente, num Android emulado, com o atalho de verdade:
  na 1.1.0 a senha mestra voltou ao campo, o ícone do olho a mostrou e o botão abriu o cofre sem
  ninguém digitar; no build corrigido, três Ctrl+Z seguidos deixam o campo vazio.

### 2.4 Achados aceitos, com justificativa

| ID | Sev. | O que é | Por que fica |
| --- | --- | --- | --- |
| CRI-01 | Baixa | O AES-GCM não se compromete com a chave: dá para fabricar uma chave embrulhada que abre com até 3 senhas | Sem exploração possível aqui (campo de tamanho fixo, Argon2id por palpite, app sem rede). Corrigir exige formato novo de arquivo: fica para quando o formato mudar (D4) |
| CRI-05 | Info | O teto de custo aceito num cabeçalho custa cerca de 12 vezes o padrão | Limite existe; só atrasa uma restauração |
| CRI-06 | Info | Não há proteção contra a troca do arquivo por uma versão antiga dele mesmo | Exige root; documentado |
| CRI-07 | Info | A normalização da senha junta formas equivalentes de um caractere | Recomendada pelo NIST; perda desprezível |
| CRI-08, SAS-02 | Info | O gerador aceita qualquer fonte de aleatoriedade | O app passa a criptográfica; os testes usam semente fixa de propósito |
| COF-04 (parte 2) | Baixa | A cópia de outra senha ainda pode ser adotada se quem sabe a senha antiga chegar antes do dono | Só existe com a sobra de uma queda na 1.0.0 e acaba na primeira abertura; comparar o sal impediria recuperar um arquivo com o sal danificado (D5) |
| COF-07 | Baixa | Com o relógio do aparelho errado na hora da troca, a validade sai errada | O app registra a hora que o aparelho informa; forçar outra data esconderia o erro |
| COF-08, COF-09 | Info | `destroy()` não é usado; campo novo exige versão nova do conteúdo | Regras registradas |
| BKP-05 | Baixa | Uma gravação que falha no meio deixa o destino incompleto até a próxima tentativa | O seletor do Android dá acesso a um arquivo só; o app avisa a falha; documentado |
| BKP-07 | Baixa | O repositório do cofre aceita restaurar por cima; a recusa está na interface | O contrato do repositório é substituir, e a segurança contra queda dessa substituição é testada; a interface nunca chama com cofre existente, e isso também é testado |
| BKP-09 | Info | O backup revela tamanho e data | Irrelevante para o modelo de atacante |
| AUT-03 | Baixa | A chave da biometria não exige "aparelho destrancado" | Ela já exige a digital a cada uso; a opção tem histórico de defeitos em alguns aparelhos e não há aparelho real para validar (D6) |
| AUT-08 a AUT-11 | Info | Espera máxima de 30 min; preferências sem validação de faixa; sem bloqueio por inatividade em primeiro plano | A tela apagando tranca na hora; alterar preferências exige root |
| PLA-05 | Info | No Android 12 a marca de "conteúdo sensível" da área de transferência não existe | Limite da plataforma; documentado |
| PLA-06, PLA-07 | Info | Build de debug depurável; arquivos inofensivos no APK | O debug não é publicado |
| SUI-07 | Info | Observações menores de código | Sem risco |
| SAS-01 | Baixa | Alerta de sequestro de tarefa (`taskAffinity`) | O Android 11+ já corrige na plataforma, e o app exige o 12 (D7) |
| SAS-05 a SAS-08 | Info | Observações das ferramentas | Sem risco, ou já cobertas por outro achado |
| FUZ-03 | Baixa | O medidor de força leva segundos com muitos símbolos que imitam letras | Roda fora da tela; as senhas do gerador não caem nesse caso; mexer no medidor pede medição num aparelho (D8) |
| FUZ-04 | Info | O núcleo aceita senha gerada com menos de 8 caracteres | Regra deliberada e testada do núcleo; a tela não oferece menos de 8 |
| EMU-02 | Baixa | Forçar a parada do app logo depois de copiar deixa a senha copiada | O Android cancela os alarmes de um app parado à força; documentado |
| EMU-03 | Baixa | O nome de usuário fica em claro nas preferências | É o nome da saudação da tela de desbloqueio; documentado |
| EMU-04, EMU-05 | Info | A nota muda entre cadastro e troca; reusar senha do histórico só avisa | Comportamentos deliberados |
| EFL-03 a EFL-05 | Baixa | Com a fonte em 200% o nome do item é cortado com reticências na lista; em algumas telas o texto rola por baixo do botão de voltar; o aviso "já existe um cofre" some em 2 segundos | Ajustes visuais sem efeito na segurança; ficam para o dono decidir (seção 4) |
| EFL-06 a EFL-08 | Info | A ajuda da senha mestra não diz quantos caracteres faltam; símbolos das senhas em âmbar; o aviso de backup volta depois de restaurar | O último é correto: o aparelho novo ainda não tem backup próprio |
| HIS-01 | Baixa | O e-mail pessoal aparece nos commits | Decisão do dono (seção 4) |
| HIS-02, SUP-02 | Baixa | `main` sem proteção; release montada à mão, sem assinatura da tag | Decisão do dono (seção 4) |
| SUP-03 | Baixa | O APK 1.0.0 saiu de uma árvore com alterações, e as notas dele dizem "build determinístico" | Histórico; as notas da 1.1.0 já corrigem a afirmação (D11) |
| SUP-06 | Info | Bibliotecas com CVE só no classpath do plugin de build | Fora do APK; o plugin já é o mais recente |
| SUP-09 | Info | O Robolectric baixa a imagem do Android por fora da conferência | Só afeta testes |
| R3-08 | Info | O olho de um campo de senha se fecha em 30 s mesmo no meio da digitação | Deliberado (D17): basta tocar no olho de novo |
| R6-03, R6-04 | Info | Suspeitas da sexta revisão, não reproduzidas: no diálogo da senha mestra, uma falha da ação confirmada chama o perdão depois de a contagem já ter sido zerada (hoje sem efeito); e o cadastro da biometria não trata um erro raro do Keystore no último passo, o que fecharia o app | Ficam como trabalho futuro (seção 4). Nenhuma abre o cofre nem enfraquece o freio de tentativas |
| REV-07, REV-09 | — | Documentação desatualizada; limite de tamanho só na camada do app | Documentação refeita nesta versão; limite mantido onde o arquivo é lido |
| R2-10 (parte) | Info | A lista de hashes das dependências foi gerada do que já estava baixado, sem conferir as assinaturas dos autores; o conteúdo decifrado passa por uma `String` que não dá para zerar | Confiança no primeiro uso: impede mudança dali em diante. Conferir assinaturas exigiria manter um chaveiro de cada autor. A `String` é limite da leitura de JSON, já descrito no modelo de segurança |

### 2.5 Conferido e correto

O que foi verificado e estava certo, por área:

- **Criptografia.** AES-256-GCM do provedor da plataforma, com tag de 128 bits; nonce aleatório de
  96 bits por mensagem; Argon2id versão 0x13 com 64 MiB, 3 iterações e 4 faixas (a segunda
  configuração da RFC 9106, acima do que a OWASP pede); sal de 16 bytes; cabeçalho autenticado junto
  com o conteúdo. Provas de conceito: cabeçalho de um cofre com conteúdo de outro é recusado; chave
  embrulhada de outro cofre com a mesma senha é recusada; rebaixar os parâmetros faz a senha certa
  falhar. Nenhuma criptografia caseira; nenhuma comparação de segredo fora da cifra autenticada.
- **Gravação.** Nos três modos, uma queda em qualquer ponto deixa um arquivo que abre, e nenhum
  deixa uma cópia com a senha antiga. `fsync` do arquivo antes de cada troca e do diretório depois.
- **Parser.** 67,9 milhões de entradas só produziram o erro previsto; toda inversão de um bit, todo
  truncamento e toda extensão do cofre da 1.0.0 são recusados; JSON com 400 mil níveis não estoura.
- **Plataforma.** Só as duas permissões; só a tela principal exportada; `allowBackup` desligado;
  bloqueio de captura em todas as janelas, inclusive diálogos e folhas; sobreposição bloqueada; zero
  logs; nada de WebView, código dinâmico ou links profundos.
- **Autenticação.** Chave do Keystore com digital a cada uso, ligada à operação de cifra, só
  biometria forte, invalidada por digital nova, com reserva do StrongBox para o TEE. O contador de
  tentativas sobe antes da derivação da chave; fechar o app, reiniciar ou mudar a hora não encurtam
  a espera.
- **Interface.** Nenhuma senha em estado salvo, chave de navegação, log ou `toString`; todos os
  campos de senha usam o componente do projeto; o gerador usa aleatoriedade criptográfica sem viés
  (69 a 199 bits conforme o nível), e as opções foram respeitadas em 101 mil amostras.
- **Backup.** Leitura limitada de verdade a 16 MiB; só `content://`; cofre existente nunca
  sobrescrito; compartilhamento só de leitura, só daquele arquivo.
- **Cadeia de suprimentos.** Nenhum CVE; tudo na última versão estável; só dois repositórios; APKs
  publicados com o SHA-256 e o certificado esperados.
- **Segredos.** Nenhum em todo o histórico, nos APKs ou nas imagens.

## 3. Decisões

Escolhas feitas sem o dono presente, sempre pela opção mais conservadora.

| # | Decisão | Motivo |
| --- | --- | --- |
| D1 | Copiar também a chave de assinatura para `~/backups/`, na mesma máquina. | A instrução foi fazer backup de todo dado real antes de começar. A cópia tem a mesma proteção do original e não sai da máquina. Uma cópia FORA desta máquina continua recomendada. |
| D2 | Validar em emuladores novos em vez do `sigilo_api36`. | O emulador antigo guarda o cofre de teste das validações anteriores. |
| D3 | Nenhum subagente rodou no modelo Fable. | Regra do `CLAUDE.md` do dono: só `haiku`, `sonnet` e `opus`. |
| D4 | Não mudar o formato do arquivo do cofre nesta versão (`CRI-01`). | Mudar o formato é o maior risco de um cofre, e o defeito que ele fecharia não é explorável aqui. Nenhuma correção desta versão mudou formato nem criptografia: não há migração a fazer. |
| D5 | Não comparar o sal para decidir se a cópia interna é "do mesmo cofre". | Impediria recuperar um principal com o sal danificado: trocaria um risco de segurança raro por um risco de perda de dados. |
| D6 | Não exigir "aparelho destrancado" na chave da biometria (`AUT-03`). | Ganho quase nulo (a chave já exige a digital a cada uso) contra risco de quebrar a biometria num aparelho real, sem como testar. |
| D7 | Não mudar a afinidade de tarefa (`SAS-01`). | O defeito já é corrigido na plataforma a partir do Android 11; mexer mudaria o comportamento do app sem ganho. |
| D8 | Não mexer no medidor de força (`FUZ-03`). | Um teto mal calibrado daria nota errada a senhas boas; a calibração pede medição num aparelho. |
| D9 | Reusar uma senha do histórico continua sendo aviso com confirmação, e não bloqueio. | O app registra o que o sistema de fora aceitou. Se o sistema aceitar uma senha antiga, o dono precisa conseguir gravá-la. A senha igual à atual é bloqueada. |
| D10 | O job de emulador entrou no CI, depois de passar num pull request de experimento. | A primeira decisão foi deixá-lo de fora, por receio de um job instável deixar o CI vermelho sem defeito no código. Em vez de supor, o job foi testado no GitHub (pull request nº 1, rascunho, fechado sem mesclar): passou nas duas execuções, em cerca de 6 minutos cada. Ele roda separado do job de verificação. Se um dia falhar por instabilidade do emulador, basta rodá-lo de novo na aba Actions. |
| D11 | Não editar as notas da release 1.0.0. | É conteúdo já publicado; as notas da 1.1.0 corrigem a afirmação sobre o build determinístico. |
| D12 | Senha mestra nova com no mínimo 15 caracteres. | É o que a norma atual pede para senha sem segundo fator, e o backup pode ser atacado fora do aparelho. Só vale para senhas novas: o cofre do dono continua abrindo com a senha de hoje. |
| D13 | Pedir a senha mestra em três ajustes (biometria, capturas, destino do backup automático). | São os que deixam um caminho de volta para quem pegou o celular com o cofre aberto. Os outros ajustes não pedem nada. |
| D14 | Assinar com o esquema v3. | Permite trocar a chave no futuro sem desinstalar o app. Conferido no emulador: o APK v3 atualiza a 1.1.0 (v2), porque o certificado é o mesmo. Num aparelho real ainda não foi conferido (seção 4). |
| D16 | O cofre só sai do app com a senha mestra, inclusive na cópia manual e no envio (`R2-09`). | O revisor mostrou que o argumento usado para o backup automático valia igual para as duas saídas manuais. Havia duas opções: aceitar o risco (quem tem o cofre aberto já vê as senhas) ou pedir a senha. Ficou a mais conservadora: um arquivo levado hoje abre para sempre com a senha de hoje, sem precisar do celular. O custo é digitar a senha mestra ao fazer um backup manual. |
| D17 | A senha revelada num campo de digitação também se oculta sozinha em 30 segundos. | Uma regra só para toda senha à mostra. Se o dono ainda estiver digitando, basta tocar no olho de novo. |
| D18 | Limite de 20 minutos nas tarefas de teste e um ajudante próprio no lugar de `runBlocking` nos testes de tela. | Um teste que não termina tem de virar falha em minutos, e não uma execução parada (seção 2.3). |
| D15 | Ligar no GitHub os alertas do Dependabot e a proteção contra `push --force` e contra apagar o `main` e as tags `v*`. | Fecha o `HIS-02`. Aplicado depois da publicação: alertas do Dependabot ligados e duas regras do repositório (Settings, Rules), "Proteger o main" e "Proteger as tags de versão", que barram o `push --force` e a exclusão do `main` e das tags `v*`, e a alteração de uma tag de versão já criada. Não mudam o trabalho normal (push comum e tags novas continuam valendo) e podem ser desligadas ou apagadas na mesma tela. |

## 4. O que depende do dono

Nada disto impede o uso da 1.2.0. Em ordem de importância:

| # | O que fazer | Por quê |
| --- | --- | --- |
| 1 | Guardar uma cópia de `~/.config/sigilo/` (a chave de assinatura e as senhas dela) fora desta máquina. | É o único item que, perdido, não tem conserto: sem a chave, nenhuma versão futura instala por cima do app. Hoje existem duas cópias, as duas neste computador (a original e a de `~/backups/sigilo/2026-11-29-pre-auditoria/`). |
| 2 | Antes de atualizar o celular, salvar uma cópia do cofre pelo app (Ajustes, "Salvar uma cópia agora") e guardá-la fora do aparelho. Depois instalar a 1.2.0 por cima da 1.1.0, sem desinstalar. | A atualização foi testada no emulador e não mexe no arquivo do cofre, mas num aparelho real ela ainda não foi feita. |
| 3 | No aparelho, depois de atualizar, conferir: o cofre abre com a digital e com a senha; tocar num arquivo `.sgl` no gerenciador de arquivos oferece o Sigilo; o backup automático grava no destino que você usa. | São as partes que o emulador não reproduz: o chip de segurança do aparelho (StrongBox), o Google Drive, o gerenciador de arquivos da fabricante e a instalação de um APK com assinatura v3. |
| 4 | Avaliar a troca da senha mestra (Ajustes, "Trocar senha mestra"). | Dois motivos independentes. Primeiro, a falha do "desfazer" (`SUI-01`) existia na 1.1.0: se outra pessoa teve o celular destrancado na mão, com um teclado físico, a senha pode ter sido vista. Segundo, uma senha com menos de 15 caracteres continua aceita num cofre antigo, mas é pouco para um backup que saia do aparelho. Os backups antigos continuam abrindo com a senha antiga: depois de trocar, apague-os e faça um novo. |
| 5 | Decidir o que fazer com o e-mail nos commits (`HIS-01`). | Os commits públicos levam o e-mail pessoal do autor. O histórico não foi reescrito (regra da auditoria, e reescrever histórico publicado quebra quem já clonou). Para os próximos commits, o GitHub oferece um endereço `noreply` (Settings, Emails, "Keep my email addresses private"). |
| 6 | Passar a assinar as tags, e conferir se a conta do GitHub usa verificação em duas etapas (`SUP-02`). | As tags do projeto, inclusive a `v1.2.0`, não são assinadas: não há chave de assinatura (GPG ou SSH) configurada nesta máquina, e criar uma em nome do dono é decisão dele. A configuração da conta não é visível daqui. |
| 7 | Revisar os pull requests que o Dependabot abrir. | Ele passa a propor atualizações toda semana. Os de bibliotecas do Gradle vão falhar no CI até alguém regenerar o `gradle/verification-metadata.xml` (comando no `AGENTS.md`) e ler a diferença. É de propósito: nenhuma dependência nova entra sem que alguém confira o que mudou. Se o CI falhar com "status code 429" ao baixar uma dependência, é o repositório de bibliotecas limitando o executor do GitHub: basta rodar de novo o job que falhou. |
| 8 | Decidir os ajustes visuais com a fonte em 200% (`EFL-03` a `EFL-05`). | Nome do item cortado na lista, texto rolando por baixo do botão de voltar e o aviso "já existe um cofre" que some rápido. Nenhum afeta a segurança; mexer no desenho das telas é escolha do dono. |
| 9 | Limpeza local, quando quiser. | Nada foi apagado. Ficaram: os dois emuladores da auditoria (`sigilo_auditoria` e `sigilo_verificador`, 4,5 GB em `~/.android/avd/`), dois branches no GitHub que já cumpriram o papel (`auditoria/2026-11-29`, do pull request nº 2, e `ci/experimento-emulador`, do nº 1, fechado sem mesclar), os relatórios dos agentes em `~/backups/sigilo/2026-11-29-auditoria-relatorios/` e a cópia de antes da auditoria em `~/backups/sigilo/2026-11-29-pre-auditoria/` (que inclui a chave: só apague depois do item 1). |
| 10 | Corrigir, se quiser, as notas da release 1.0.0 (`SUP-03`). | Elas dizem "build determinístico", o que não se confirmou. As da 1.1.0 e da 1.2.0 já explicam a variação. |
Trabalho futuro já registrado, sem urgência: comprometer a cifra com a chave quando o formato do
arquivo precisar mudar por outro motivo (`CRI-01`, D4); calibrar um teto para o medidor de força num
aparelho real (`FUZ-03`, D8); e as duas suspeitas da última revisão (`R6-03` e `R6-04`), a começar
pelo erro raro do Keystore no cadastro da biometria, que pede um aparelho real para reproduzir.

## 5. Validação num Android emulado

Android 16 (API 36), imagem `google_apis` x86_64, em dois emuladores criados para a auditoria. O
build de release bloqueia capturas de tela, então nele os textos foram lidos pela árvore de
acessibilidade (`uiautomator dump`).

### Primeira rodada: versão 1.1.0 (antes das correções)

| Etapa | Resultado |
| --- | --- |
| A1 a A6: criar o cofre, cadastrar e trocar senhas, gerador, força, biometria | Passou |
| B1: logcat de 100 mil linhas sem senha, título ou usuário de teste | Passou |
| B2: nenhum dado em claro nos arquivos do app (fora o nome de usuário da saudação) | Passou |
| B3: 4 erros livres, depois 30 s, 1 min, 5 min; a espera sobrevive a encerrar o app, reiniciar e mudar a hora | Passou |
| B4: tela apagando tranca na hora; 22 s e 52 s em segundo plano não trancam | Passou; na volta depois do prazo apareceu o `EMU-01` |
| B5: área de transferência limpa em cerca de 32 s, inclusive depois de `kill -9` | Passou; forçar a parada deixa a senha (`EMU-02`) |
| B6: captura de tela preta no release, inclusive nos diálogos; sem `DEBUGGABLE` nem `ALLOW_BACKUP` | Passou |
| B7: receptor, provedor e intents fabricados recusados | Passou |
| Desfazer no campo de senha (`SUI-01`) | **Defeito reproduzido**: a senha mestra voltou, apareceu em claro e abriu o cofre |

### Segunda rodada: candidato da 1.2.0

Emulador com PIN, digital cadastrada e a 1.1.0 publicada instalada, com um cofre de teste:

| Etapa | Resultado |
| --- | --- |
| U1 e U2: cofre com 3 itens, histórico e biometria na 1.1.0; `adb install -r` do candidato | "Success"; de 1.1.0 (assinatura v2) para 1.2.0, versionCode 3 (assinatura v3), mesmo certificado |
| U3: depois de atualizar | `vault.sgl` e `vault.bak` idênticos byte a byte; abriu pela digital e pela senha mestra; itens, histórico e preferências iguais |
| U4: ajustes que pedem a senha mestra | Biometria, capturas e backup automático pedem; senha errada não ativa; desligar não pede; senha revelada se ocultou em cerca de 28 s |
| U5: volta do segundo plano depois de 75 s (3 vezes) | Só a tela de desbloqueio; nenhum travamento. Em 20 s, o cofre continua aberto |
| U6: testes instrumentados (Keystore, biometria, Argon2id nativo) | `OK (8 tests)`. Repetidos pelo Gradle (`:app:connectedDebugAndroidTest`) com a verificação de dependências ligada: 8 testes, 0 falhas, 0 ignorados |
| U7: release | Captura preta; só as permissões esperadas; sem `DEBUGGABLE` nem `ALLOW_BACKUP`; logcat sem senhas |
| U8: freio de tentativas | 5º erro: 30 s; 6º: 1 min; sobrevive a encerrar o app; a senha certa durante a espera não abre |

Emulador sem PIN, instalação limpa do candidato:

| Etapa | Resultado |
| --- | --- |
| F1: senha mestra forte de 14 caracteres | Recusada (botão desabilitado, ajuda "Mínimo de 15 caracteres"); a de 23 é aceita |
| F2: legibilidade | Cerca de 35 capturas a 100% nos dois temas sem defeito; a 200%, as telas nos dois temas, legíveis, com as ressalvas `EFL-03` a `EFL-05` |
| F3: backup manual e automático | Arquivo começa com `SGLV`; automático "Em dia" e regravado em menos de 1 s |
| F4: restauração e "abrir com" | 4 itens e histórico de volta; com cofre existente, recusa sem tocar no arquivo. Achou o `EFL-01`. Depois da correção: tocar em `sigilo-backup.sgl` no app Arquivos abriu o Sigilo direto na tela de restaurar, com o arquivo escolhido, e os 4 itens voltaram |
| F5: arquivos ruins (1 byte trocado, cabeçalho com lixo, outro formato, 20 MiB) | Erro claro em todos; nenhum cria cofre nem derruba o app |
| F6: teclado | Marca "sem aprendizado" ligada em todos os campos, inclusive em diálogos |
| F7: release | Captura preta em todas as telas e diálogos testados; logcat sem senhas |
| F8: desfazer no release | Três Ctrl+Z: o campo continua vazio |

### Terceira rodada: conferência final e o APK publicado

Conferência do último candidato, num emulador sem PIN:

| Etapa | Resultado |
| --- | --- |
| "Salvar uma cópia agora" e "Enviar para outro aparelho" | Pedem a senha mestra; com a senha errada, nem o seletor de arquivos nem o compartilhamento abrem; com a certa, abrem, e o arquivo salvo começa com `SGLV` |
| Diálogo aberto, app 20 s fora da frente | O diálogo volta com o que foi digitado, e o cofre segue aberto |
| Diálogo ou folha de sugestões aberta, app 75 s fora da frente | Em 14 e 12 capturas seguidas na volta, só a tela de desbloqueio; nenhuma mostra o diálogo, as senhas sugeridas ou a lista |
| Olho do campo de senha | Texto revelado volta a ser bolinhas em menos de 40 s, sem toque |
| Freio de tentativas | Quinto erro: espera de 30 s, com o campo desabilitado; depois dela, a senha certa abre |
| Release: diálogo da senha mestra | Captura toda preta, inclusive com a senha digitada e o teclado aberto |
| "Abrir com", com cofre existente | Recusa com aviso; o `vault.sgl` fica com o mesmo hash |

O arquivo publicado (`sigilo-1.2.0.apk`, SHA-256 `0a76722a713872959168d366068f74311f1388dbcef9716763e4c3de2ae21788`), num
emulador com PIN e digital:

| Etapa | Resultado |
| --- | --- |
| A 1.1.0 publicada instalada do zero; cofre com 3 itens, histórico e biometria | Feito |
| `adb install -r` do arquivo publicado, por cima | "Success"; versão 1.2.0, `versionCode` 3, assinatura v3 |
| Arquivos do cofre e das preferências | SHA-256 idênticos antes e depois |
| Abrir | Pela digital e pela senha mestra; 3 itens, histórico e ajustes mantidos |
| Usar na 1.2.0 | Troca de senha grava e o histórico ganha a senha anterior; "Salvar uma cópia agora" pede a senha mestra; "Sobre" mostra 1.2.0 |
| Proteções | Captura preta; só as permissões esperadas; sem `DEBUGGABLE` nem `ALLOW_BACKUP` |

O hash do APK instalado no emulador foi conferido de novo, fora do agente: é o do arquivo publicado.

O que o emulador não confirma, e fica para um aparelho real: o chip StrongBox, o Google Drive como
destino do backup automático, o gerenciador de arquivos da Samsung e a assinatura v3.

## 6. Registro de execução

| Rodada | Agentes | Modelo e esforço | Papel |
| --- | --- | --- | --- |
| 1 | 6 revisores de código | Opus, alto | Uma frente de segurança cada, só leitura, com provas de conceito em cópias isoladas |
| 1 | 4 de ferramentas | Sonnet, alto (1 em médio) | Cadeia de suprimentos, segredos no histórico, análise estática, fuzzing |
| 1 | 2 de pedidos e 1 de emulador | Sonnet, alto | Pedido → código → teste; validação prática |
| 1 | 1 verificador | Sonnet, alto | Reproduzir o achado crítico no emulador, antes e depois |
| 2 | 1 revisor independente | Opus, alto | Revisar as correções sem ter visto como foram escritas |
| 2 | 2 implementadores | Opus e Sonnet, alto | Correções de backup e de cadeia de suprimentos, e os testes que faltavam, em cópias isoladas |
| 3 | 2 de emulador | Sonnet, alto | Atualização sobre a 1.1.0 e fluxos do candidato |
| 4 | 1 revisor independente | Opus, alto | Revisar os 26 commits posteriores à primeira revisão, desfazendo cada correção para ver o teste falhar |
| 4 | 1 de emulador (retomado) | Sonnet, alto | Conferir no emulador as correções de `EFL-01` e `EFL-02` e as telas que faltavam a 200% |
| 5 | 1 revisor independente | Opus, alto | Revisar os 13 commits que responderam à segunda revisão |
| 6 | 1 revisor independente | Opus, alto | Revisar os 7 commits que responderam à terceira revisão e a mudança na base dos testes |
| 6 | 1 de emulador (retomado) | Sonnet, alto | Conferência final do candidato: senha mestra na cópia e no envio, diálogos ao sair e voltar, freio de tentativas |
| 7 | 1 revisor independente | Opus, alto | Revisar os 3 commits que responderam à quarta revisão |
| 8 | 1 revisor independente | Opus, alto | Última revisão antes de publicar: os 2 commits que responderam à quinta |
| 8 | 1 de emulador (retomado) | Sonnet, alto | Instalar a 1.1.0 publicada do zero e o APK final por cima |

O fio principal fez a triagem de cada relatório, escreveu as correções do núcleo, da autenticação e
da interface, integrou os patches dos agentes depois de conferi-los (os SHAs das actions foram
checados um a um no GitHub; o jar do wrapper, contra o checksum oficial) e fez os commits.
