# Mudanças

O formato segue o [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/) e as versões seguem o
[Versionamento Semântico](https://semver.org/lang/pt-BR/).

## [1.3.0] - 2026-12-01

O gerador de senhas foi refeito: seis modos, frases em português que fazem sentido e uma medida de
força que não se deixa enganar por senha com cara de complicada. Quem usa a 1.2.0 instala por cima;
o arquivo do cofre não mudou.

### Adicionado

- Seis modos de geração, cada um em quatro níveis de dificuldade: **Aleatória**, **Memorável**
  (`GatoBola47`), **Natural** (`MontanhaVerde!29`), **Personalizada** (as suas palavras),
  **Híbrida** (`C@f3.Com.C@n3la#825`) e **Frase-senha** (`cavalo-bateria-grampo-janela`).
- Lista própria de mais de 4.700 palavras em português, com gênero e categoria, escrita para o
  projeto. Fica dentro do app: nenhuma palavra ou senha sai do aparelho.
- Modo Natural: frases curtas com concordância e sentido, como `AnelDePrata`, `GatoPretoNaVaranda`
  e `TortaDeLimaoGelada`. O adjetivo concorda com o substantivo, a comida leva acompanhamento de
  comer e quem age é bicho ou gente.
- Modo Personalizada aceita várias palavras ("café com canela") e mantém a ordem digitada. O
  reforço aleatório pode ser ajustado de nenhum a 24 caracteres.
- Opções novas nos modos com palavras: minúsculas, quantidade de palavras, separador (hífen, ponto,
  sublinhado ou um símbolo sorteado), posição dos números e símbolos (no fim, no início, em volta,
  no meio ou variada) e quantidade de trocas de letras (nenhuma, algumas ou muitas).
- Estimativa em bits ao lado do tempo de quebra, nas sugestões com palavras.
- Alerta quando as opções escolhidas produzem senhas que caem em menos de um dia.

### Alterado

- O modo "Com palavra" passa a se chamar **Personalizada**.
- A nota das sugestões com palavras tem um teto: a entropia da receita, isto é, quantas senhas
  aquele modo consegue produzir. `MontanhaVerde!29` tem maiúscula, número e símbolo e sai como
  "Fraca", porque quem conhece o método a quebra em horas.
- As trocas de letras ficaram mais legíveis: a inicial da palavra nunca muda, duas letras vizinhas
  nunca são trocadas juntas e no máximo metade das letras que têm troca é trocada. O "l" deixou de
  virar "1", que já vale pelo "i": com os dois, "bala" e "baia" davam a mesma senha.
- Nos níveis altos do modo Personalizada, cada palavra ganha no máximo uma maiúscula sorteada além
  da inicial, e o reforço aleatório passa a trazer também a minúscula pedida quando a palavra não
  tem nenhuma ("NASA", "2024").
- Nos modos com palavras, trocar a dificuldade mantém os tipos de caractere e o estilo escolhidos;
  só as quantidades voltam às do nível.
- O medidor de força passa a conhecer a lista de palavras do gerador. Uma senha digitada à mão com
  uma palavra da lista que não estava nos outros dicionários deixa de ser medida como letras
  aleatórias, e pode sair com nota menor que antes.

### Corrigido

- A senha aleatória não tinha a distribuição uniforme que a documentação dizia. O gerador garantia
  um caractere de cada tipo, completava com qualquer um e embaralhava, o que dava mais chance às
  senhas com os tipos bem distribuídos. Agora toda senha que cumpre a receita tem exatamente a
  mesma chance de sair. A diferença era pequena (um ou dois bits em cem) e não enfraquecia nenhuma
  senha já gerada.

## [1.2.0] - 2026-11-30

Versão de segurança, resultado de uma auditoria completa do app (o registro está em
`docs/AUDITORIA.md`). Quem usa a 1.1.0 instala por cima: o cofre, o histórico e os backups continuam
abrindo, e a senha mestra atual continua valendo.

### Segurança

- **Senha mestra recuperável pelo "desfazer".** O campo de senha guardava o texto apagado no
  histórico de desfazer. Com o aparelho desbloqueado e o Sigilo trancado, um teclado físico e Ctrl+Z
  devolviam ao campo a senha mestra digitada da última vez, pronta para ser revelada ou reenviada.
  Campos de senha deixam de ter histórico de desfazer, e toda limpeza apaga o histórico junto.
- A senha oculta num campo ainda ia em claro para uma segunda propriedade da tela, a que o Android
  usa no preenchimento automático. As duas propriedades passam a levar só bolinhas.
- Ativar a biometria, liberar capturas de tela e ligar (ou trocar o destino de) o backup automático
  passam a pedir a senha mestra, com o mesmo freio de tentativas do desbloqueio. Antes, quem pegasse
  o celular com o cofre aberto e soubesse o PIN do aparelho podia cadastrar a própria digital e
  passar a abrir o cofre.
- "Salvar uma cópia agora" e "Enviar para outro aparelho" também passam a pedir a senha mestra: o
  cofre só sai do app com ela, mesmo cifrado. Fora do app o arquivo não tem freio de tentativas e
  abre para sempre com a senha do dia em que saiu.
- O freio contra tentativas de senha é conferido na mesma gravação que conta a tentativa. Havia um
  instante, logo ao abrir o app, em que a espera pendente ainda não valia; e a troca de senha mestra
  não consultava a espera.
- Senha mestra nova precisa ter 15 caracteres (eram 10), o mínimo do NIST SP 800-63B-4 para uma
  senha usada sem segundo fator. Um cofre criado com a regra antiga continua abrindo.
- Recuperação pela cópia interna: se o app morresse num instante exato enquanto consertava um
  arquivo principal danificado, o cofre inteiro se perdia. A cópia deixa de ser apagada nesse caminho.
- Um pedido de trancar (a tela apagando) que chegasse durante a abertura do cofre se perdia, e o
  cofre abria com a tela apagada. O pedido passa a ser contado desde o começo da tentativa.
- O conteúdo do cofre fica coberto, fora do toque e fora do alcance dos leitores de tela, do
  instante em que o app sai da frente até a decisão de trancar. Ao trancar, a tela do cofre some no
  primeiro quadro. Diálogos e folhas (as senhas sugeridas, o pedido da senha mestra), que o Android
  trata como janelas à parte, deixam de existir enquanto o cofre está coberto e no instante em que
  ele tranca.
- Restaurar um backup aproveita só o conteúdo: o cofre restaurado nasce com sal, custo de derivação
  e chave próprios, e um arquivo com item fora do que o app grava é recusado inteiro. Um backup
  fabricado podia deixar o cofre com custo de derivação mínimo, com uma chave conhecida por quem o
  fabricou, ou derrubar a tela inicial a cada abertura.
- A cópia interna que sobrou de uma troca de senha mestra interrompida na 1.0.0 (e que ainda abria
  com a senha antiga) é substituída na primeira abertura.
- O teclado é avisado para não aprender o que é digitado em nenhum campo do app: nome dos itens,
  usuário, anotações, busca e a palavra do gerador.
- A prévia do app na lista de recentes fica escondida mesmo com as capturas liberadas (Android 13
  em diante).
- Senha revelada volta a ficar oculta sozinha em 30 segundos e vai marcada como dado sensível para
  o Android. Vale para as senhas guardadas e para a que está sendo digitada num campo.
- Com a cópia interna ilegível, uma senha errada era tratada como erro de armazenamento, que zerava
  a contagem de tentativas e desligava o freio. A resposta volta a ser "senha incorreta". Um erro
  de leitura de verdade não apaga as tentativas anteriores nem conta como mais uma.
- A senha digitada no diálogo que pede a senha mestra é apagada quando o cofre tranca.
- A troca de senha mestra zerava a contagem de tentativas quando o armazenamento falhava, mesmo
  depois de uma senha atual recusada. A contagem das tentativas anteriores não é mais apagada por
  uma falha de armazenamento, em nenhuma das telas que conferem a senha mestra.
- O pedido de biometria exige um toque de confirmação: com reconhecimento de rosto de classe forte,
  o cofre não abre só de olhar.
- O conteúdo em claro do cofre é zerado na memória assim que é cifrado ou lido.
- Um arquivo recebido de outro app no meio da criação do cofre não leva mais a senha já digitada
  para o campo da senha do backup.

### Corrigido

- Tocar num arquivo de backup no gerenciador de arquivos não oferecia o Sigilo em "Abrir com". O
  Android classifica a extensão `.sgl` com um tipo próprio (o de um formato antigo de editor de
  texto), e o app só se apresentava para "dados binários". Ele passa a aceitar os dois tipos.
- O backup automático parava em silêncio quando o app dono do destino lançava um erro inesperado, e
  uma gravação pela metade podia contar como backup feito. Toda chamada ao destino tem limite de
  tempo, qualquer erro vira falha avisada, e o destino é conferido ao abrir o app.
- A cópia manual que falhava apagava o arquivo escolhido mesmo quando ele já era um backup antigo.
- Metade de um emoji numa senha de item (o campo corta o texto em 128 posições) era gravada como
  "?": a tela mostrava uma senha e o disco guardava outra.
- Um backup muito grande e cheio de lixo esgotava a memória ao ser lido.
- A conta da validade dava a volta com datas absurdas ("vence em -600 milhões de dias").
- O README mostrava trocadilhos que o gerador não produz.
- A cor de fundo da tela de abertura tinha ficado com o valor da paleta antiga.
- Com a fonte do sistema ampliada e o teclado aberto, os botões do diálogo que pede a senha mestra
  ficavam atrás do teclado. O conteúdo do diálogo passa a rolar.
- O backup automático continuava "em dia" quando o app perdia a permissão sobre o arquivo de destino
  (o Android a revoga, por exemplo, quando o arquivo é apagado pelo gerenciador de arquivos). Agora
  o app tenta regravar e, não conseguindo, avisa.
- Na troca de senha, o texto copiado para a área de transferência é o que ficou gravado. Com metade
  de um emoji na senha, o copiado e o gravado saíam diferentes.

### Alterado

- O APK de release passa a ser assinado com o esquema v3, que permite trocar a chave de assinatura
  no futuro sem desinstalar o app. A chave é a mesma.
- O build confere o SHA-256 de cada dependência e plugin (`gradle/verification-metadata.xml`), o
  jar do wrapper é o oficial do Gradle 9.9.3, e o CI usa as actions fixadas pelo commit e reprova um
  APK com qualquer permissão além das duas do app.
- O texto do ajuste de capturas de tela deixa de citar a lista de recentes, que agora fica
  escondida em qualquer caso.

### Adicionado

- Fuzzing do arquivo e do conteúdo do cofre, com uma regressão que roda na suíte normal.
- Testes de tela para os fluxos que só tinham teste por baixo, um teste que trava as permissões do
  manifesto e um controle negativo do teste de legibilidade.
- O APK leva os textos das licenças dos componentes de terceiros, em `assets/licenses/`: Apache 2.0,
  MIT (argon2kt, Bouncy Castle, zxcvbn4j e os dicionários do zxcvbn-ts), BSD (Protocol Buffers) e
  OFL (as três fontes). Até a 1.1.0 só o repositório os trazia, e quem baixa o app recebe só o APK.
  A pasta `licenses/` da raiz passou para `app/src/main/assets/licenses/`.
- Limite de 20 minutos nas tarefas de teste, e os testes de tela deixam de estacionar a thread
  principal enquanto esperam: uma execução da suíte tinha ficado horas parada num teste.
- O CI roda num emulador os testes que precisam de um Android de verdade (Keystore e Argon2id
  nativo).

## [1.1.0] - 2026-11-29

Identidade visual nova, backup automático e correções de segurança. Os cofres e backups da 1.0.0
continuam abrindo: um cofre gravado por ela fica guardado nos testes como prova disso.

### Adicionado

- Identidade própria, o selo de jade: um disco de borda ondulada com uma fechadura, cercado por
  guilhochê (o desenho de linhas entrelaçadas das cédulas). "Sigilo" vem do latim *sigillum*, o
  pequeno selo que lacrava as cartas.
- Um selo de guilhochê para cada item, gerado a partir do nome (o mesmo nome dá sempre o mesmo
  desenho), no lugar dos avatares coloridos.
- Fontes Fraunces (títulos), Manrope (interface) e JetBrains Mono (senhas), dentro do app. A
  Fraunces é SIL OFL 1.1; o texto da licença está em `licenses/OFL-Fraunces.txt`.
- Barras de vidro fosco que flutuam sobre o conteúdo (biblioteca Haze 2.1.0, Apache 2.0),
  navegação em cápsula com o botão **Nova senha** ao lado e ação principal dos formulários presa
  ao pé da tela.
- Ícone do app, tela de abertura e imagens do README gerados por
  `scripts/generate_brand_assets.py` (precisa do Pillow).
- Backup automático: você escolhe um arquivo de destino uma vez e o app o regrava a cada mudança no
  cofre, com cerca de 2 segundos de atraso para juntar alterações. O app continua sem a permissão de
  internet; numa pasta do Google Drive, quem envia para a nuvem é o app do Drive.
- **Salvar uma cópia agora** e **Enviar para outro aparelho** (compartilhamento do Android, como o
  Quick Share).
- Abrir um arquivo de backup recebido com o Sigilo ("Abrir com"), para restaurar num aparelho novo.
- Avisos na tela inicial: nunca houve backup, há alterações fora do backup e o backup automático
  falhou.
- Permissão `HIDE_OVERLAY_WINDOWS`, que pede ao Android que nenhum outro app desenhe por cima das
  telas do Sigilo. O app passa a ter duas permissões (`USE_BIOMETRIC` e esta); continua sem
  `INTERNET`.

### Alterado

- Visual refeito com uma cor de marca (jade) sobre neutros. O âmbar sinaliza atenção e o vermelho,
  perigo. Os pares de texto e fundo foram medidos contra a WCAG 2.2 (4,5:1 para texto).
- A seção de backup dos Ajustes passa a se chamar **Backup e troca de aparelho**.
- Toda gravação de backup é lida de volta e comparada byte a byte antes de contar como backup. Se o
  provedor do destino não deixa reler, a gravação vale sem a conferência.
- A espera pelo provedor do destino é limitada a 90 segundos. Passado o limite, a tentativa conta
  como falha, com aviso na tela, e a gravação travada é abandonada: ela não prende mais a cópia
  manual nem os backups para outro destino.
- O nome sugerido para a cópia manual ganha a hora (`sigilo-backup-2026-11-29-1634.sgl`), para duas
  cópias no mesmo dia não colidirem.
- Com a fonte do sistema ampliada, as legendas do resumo e as opções dos seletores encolhem juntas
  em vez de aparecerem cortadas.
- As senhas antigas do item passam a pesar na nota de força da senha nova: "Senha@2025" depois de
  "Senha@2024" deixa de sair como forte.

### Corrigido

- Os avisos do app (backup salvo, falha de gravação, cofre recuperado da cópia anterior) nunca
  apareciam: eram apagados antes de serem exibidos.
- Revelar uma senha do histórico e apagar a de cima deixava a seguinte aparecer em claro, sem
  ninguém pedir.
- As telas de boas-vindas e de desbloqueio ficavam com letra preta no tema escuro, porque não
  definiam a cor do texto e o padrão do Compose é preto. A cor padrão agora vem do tema.
- Tocar duas vezes em Salvar durante a animação de saída cadastrava o item em dobro (ou fechava o
  app, na troca de senha).
- A biometria podia ser pedida duas vezes, e o aviso de "senha errada" se repetia a cada volta à
  tela de desbloqueio.
- A troca da senha mestra aceitava a mesma senha e mantinha o aviso de erro depois de corrigido.
- O botão **Nova senha** não tinha rótulo para leitores de tela.
- O gerador com "sem números" deixava passar os dígitos da própria palavra (`Rua123`).
- A senha antiga ia para o histórico com data final anterior à inicial quando o relógio do aparelho
  estava atrasado na hora da troca.
- Uma senha com metade de um emoji (o campo corta o texto em 128 caracteres) fazia a derivação da
  chave falhar e a tela mostrar "falha de armazenamento".

### Segurança

- Trocar a senha mestra: se o app morresse num instante exato, a cópia interna do cofre podia fazer
  a senha antiga voltar a valer no desbloqueio seguinte. A cópia antiga agora é apagada antes de o
  arquivo novo assumir o lugar, e toda gravação dela é atômica.
- Cofre ou backup gravado por uma versão mais nova do app deixa de ser tratado como corrompido (o
  que o trocaria pela cópia ou apagaria campos novos).
- Trancar ao apagar a tela não pode mais ser cancelado por outro evento. O prazo de bloqueio em
  segundo plano também é conferido por um relógio que conta o tempo com o aparelho dormindo.
- A limpeza da área de transferência sobrevive ao encerramento do app pelo Android: o prazo fica em
  disco (nunca o conteúdo) e há um alarme do sistema de reserva. Ela também não apaga o que você
  copiou depois em outro app, quando o Android deixa conferir.
- Chave biométrica: se o StrongBox (chip de segurança dedicado) falhar, a chave é refeita no TEE
  (ambiente seguro padrão do processador). Um texto cifrado corrompido desativa a biometria e pede
  a senha mestra, em vez de repetir o mesmo erro.
- Os buffers nativos do Argon2id, que guardavam a chave derivada fora da máquina virtual, passam a
  ser zerados.
- Um arquivo de backup recebido é tratado como entrada não confiável: só endereços `content://`,
  leitura limitada a 16 MiB e nada restaurado sem a senha mestra dele.

## [1.0.0] - 2026-11-29

Primeira versão.

### Adicionado

- Cofre local cifrado com AES-256-GCM e chave derivada da senha mestra por Argon2id.
- Itens com usuário, endereço, anotações, senha atual e histórico de todas as senhas anteriores.
- Validade por item, com destaque para o que está vencendo ou vencido.
- Troca de senha guiada, com aviso quando a senha nova repete uma já usada no item.
- Sugestões de senha aleatórias (quatro níveis de dificuldade) ou construídas sobre uma palavra,
  com trocadilhos.
- Medidor de força com tempo estimado de quebra, incluindo dicionários em português.
- Desbloqueio por senha mestra ou por biometria ligada ao Android Keystore.
- Bloqueio automático, bloqueio de capturas de tela e limpeza da área de transferência.
- Backup cifrado em arquivo e restauração no primeiro acesso.
- Temas claro e escuro.

[1.3.0]: https://github.com/DanielFreitasDev/sigilo/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/DanielFreitasDev/sigilo/compare/v1.1.0...v1.2.0
[1.1.0]: https://github.com/DanielFreitasDev/sigilo/compare/v1.0.0...v1.1.0
[1.0.0]: https://github.com/DanielFreitasDev/sigilo/releases/tag/v1.0.0
