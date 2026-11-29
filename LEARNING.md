# LEARNING.md — base de conhecimento do projeto

Leia as entradas relacionadas à tarefa. Os detalhes ficam em `docs/learning/`.

## Bugs e soluções
- [Cópia de segurança velha ressuscitava a senha mestra antiga](docs/learning/bug-copia-ressuscita-senha-antiga.md) — com `keepPrevious = false` o `.bak` é apagado antes do rename; o arquivo fixo da 1.0.0 nunca é regerado.
- [Texto preto no tema escuro nas telas fora de um Surface](docs/learning/bug-texto-preto-no-tema-escuro.md) — o padrão do Compose é preto; o tema fornece `LocalContentColor` e os dois temas são conferidos.
- [Avisos do app nunca apareciam na tela](docs/learning/bug-avisos-nunca-apareciam.md) — zerar a chave de um `LaunchedEffect` dentro dele cancela o próprio efeito; limpe o aviso depois de exibido.
- [Backup vazio quando o cofre trancava durante a escolha da pasta](docs/learning/bug-backup-vazio-ao-trancar.md) — resultado de tela do sistema é tratado na Activity e vira aviso; nunca numa tela do Compose.

## Pegadinhas de ambiente, dependências e bibliotecas
- [Campo seguro do Compose expõe a senha à acessibilidade](docs/learning/gotcha-campo-seguro-acessibilidade.md) — use sempre `SecretField`; o `SecureTextField` puro entrega o texto real aos serviços de acessibilidade.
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
- [APK de release não sai idêntico a cada build](docs/learning/gotcha-apk-de-release-varia.md) — o APK leva o hash do commit e o R8 alterna entre duas saídas equivalentes; não afirme "determinístico".
- [Tela padrão do Robolectric esconde botões](docs/learning/gotcha-robolectric-tela-pequena.md) — declare `qualifiers` de celular e role antes de clicar.

## Decisões de arquitetura
- [Uma cor de marca só, o jade](docs/learning/decision-uma-cor-de-marca.md) — âmbar e vermelho só para atenção e perigo; o dono rejeitou as cores demais da 1.0.0.
- [A senha nova só é copiada depois de salva](docs/learning/decision-salvar-antes-de-copiar.md) — copiar antes de gravar perdia a senha se o cofre trancasse no caminho.
- [Cofre em arquivo único cifrado](docs/learning/decision-arquivo-unico-cifrado.md) — sem banco de dados: nada em claro, backup é o próprio arquivo, tudo testável na JVM.
- [Nota de força derivada do tempo de quebra](docs/learning/decision-nota-de-forca.md) — o score do zxcvbn chamava de "Excelente" uma senha que cai em 11 dias.

## Abordagens que NÃO funcionaram

## Notas de performance
- [Argon2id nativo em vez de Java puro](docs/learning/perf-argon2id-nativo.md) — 170 ms contra segundos; Bouncy Castle fica como referência e reserva.

## Referências externas
- [Chave de assinatura do release](docs/learning/reference-chave-de-assinatura.md) — fica fora do repositório; perdê-la obriga a desinstalar o app para atualizar.
- [Validar biometria e Keystore no emulador](docs/learning/reference-validacao-no-emulador.md) — cadastro de digital simulada, comandos do adb e o que conferir da 1.1.0 no aparelho.
