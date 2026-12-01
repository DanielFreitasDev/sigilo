# Segurança do Sigilo

Este documento explica **como** o Sigilo protege as senhas e, com a mesma franqueza, **do que ele
não protege**. Os termos técnicos são explicados na primeira vez em que aparecem.

## O que o Sigilo promete

| Situação | O que acontece |
| --- | --- |
| Alguém copia os arquivos do app (backup do aparelho, root, celular roubado e desmontado) | Vê só bytes cifrados. Sem a senha mestra não há como ler nem o nome dos itens. |
| Alguém pega o celular desbloqueado, com o Sigilo trancado | Precisa da senha mestra ou da sua digital. Depois de 4 erros, cada novo erro impõe uma espera (30 s, 1 min, 5 min, 15 min, 30 min), medida por um relógio que não se altera mudando a hora do aparelho. |
| Um app malicioso tenta mandar o cofre pela internet | O Sigilo não tem a permissão `INTERNET`: o próprio Android impede qualquer conexão. |
| Alguém altera o arquivo do cofre | A abertura falha. Um único bit trocado é detectado. |
| O arquivo do cofre corrompe (falha de armazenamento) | A versão anterior, guardada a cada gravação, é usada automaticamente, e o app avisa. |
| O celular quebra, é perdido ou formatado | O backup cifrado restaura tudo em outro aparelho, desde que esteja em dia (veja "Backup"). O Android não avisa nenhum app antes de uma formatação. |
| Alguém cadastra uma digital nova no seu aparelho | O Android invalida a chave biométrica; o app volta a exigir a senha mestra. |
| Outro app desenha uma janela quase invisível sobre o Sigilo para induzir um toque | O app pede ao Android que nenhum outro app desenhe por cima das telas dele (`HIDE_OVERLAY_WINDOWS`). |
| O Android encerra o Sigilo enquanto você cola a senha em outro app | O prazo de limpeza da área de transferência está guardado em disco e há um alarme do sistema de reserva: a senha não fica copiada indefinidamente. |
| A tela apaga com o cofre aberto | O cofre tranca na hora. Nenhum outro evento cancela esse pedido, nem uma abertura que estivesse em andamento. |
| Alguém pega o celular com o cofre aberto | Vê o que está na tela, mas não sai dali com um jeito próprio de voltar nem com uma cópia do cofre: ativar a biometria, liberar capturas de tela, ligar o backup automático, salvar uma cópia e enviar o cofre para outro aparelho pedem a senha mestra. |
| Alguém tenta "desfazer" no campo de senha (Ctrl+Z num teclado físico) | Nada volta. Campos de senha não guardam histórico de edição, e a senha usada é apagada junto com ele. |
| Alguém entrega a você um arquivo de backup fabricado | Do arquivo só se aproveita o conteúdo, e só depois de conferido. O cofre restaurado ganha chave, sal e custo de derivação próprios. |

## Do que ele não protege

- **Aparelho comprometido enquanto o cofre está aberto.** Com o cofre aberto, as senhas estão na
  memória do app. Um malware com acesso de root, ou um serviço de acessibilidade que você tenha
  autorizado, pode ler o que está na tela. Nenhum gerenciador de senhas resolve isso.
- **Senha mestra fraca ou esquecida.** A senha mestra é a raiz de tudo. Não existe recuperação: sem
  ela (e sem backup aberto por ela) os dados estão perdidos. Uma senha mestra nova precisa ter no
  mínimo 15 caracteres e nota "Forte". Os 15 caracteres são o mínimo que o NIST (o instituto de
  padrões dos EUA, na norma SP 800-63B-4) pede para uma senha usada sozinha, sem segundo fator. Até a
  1.1.0 o mínimo era 10; um cofre criado com essa regra continua abrindo, e vale a pena trocar a
  senha mestra por uma mais longa.
- **Senha copiada.** Ao copiar, a senha fica na área de transferência até a limpeza automática
  (30 s por padrão). O app marca o conteúdo como sensível, mas outro app em primeiro plano pode lê-lo
  nesse intervalo. Se o app foi encerrado, a limpeza depende do alarme de reserva, que é inexato e
  pode atrasar. Quando o Android não deixa o app conferir o que está copiado, ele limpa mesmo assim.
  Três casos ficam de fora. Se você mesmo mandar o Android **forçar a parada** do app logo depois de
  copiar, o Android cancela também o alarme, e a senha fica copiada até o Sigilo ser aberto de novo.
  No Android 12 a marca de "conteúdo sensível" ainda não existe: o histórico de cópias do teclado
  pode guardar a senha. E em **aparelhos Samsung**, também nas versões novas do Android, o sistema
  guarda tudo o que é copiado num histórico próprio, o que aparece no teclado da Samsung em "Área
  de transferência", sem prazo para sumir. A limpeza do Sigilo apaga a cópia atual, mas não alcança
  esse histórico, e o Android não dá a um app comum como apagar um item dele. Num Samsung o app
  avisa disso a cada cópia; apague a senha pelo próprio teclado depois de colar, ou leia a senha na
  tela e digite em vez de copiar.
- **Backup fora do aparelho.** O backup é cifrado, não escondido. Quem pegar o arquivo (uma pasta do
  Drive, um pendrive, um e-mail) pode tentar adivinhar a senha mestra no computador dele, sem limite
  de tentativas. O Argon2id encarece cada palpite, mas uma senha mestra fraca perde. Além disso,
  trocar a senha mestra não alcança as cópias que já saíram: elas continuam abrindo com a senha
  antiga.
- **Backup desatualizado.** O app só protege o que já foi gravado. Alterações feitas depois do último
  backup somem numa formatação. O backup automático guarda só a versão mais recente: se você apagar
  um item por engano, o arquivo passa a refletir isso em seguida.
- **Restaurar num aparelho que já tem cofre.** Só funciona num Sigilo sem cofre. Quem já tem um cofre
  precisa limpar os dados do app antes, o que apaga o que estava lá.
- **Memória.** Chaves são zeradas ao trancar, e o conteúdo do cofre em claro é zerado assim que é
  cifrado ou lido. Mas com o cofre aberto as senhas dos itens ficam em textos comuns da máquina
  virtual do Android, que não dá para apagar: eles somem na coleta de lixo. É um limite da
  plataforma.
- **Nome de usuário.** O nome que você informa para a saudação ("Olá, ...") fica em claro nas
  preferências do app, porque aparece na tela de desbloqueio, antes de o cofre abrir. Não ponha ali
  nada que precise de segredo.
- **Arquivo do cofre trocado por uma versão antiga dele mesmo.** O cofre detecta qualquer alteração,
  mas não tem como saber que um arquivo íntegro e mais antigo foi posto no lugar do atual. Fazer isso
  exige acesso de root aos arquivos do app.

## Como funciona

### As chaves

```
senha mestra ──Argon2id──▶ chave da senha ──abre──▶ chave do cofre ──abre──▶ conteúdo
   (você)      (lento de                              (32 bytes               (itens, senhas,
               propósito)                              aleatórios)             históricos)
                                                           ▲
              digital ──Android Keystore── chave biométrica ┘
```

- **Argon2id** é uma função de derivação de chave: transforma a senha em chave gastando, de
  propósito, muita memória e tempo. O Sigilo usa 64 MiB, 3 iterações e 4 faixas paralelas (a segunda
  configuração recomendada pela RFC 9106). Para você isso custa uma fração de segundo por
  desbloqueio; para quem tenta adivinhar a senha, cada palpite custa o mesmo, o que inviabiliza
  testar bilhões de combinações.
- A **chave do cofre** é aleatória e é ela que cifra o conteúdo. A senha mestra só serve para abrir
  essa chave. Por isso a biometria consegue abrir o cofre sem nunca conhecer a senha mestra.
- **AES-256-GCM** cifra e autentica ao mesmo tempo: além de esconder o conteúdo, detecta qualquer
  alteração. O cabeçalho do arquivo entra na autenticação, então trocar os parâmetros também
  invalida o arquivo.
- Trocar a senha mestra gera também uma **chave do cofre nova** e regrava a cópia de segurança
  interna: quem tivesse copiado o arquivo antigo e descoberto a senha antiga não lê as versões
  futuras, e nada no aparelho continua abrindo com a senha antiga. A cópia interna antiga é apagada
  **antes** de o arquivo novo assumir o lugar. Na 1.0.0 a ordem era a inversa: se o app morresse
  entre os dois passos, a cópia antiga continuava abrindo com a senha antiga e o desbloqueio seguinte
  desfazia a troca. A 1.1.0 corrige isso, e um teste reproduz a morte do app nesse instante.
- A chave derivada pelo Argon2id passa por memória nativa (fora da máquina virtual); os buffers
  dessa resposta são zerados assim que a chave é copiada.

### O arquivo

O cofre é um único arquivo (`vault.sgl`), usado também como backup:

```
"SGLV" | versão | parâmetros do Argon2id | sal | chave do cofre cifrada | conteúdo cifrado
```

Um arquivo gravado por uma versão **mais nova** do app (cofre ou backup) deixa de ser tratado como
corrompido: o app diz que ele é de uma versão mais nova e não o troca pela cópia nem apaga campos que
não conhece. A única exceção é o byte de versão do cabeçalho, lido antes de qualquer verificação:
nele, um bit trocado pelo armazenamento se parece com "versão nova", e só a cópia desempata. O
arquivo `core/src/test/resources/fixtures/vault-1.0.0.sgl`, gravado pela 1.0.0, prova nos testes que
as versões novas continuam abrindo o que a antiga gravou.

Nada do conteúdo fica em claro: nome dos itens, usuários, anotações e senhas vão todos dentro da
parte cifrada. A gravação é **atômica** (ou a versão nova fica inteira, ou a antiga continua
intacta) e a versão anterior é mantida em `vault.bak`.

A cópia `vault.bak` recebe um tratamento diferente em cada situação, e os testes matam o processo no
instante anterior à troca do arquivo em cada uma:

- no dia a dia, o arquivo que está sendo substituído vira a cópia;
- na troca de senha mestra e na restauração, a cópia antiga é apagada **antes** (ela abriria com a
  senha antiga) e regravada igual ao arquivo novo;
- na recuperação (o arquivo principal está danificado), a cópia **não é tocada**: ela é a única
  versão boa até o principal ser substituído. Até a 1.1.0 ela era apagada antes, e uma queda do app
  nesse instante perdia o cofre inteiro.

Uma cópia que não seja deste cofre (sobra de uma troca de senha mestra interrompida na 1.0.0) é
substituída na primeira abertura.

### A biometria

Não é um "se a digital bater, libera". Uma chave AES é criada dentro do **Android Keystore** e
configurada para só funcionar logo depois de uma digital válida (classe "forte" do Android), a cada
uso. Essa chave cifra a chave do cofre. Sem uma digital cadastrada no aparelho, nem com os arquivos
do app copiados dá para recuperar a chave do cofre.

"Uma digital cadastrada no aparelho", e não "a sua": o Android não diz ao app de quem é o dedo.
Qualquer digital cadastrada abre o cofre. Por isso duas travas: cadastrar uma digital nova invalida
a chave (o app volta a pedir a senha mestra), e **ativar a biometria pede a senha mestra**. Sem a
segunda, quem pegasse o celular com o cofre aberto e soubesse o PIN do aparelho cadastraria a
própria digital, religaria a biometria e passaria a abrir o cofre quando quisesse.

O pedido de biometria exige um toque de confirmação. Com a digital, o toque já é o gesto. Num
aparelho com reconhecimento de rosto de classe forte, isso impede o cofre de abrir só porque você
olhou para a tela.

A chave vai para o **StrongBox**, o chip de segurança dedicado (como o Knox Vault dos Galaxy), quando
o aparelho anuncia que tem um. Se o chip falhar ao criar ou ao usar a chave, o app refaz no **TEE**,
o ambiente seguro padrão do processador. O StrongBox é um chip separado; o TEE é uma área protegida
do próprio processador. Se o texto cifrado guardado estiver corrompido, a biometria é desativada e o
app pede a senha mestra.

### Bloqueio e área de transferência

- O cofre tranca sozinho ao ficar em segundo plano (1 minuto por padrão) e na hora quando a tela
  apaga. Trancar zera a chave em memória e desmonta todas as telas com dados.
- Do instante em que o app sai da frente até a decisão de trancar, o conteúdo do cofre fica
  coberto: não é desenhado, não recebe toque e não aparece para leitores de tela. Quem volta dentro
  do prazo retoma de onde parou; quem volta depois só vê a tela de desbloqueio. Ao trancar, a tela do
  cofre some no primeiro quadro, sem esmaecer. Diálogos e folhas (as senhas sugeridas, a confirmação
  de apagar, o pedido da senha mestra) são janelas à parte no Android, que a cobertura não alcança:
  eles deixam de existir enquanto o cofre está coberto e voltam com ele.
- Um pedido de trancar que chega no meio de uma abertura (a tela apagando enquanto a chave é
  derivada, ou com o pedido de digital aberto) vale: o cofre continua trancado.
- Depois de 4 senhas erradas, cada novo erro impõe uma espera. A espera é conferida na mesma
  gravação em disco que conta a tentativa, então fechar o app, reiniciar o aparelho ou mudar a hora
  não a encurta. A mesma contagem vale para a tela de desbloqueio, para a troca de senha mestra e
  para os ajustes que pedem a senha mestra; nesses dois últimos, estourar o limite tranca o cofre.
- O pedido de trancar ao apagar a tela não pode ser cancelado por outro evento. Na 1.0.0 ele dividia
  uma variável com o temporizador do segundo plano, e uma operação longa do cofre podia deixá-lo
  aberto com a tela apagada.
- O prazo do segundo plano é conferido de dois jeitos: por um temporizador e, na volta ao app, por
  um relógio que continua contando com o aparelho dormindo. O temporizador para no sono profundo e
  some se o Android congelar o processo. Depois de uma reinicialização do aparelho, o prazo conta
  como vencido.
- Ao copiar uma senha, o app marca o conteúdo como sensível e guarda em disco **o prazo** da limpeza
  (nunca o conteúdo). O prazo é conferido ao abrir o processo e a cada volta ao app, e um alarme do
  sistema serve de reserva. A limpeza não apaga o que você copiou depois em outro app, quando o
  Android deixa o app conferir isso.

### Permissões e componentes

| Permissão | Para que serve |
| --- | --- |
| `USE_BIOMETRIC` | Pedir a digital. |
| `HIDE_OVERLAY_WINDOWS` | Pedir ao Android que nenhum outro app desenhe por cima das telas do Sigilo. |

São as duas únicas permissões do sistema. Não existe `INTERNET`. O receptor do alarme de limpeza e o
provedor de arquivos do compartilhamento não são exportados: outro app não os aciona por conta
própria.

Quem inspecionar o APK vai ver uma terceira linha, `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. Não é
uma permissão do Android: é uma marca interna que a biblioteca AndroidX cria para que só o próprio
app fale com os receptores dele. Ela não dá acesso a nada do aparelho.

### Outras proteções

- Capturas de tela são bloqueadas. Dá para liberar nos Ajustes, com a senha mestra. A prévia na
  lista de apps recentes fica escondida em qualquer caso a partir do Android 13; no Android 12, que
  não tem essa opção separada, ela segue o bloqueio de capturas.
- O teclado é avisado para não aprender nada do que é digitado no app (a marca "sem aprendizado
  personalizado"): nome dos itens, usuário, anotações, busca e a palavra do gerador. Respeitar o
  aviso depende do teclado; os principais respeitam.
- Campos de senha não têm histórico de "desfazer". Um campo de texto comum guarda cada edição para
  o atalho Ctrl+Z, e apagar o texto é só mais uma edição: até a 1.1.0, desfazer no campo vazio da
  tela de desbloqueio devolvia a senha mestra digitada da última vez.
- Uma senha revelada, guardada no cofre ou sendo digitada num campo (a senha mestra inclusive),
  volta a ficar oculta sozinha em 30 segundos e vai marcada como dado sensível
  (do Android 14 em diante, um texto assim só é entregue a ferramentas de acessibilidade de verdade).
- O app fica fora do preenchimento automático e da captura de conteúdo do Android, e fora do backup
  automático do Google (`allowBackup` desligado). O backup do Sigilo é só o arquivo descrito abaixo.
- Campos de senha entregam bolinhas, e não o texto, aos serviços de acessibilidade e ao
  preenchimento automático do Android enquanto estão ocultos.
- O gerador usa a fonte de aleatoriedade criptográfica do sistema (`SecureRandom`) e trabalha só no
  aparelho: nenhuma palavra ou senha sai dele. Veja "Sobre o gerador", mais abaixo.

## Backup

O backup é o próprio `vault.sgl`, cifrado, e só abre com a senha mestra que valia quando foi feito.
O app tem três caminhos, todos em **Ajustes**:

- **Backup automático.** Você escolhe um arquivo de destino uma vez, pelo seletor de arquivos do
  Android, e o app guarda a permissão de gravar nele. A cada mudança no cofre, depois de cerca de 2
  segundos sem novas mudanças, o app regrava o arquivo. O app não ganha acesso à internet com isso:
  se o destino estiver numa pasta do Google Drive, quem envia para a nuvem é o app do Drive. Ligar o
  backup automático (ou trocar o destino) pede a senha mestra: daí em diante o cofre, cifrado, sai
  do aparelho sozinho, e ninguém além do dono deve decidir para onde.
- **O cofre só sai do app com a senha mestra.** Vale para as três saídas (o backup automático, a
  cópia manual e o envio), mesmo com o cofre aberto e mesmo indo cifrado. Fora do app o arquivo não
  tem freio de tentativas e abre para sempre com a senha do dia em que saiu: quem o levasse hoje e
  descobrisse a senha depois teria o cofre sem precisar do celular.
- **Salvar uma cópia agora.** Exportação manual, com a mesma conferência. Pede a senha mestra.
- **Enviar para outro aparelho.** Pede a senha mestra. O app faz uma cópia temporária na pasta de cache dele e entrega
  ao compartilhamento do Android com permissão **só de leitura, só daquele arquivo e só para quem
  recebe**. A cópia é apagada quando o cofre muda. Enviar **não** conta como backup, porque o app
  não sabe se o arquivo chegou.

Limites do backup automático, ditos com franqueza:

- Cada gravação é lida de volta e comparada byte a byte, e só então conta como backup. Se o provedor
  do destino se recusa a abrir o arquivo para leitura, a gravação vale sem essa conferência. Se a
  releitura responde que o arquivo não existe, ou cai no meio, a gravação conta como falha.
- O destino pertence a outro app, que pode falhar de qualquer jeito. Toda chamada a ele tem limite
  de tempo, e qualquer erro vira falha registrada e avisada: o backup automático não para em
  silêncio.
- Ao abrir o app e em **Tentar de novo**, o destino é relido mesmo sem mudança no cofre. Se o
  arquivo sumiu ou foi alterado por fora, o app tenta regravá-lo e, não conseguindo, avisa. Se não
  der para ler agora (sem rede, por exemplo), nada muda: regravar às cegas poria em risco um backup
  que pode estar bom.
- A gravação substitui o arquivo no lugar, sem versão anterior. Se ela falhar no meio, o destino pode
  ficar com um arquivo incompleto até a próxima tentativa. O app registra a falha e a tela inicial
  avisa, mas até lá a cópia de fora não serve. A tentativa seguinte acontece na próxima mudança no
  cofre, na próxima abertura do app ou ao tocar em **Tentar de novo**.
- Se o provedor travar (a nuvem sem resposta, por exemplo), a espera acaba em 90 segundos e a
  tentativa conta como falha. A gravação travada é abandonada, porque o Android não deixa
  interrompê-la. Enquanto ela não terminar, nada novo vai para aquele mesmo destino: ao destravar,
  ela poria conteúdo antigo por cima do novo. A cópia manual para outro arquivo continua
  funcionando.
- A tela inicial avisa quando nunca houve backup, quando há alterações fora do backup e quando o
  automático falhou. Esse estado vale também com o cofre trancado.
- O Android não avisa nenhum app antes de uma formatação: o aviso da tela inicial é a defesa.

### Abrir um arquivo recebido

O Sigilo aparece em "Abrir com" para arquivos recebidos (Quick Share, e-mail, gerenciador de
arquivos). O filtro é pelo tipo do arquivo, e são dois: "dados binários" genéricos, que é como o
próprio Sigilo envia o backup, e o tipo que o Android atribui à extensão `.sgl` (a de um formato
antigo de editor de texto), que é o que o gerenciador de arquivos informa. Até a 1.1.0 só o primeiro
era aceito, e tocar no arquivo no gerenciador não oferecia o Sigilo. Qualquer app pode mandar um
arquivo desses tipos, então o app trata o arquivo como **entrada não confiável**, igual a qualquer
backup:

- só endereços `content://` são aceitos, e o app guarda só o endereço; quem lê o arquivo é a tela de
  primeiro acesso;
- a leitura para em 16 MiB, para um arquivo enorme não derrubar o app;
- nada é restaurado sem a senha mestra do próprio arquivo, e um arquivo que não é do Sigilo, está
  corrompido ou é de uma versão mais nova só gera uma mensagem de erro;
- se o aparelho já tem um cofre, o arquivo é ignorado e o app explica por quê. Restaurar nunca
  sobrescreve um cofre existente;
- do arquivo só se aproveita o conteúdo. O cofre gravado no aparelho nasce com sal, custo de
  derivação e chave do cofre próprios, como um cofre novo; a senha mestra continua sendo a do
  backup. Um arquivo fabricado não consegue deixar o cofre com o custo de derivação mínimo nem com
  uma chave que outra pessoa conhece;
- o conteúdo é conferido antes de ser gravado: um item sem identificador, sem nome, sem senha ou
  com validade fora da faixa (coisas que o app nunca grava) faz o arquivo inteiro ser recusado;
- uma senha digitada em outro passo do primeiro acesso é apagada quando um arquivo chega.

O cofre que já está no aparelho nunca é recusado por conteúdo: deixar o dono sem acesso seria pior
que qualquer valor estranho, e as telas e os cálculos aguentam esses valores.

## De onde vem o que entra no app

Um cofre também pode ser atacado por dentro: por uma biblioteca adulterada, por uma ferramenta de
build trocada ou por um APK que não é o que o projeto publicou.

- **Dependências conferidas.** O arquivo `gradle/verification-metadata.xml` lista o SHA-256 (a
  "impressão digital" do conteúdo) de cada biblioteca e plugin que o build usa. O Gradle recusa
  qualquer artefato que não esteja na lista ou que não confira. Só entram versões estáveis: as
  bibliotecas vêm de dois repositórios (Google e Maven Central) e os plugins de build, desses dois e
  do portal de plugins do Gradle. Um teste barra versões alfa, beta ou RC. A lista foi gerada a
  partir do que já tinha sido baixado nesta máquina: ela impede que um artefato mude dali em diante,
  mas não prova que o primeiro download estava íntegro (as assinaturas dos autores não são
  conferidas).
- **Ferramenta de build conferida.** O `gradle-wrapper.jar` é o oficial da versão em uso, e o CI
  confere isso a cada execução.
- **CI.** As actions do GitHub são fixadas pelo commit, não por uma etiqueta que pode ser movida, e
  rodam só com permissão de leitura. Um passo lê as permissões do APK de release já compilado e
  reprova qualquer uma além das duas do app: é o que impede `INTERNET` de entrar por uma biblioteca.
  Um segundo job roda num emulador os testes que precisam de um Android de verdade: o Keystore e a
  comparação do Argon2id nativo, que deriva a chave do cofre, com a implementação de referência. Os
  de biometria ficam de fora dele, porque o emulador do CI não tem digital cadastrada.
- **APK publicado.** O APK é montado e assinado na máquina do mantenedor, com uma chave que não fica
  no repositório. A página de cada release traz o SHA-256 do arquivo e a impressão digital do
  certificado, que é a mesma desde a 1.0.0. A partir da 1.2.0 a assinatura usa o esquema v3 do
  Android, que permite trocar a chave no futuro sem desinstalar o app.
- **Sem segredos no repositório.** O histórico inteiro foi varrido (gitleaks e trufflehog) e não há
  chave, senha nem token. A varredura de segredos do GitHub está ligada.

O que isso não cobre: o APK não é reproduzível byte a byte (o README explica por quê), então conferir
o SHA-256 publicado prova que você baixou o arquivo da release, não que ele saiu daquele código. E o
Robolectric, usado só nos testes, baixa a imagem do Android por fora dessa conferência.

## Riscos conhecidos e aceitos

A auditoria de 29/11/2026 (registro em [AUDITORIA.md](AUDITORIA.md)) deixou estes pontos sem
correção, de propósito:

- **O AES-GCM não "se compromete" com a chave.** Dá para fabricar um arquivo cuja chave embrulhada
  abre com até três senhas diferentes. Não há como explorar isso aqui (o campo tem tamanho fixo, cada
  palpite custa uma derivação Argon2id e o app não tem rede para responder a ninguém), e corrigir
  exige uma versão nova do formato do arquivo. Fica para quando o formato mudar por outro motivo.
- **O custo de derivação de um cofre existente não sobe sozinho.** Todos os cofres criados até hoje
  usam o custo padrão (64 MiB, 3 iterações). Se o padrão subir numa versão futura, será preciso
  regravar a chave embrulhada na abertura.
- **O backup automático substitui o arquivo no lugar.** O seletor do Android dá permissão para um
  arquivo só, então não há como manter a versão anterior ao lado. Uma gravação que falha no meio
  deixa o destino incompleto até a próxima tentativa, e o app avisa.
- **O medidor de força pode demorar segundos** com senhas longas feitas quase só de números e
  símbolos que imitam letras. Ele roda fora da tela, não trava o app, e as senhas do próprio gerador
  não caem nesse caso.

## Sobre a medida de força

A nota e o "tempo para quebrar" vêm do [zxcvbn](https://github.com/dropbox/zxcvbn), que estima
quantas tentativas um atacante esperto precisaria: ele conhece palavras de dicionário (inclusive em
português), nomes, datas, sequências de teclado e trocadilhos como "@" no lugar de "a".

O tempo mostrado supõe o cenário **offline contra um sistema bem protegido** (10 mil tentativas por
segundo). A nota deriva desse mesmo tempo: menos de 1 minuto é "Muito fraca"; menos de 1 dia,
"Fraca"; menos de 1 ano, "Razoável"; menos de 100 anos, "Forte"; acima disso, "Excelente".

Senhas construídas em cima de uma palavra ou nome são medidas **supondo que o atacante conhece a
palavra**. A força delas vem do trecho aleatório acrescentado, e por isso tiram nota menor que uma
senha totalmente aleatória do mesmo tamanho.

As sugestões com palavras do gerador têm ainda um **teto**: a entropia da receita, isto é, quantas
senhas diferentes aquele modo, com aquelas opções, consegue produzir. Quem conhece o método (e ele é
público, está neste repositório) não precisa de mais tentativas do que isso, por mais que a senha
pareça complicada. `MontanhaVerde!29` tem maiúscula, minúscula, número e símbolo, e mesmo assim sai
de uma receita com cerca de 30 bits: menos de um dia. O medidor continua podendo achar um caminho
mais curto que o teto (uma palavra muito comum, por exemplo), e vale sempre o menor dos dois.

Ao lado do tempo, as sugestões com palavras mostram a mesma estimativa em **bits**: cada bit a mais
dobra o trabalho de quem ataca. No modo aleatório os bits não aparecem, porque o medidor é
pessimista de propósito com caracteres sorteados (conta 10 possibilidades por caractere, quando são
mais de 70), e o número ficaria abaixo da entropia real, que está na tabela de "Sobre o gerador".

O medidor também conhece a lista de palavras do gerador. Sem isso, uma palavra da lista que não
está nos outros dicionários seria medida como letras aleatórias quando a senha fosse digitada à mão
ou vista depois, no detalhe do item.

## Sobre o gerador

Tudo é sorteado no aparelho, com a fonte criptográfica do sistema, e toda escolha é feita entre
opções com a mesma chance. No modo aleatório, toda senha que cumpre a receita (o tamanho e ao menos
um caractere de cada tipo pedido) tem exatamente a mesma chance de sair. Até a 1.2.0 o app garantia
um caractere de cada tipo, completava com qualquer um e embaralhava, o que dava mais chance às
senhas com os tipos bem distribuídos; a diferença não chegava a enfraquecer uma senha, mas não era
"sem viés".

A entropia de cada receita, em bits (log2 do número de senhas que ela pode produzir):

| Modo | Fácil | Média | Difícil | Extrema |
| --- | --- | --- | --- | --- |
| Aleatória | 69 | 99 | 124 | 199 |
| Memorável (palavras curtas e dois dígitos) | 28 | 39 | 50 | 61 |
| Natural (frase com sentido, símbolo e dígitos), no mínimo | 28 | 35 | 40 | 47 |
| Híbrida (frase com trocas, pontos e dígitos), no mínimo | 28 | 31 | 40 | 46 |
| Frase-senha (3, 4, 5 e 6 palavras da lista inteira) | 36 | 48 | 61 | 73 |

No Natural e no Híbrido o número varia de uma frase para outra, porque alguns moldes têm mais
palavras possíveis que outros. A tabela dá o pior caso, calculado a partir do tamanho das listas, e
não o menor de algumas amostras; as trocas de letras e a maiúscula sorteada não entram nele (somam
alguns bits a mais, mas com palavras curtas e poucas letras trocáveis podem somar quase nada). Um
teste confere esta tabela contra o código.

No modo Personalizada a palavra é do usuário e não conta, nem as trocas de letras feitas nela: a
entropia é só a do reforço sorteado, e a nota vem do medidor, supondo a palavra conhecida.

Limites que valem a pena conhecer:

- **Trocar letras por números e símbolos quase não soma força.** Os programas de quebra de senha
  conhecem "@" por "a" e "3" por "e". O gerador conta só o que a escolha de quais letras trocar
  acrescenta, que são poucos bits.
- **A posição sorteada dos números não entra na conta.** No estilo "posição variada" o gerador
  sorteia se os números vão no início, no fim, em volta ou no meio, mas não soma esses bits: em
  alguns casos a mesma senha pode ser lida de dois jeitos, e contar a escolha prometeria força que
  a senha não tem. A estimativa fica um pouco pessimista, que é o lado seguro do erro.
- **A conta é exata enquanto a senha mostra onde cada palavra começa**, pela inicial maiúscula ou
  por um separador. Com as palavras emendadas sem nada que as separe (só minúsculas ou só
  maiúsculas, e sem separador), duas listas de palavras diferentes podem formar o mesmo texto
  ("pintora" + "travessa" e "pintor" + "atravessa"), e nesses casos a entropia informada fica um ou
  dois bits acima da real. Acontece com menos de uma em dez mil combinações; os testes medem.
- **A lista de palavras é pública e tem pouco mais de 4.700 palavras.** É isso que a conta supõe.
  Uma frase-senha não é forte por ter palavras raras, e sim por ter várias sorteadas de forma
  independente.
- **As senhas saem sem acento** ("café" vira "cafe"), porque muitos sistemas recusam ou gravam
  errado caracteres fora do ASCII.

## Por que não há sincronização em nuvem

Dá para sincronizar com segurança (cifrando no aparelho antes de enviar), mas um servidor é mais uma
peça para manter e atacar, e exigiria dar ao app acesso à internet. O backup cifrado em arquivo
entrega a recuperação de desastre sem nada disso: ele só abre com a senha mestra, então pode ficar
em qualquer lugar (computador, pendrive, uma pasta que o app do seu provedor sincronize).

## O que foi e o que não foi validado

Tudo foi validado em emulador (Android 16) e nos testes automatizados. A atualização também: a
1.0.0 foi instalada do zero, ganhou um cofre com histórico e biometria, e a 1.1.0 foi instalada por
cima. O cofre abriu com a digital e com a senha mestra, com o histórico intacto. A 1.2.0 passou pelo
mesmo teste sobre a 1.1.0 publicada.

No aparelho real, ainda falta conferir:

- o chip StrongBox. A reserva para o TEE tem teste, mas não foi exercitada num chip que falhe de
  verdade. O emulador não tem hardware seguro: nele o Keystore guarda a chave em software;
- o Google Drive como destino do backup automático;
- a instalação de um APK com assinatura v3 por cima de um v2 (no emulador funcionou) e o "Abrir com"
  no gerenciador de arquivos da fabricante do aparelho;
- o vidro fosco e as animações na tela e no processador do aparelho.
