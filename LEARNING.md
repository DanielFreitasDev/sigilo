# LEARNING.md — base de conhecimento do projeto

Leia as entradas relacionadas à tarefa. Os detalhes ficam em `docs/learning/`.

## Bugs e soluções
- [Cópia de segurança velha ressuscitava a senha mestra antiga](docs/learning/bug-copia-ressuscita-senha-antiga.md) — com `PreviousVersion.DISCARD` o `.bak` é apagado antes do rename; o arquivo fixo da 1.0.0 nunca é regerado.
- [Recuperação pela cópia apagava a única versão boa](docs/learning/bug-recuperacao-apagava-a-copia.md) — cada situação tem seu modo em `PreviousVersion`; arrumar a cópia nunca pode impedir a abertura.
- [Texto preto no tema escuro nas telas fora de um Surface](docs/learning/bug-texto-preto-no-tema-escuro.md) — o padrão do Compose é preto; o tema fornece `LocalContentColor` e os dois temas são conferidos.
- [Avisos do app nunca apareciam na tela](docs/learning/bug-avisos-nunca-apareciam.md) — zerar a chave de um `LaunchedEffect` dentro dele cancela o próprio efeito; limpe o aviso depois de exibido.
- [Backup vazio quando o cofre trancava durante a escolha da pasta](docs/learning/bug-backup-vazio-ao-trancar.md) — resultado de tela do sistema é tratado na Activity e vira aviso; nunca numa tela do Compose.
- [Garantir um de cada tipo e embaralhar enviesava a senha aleatória](docs/learning/bug-vies-na-senha-aleatoria.md) — sorteie tudo e refaça enquanto faltar um tipo; construir a senha já cumprindo a exigência dá mais chance a algumas.

## Pegadinhas de ambiente, dependências e bibliotecas
- [Campo seguro do Compose expõe a senha à acessibilidade](docs/learning/gotcha-campo-seguro-acessibilidade.md) — use sempre `SecretField`; o `SecureTextField` puro deixa o texto real em `editableText` e `inputText`.
- [Histórico de cópias da Samsung guarda a senha depois da limpeza](docs/learning/gotcha-historico-de-copias-da-samsung.md) — `clearPrimaryClip()` não alcança o histórico do sistema; todo aviso de cópia passa por `showCopied`.
- [Desfazer devolve a senha apagada de um campo](docs/learning/gotcha-desfazer-devolve-a-senha.md) — `clearText()` entra no histórico de desfazer; em campo de senha use `wipe()` e o `SecretField`.
- [Fonte variável ignora o FontWeight](docs/learning/gotcha-fonte-variavel-peso.md) — sem `FontVariation` explícito, tudo sai no peso padrão do arquivo.
- [Lint barra APIs acima do minSdk e avisos são erro](docs/learning/gotcha-lint-apis-novas.md) — só o lint conhece o `minSdk` 31; `readNBytes` passou em tudo menos nele.
- [Compose 1.13 exige compileSdk 37.1 ou mais novo](docs/learning/gotcha-compose-113-compilesdk.md) — plataforma 37.2 e `minorApiLevel` no Gradle.
- [Spotless não vê mudança no .editorconfig](docs/learning/gotcha-spotless-configuration-cache.md) — rode com `--no-configuration-cache` depois de editar.
- [FileProvider guarda a pasta entre testes do Robolectric](docs/learning/gotcha-fileprovider-robolectric.md) — limpe o `sCache` no `@Before`; senão o segundo teste de compartilhar falha.
- [ExtendedFloatingActionButton esconde o texto dos leitores de tela](docs/learning/gotcha-fab-estendido-sem-rotulo.md) — com `icon` e `text` separados o nome vem do ícone; botão só de ícone leva `contentDescription`.
- [Lint barra caminho vetorial longo](docs/learning/gotcha-lint-caminho-vetorial-longo.md) — o ícone com guilhochê é WebP por densidade; a versão monocromática usa arcos.
- [Emulador com PIN não abre apps depois de reiniciar](docs/learning/gotcha-emulador-pin-e-desfoque.md) — desbloqueie a tela antes; o desfoque só aparece com `-gpu host`.
- [Cópia isolada de subagente nasce do origin/main](docs/learning/gotcha-worktree-de-agente-origin-main.md) — rode `git merge --ff-only` logo ao criar o worktree.
- [Limite de tempo não interrompe chamada a provedor de documentos](docs/learning/gotcha-limite-de-tempo-nao-interrompe-provedor.md) — `withTimeout` não destrava E/S por Binder; abandone a chamada num `async`.
- [Campo em foco fica atrás da barra flutuante ou do teclado](docs/learning/gotcha-campo-em-foco-atras-da-barra.md) — `imePadding()` na raiz e `BringIntoViewSpec` mirando a faixa livre.
- [Fonte do sistema ampliada corta rótulos que dividem uma faixa](docs/learning/gotcha-fonte-ampliada-corta-rotulos.md) — use `fittingStyle`; o teste só mede certo com `@GraphicsMode(NATIVE)`.
- [captureToImage de diálogo devolve a janela principal no Robolectric](docs/learning/gotcha-robolectric-captura-de-dialogo.md) — desenhe a view da própria janela num bitmap.
- [Teste de legibilidade media texto cortado pela rolagem e texto atrás da barra flutuante](docs/learning/gotcha-legibilidade-texto-cortado-pela-rolagem.md) — os dois casos ficam de fora da medida; não desloque o layout para escapar.
- [APK de release não sai idêntico a cada build](docs/learning/gotcha-apk-de-release-varia.md) — o APK leva o hash do commit e o R8 alterna entre duas saídas equivalentes; não afirme "determinístico".
- [Com o esquema v3 ligado, o APK sai sem o v2](docs/learning/gotcha-assinatura-v3-sem-v2.md) — esperado com `minSdk` 31; atualiza por cima de um APK v2 com o mesmo certificado.
- [Diálogo e folha são janelas próprias do Android](docs/learning/gotcha-dialogo-e-janela-propria.md) — cobertura e recuo do teclado não os alcançam; use `SigiloAlertDialog` e `SigiloBottomSheet`.
- [O Android dá à extensão .sgl o tipo de outro formato](docs/learning/gotcha-extensao-sgl-tem-tipo-proprio.md) — o filtro de "Abrir com" leva dois tipos; o gerenciador não manda "dados binários".
- [Teste do componente não prova que a tela o usa](docs/learning/gotcha-teste-do-componente-nao-cobre-o-uso.md) — desfaça a correção e veja qual teste falha; se nenhum, o teste prova outra coisa.
- [Tela padrão do Robolectric esconde botões](docs/learning/gotcha-robolectric-tela-pequena.md) — declare `qualifiers` de celular e role antes de clicar.
- [waitUntil da regra de teste não faz o ViewModel andar](docs/learning/gotcha-waituntil-nao-adianta-o-looper.md) — condição que não consulta a árvore da tela não adianta o Looper; use `awaitUntil`.
- [runBlocking na thread principal trava teste do Robolectric](docs/learning/gotcha-runblocking-na-thread-principal-do-teste.md) — com o escopo do app vivo, use `runOnMainLooper`; as tarefas de teste têm limite de 20 minutos.
- [Provedor de documentos falha de jeitos fora do contrato](docs/learning/gotcha-provedor-de-documentos-falha-de-qualquer-jeito.md) — toda chamada ao destino do backup tem limite e vira falha avisada; "não li" não é "está diferente".
- [Compose não avisa o teclado para não aprender](docs/learning/gotcha-teclado-aprende-campos-comuns.md) — a marca entra na raiz, por `PrivateKeyboard`; campo de diálogo se confere no emulador.
- [Arquivo de verificação de dependências sai incompleto com o cache aquecido](docs/learning/gotcha-verificacao-de-dependencias.md) — gere com `GRADLE_USER_HOME` vazio e todas as tarefas do CI.
- [CI falha com 429 do Maven Central ao baixar dependência](docs/learning/gotcha-ci-429-do-maven-central.md) — limite do repositório sobre o executor do GitHub; rode de novo o job, sem mexer no build.
- [Teste de compartilhar o cofre falha de vez em quando](docs/learning/gotcha-teste-de-compartilhar-instavel.md) — a vigia do cofre pode apagar a cópia recém-criada; rode de novo antes de culpar a mudança em curso.
- [Teste que lê documento não roda de novo quando só o documento muda](docs/learning/gotcha-teste-que-le-arquivo-fora-do-codigo.md) — declare o arquivo como entrada da tarefa de teste; senão o Gradle mostra o resultado velho.
- [Toque do teste de tela cai na barra de navegação flutuante](docs/learning/gotcha-toque-do-teste-cai-na-barra-flutuante.md) — em página comprida, clique pela ação da semântica; `performClick` troca de aba e o teste falha longe da causa.

## Decisões de arquitetura
- [Uma cor de marca só, o jade](docs/learning/decision-uma-cor-de-marca.md) — âmbar e vermelho só para atenção e perigo; o dono rejeitou as cores demais da 1.0.0.
- [A senha nova só é copiada depois de salva](docs/learning/decision-salvar-antes-de-copiar.md) — copiar antes de gravar perdia a senha se o cofre trancasse no caminho.
- [Cofre em arquivo único cifrado](docs/learning/decision-arquivo-unico-cifrado.md) — sem banco de dados: nada em claro, backup é o próprio arquivo, tudo testável na JVM.
- [Nota de força derivada do tempo de quebra](docs/learning/decision-nota-de-forca.md) — o score do zxcvbn chamava de "Excelente" uma senha que cai em 11 dias.
- [Ajuste que abre uma porta para depois pede a senha mestra](docs/learning/decision-porta-aberta-pede-senha-mestra.md) — biometria, capturas e toda saída do cofre do app; fechar uma porta não pede nada.
- [Arquivo de fora só contribui com conteúdo conferido](docs/learning/decision-arquivo-de-fora-so-contribui-conteudo.md) — a restauração gera cabeçalho e chave novos; o cofre local nunca é recusado por conteúdo.
- [Revisão independente até uma rodada sem defeito de produção](docs/learning/decision-revisar-ate-a-rodada-sem-defeito.md) — cinco rodadas seguidas acharam defeito na correção da anterior; o critério de parada é a rodada limpa.
- [A nota de uma sugestão com palavras tem a entropia da receita como teto](docs/learning/decision-teto-da-receita-do-gerador.md) — o zxcvbn segue sendo a escala; escolha que pode não deixar marca na senha não conta bits.
- [Léxico próprio, com gênero e categoria](docs/learning/decision-lexico-proprio-com-classes.md) — frases com concordância pedem palavras classificadas; forma em duas classes é recusada na leitura.

## Abordagens que NÃO funcionaram

## Notas de performance
- [Argon2id nativo em vez de Java puro](docs/learning/perf-argon2id-nativo.md) — 170 ms contra segundos; Bouncy Castle fica como referência e reserva.

## Referências externas
- [Chave de assinatura do release](docs/learning/reference-chave-de-assinatura.md) — fica fora do repositório; perdê-la obriga a desinstalar o app para atualizar.
- [Validar biometria e Keystore no emulador](docs/learning/reference-validacao-no-emulador.md) — cadastro de digital simulada, comandos do adb e o que conferir da 1.1.0 no aparelho.
