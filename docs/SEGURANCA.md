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
| A tela apaga com o cofre aberto | O cofre tranca na hora. Nenhum outro evento cancela esse pedido. |

## Do que ele não protege

- **Aparelho comprometido enquanto o cofre está aberto.** Com o cofre aberto, as senhas estão na
  memória do app. Um malware com acesso de root, ou um serviço de acessibilidade que você tenha
  autorizado, pode ler o que está na tela. Nenhum gerenciador de senhas resolve isso.
- **Senha mestra fraca ou esquecida.** A senha mestra é a raiz de tudo. Não existe recuperação: sem
  ela (e sem backup aberto por ela) os dados estão perdidos. O app exige no mínimo 10 caracteres e
  nota "Forte".
- **Senha copiada.** Ao copiar, a senha fica na área de transferência até a limpeza automática
  (30 s por padrão). O app marca o conteúdo como sensível, mas outro app em primeiro plano pode lê-lo
  nesse intervalo. Se o app foi encerrado, a limpeza depende do alarme de reserva, que é inexato e
  pode atrasar. Quando o Android não deixa o app conferir o que está copiado, ele limpa mesmo assim.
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
- **Memória.** Chaves são zeradas ao trancar, mas a máquina virtual do Android pode manter cópias
  de textos (as senhas digitadas, por exemplo) até a coleta de lixo. É um limite da plataforma.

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

### A biometria

Não é um "se a digital bater, libera". Uma chave AES é criada dentro do **Android Keystore** e
configurada para só funcionar logo depois de uma digital válida (classe "forte" do Android). Essa
chave cifra a chave do cofre. Sem o dedo do dono, nem com os arquivos do app copiados dá para
recuperar a chave do cofre.

A chave vai para o **StrongBox**, o chip de segurança dedicado (como o Knox Vault dos Galaxy), quando
o aparelho anuncia que tem um. Se o chip falhar ao criar ou ao usar a chave, o app refaz no **TEE**,
o ambiente seguro padrão do processador. O StrongBox é um chip separado; o TEE é uma área protegida
do próprio processador. Se o texto cifrado guardado estiver corrompido, a biometria é desativada e o
app pede a senha mestra.

### Bloqueio e área de transferência

- O cofre tranca sozinho ao ficar em segundo plano (1 minuto por padrão) e na hora quando a tela
  apaga. Trancar zera a chave em memória e desmonta todas as telas com dados.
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

- Capturas de tela e a prévia na lista de apps recentes são bloqueadas (ajustável).
- O app fica fora do preenchimento automático e da captura de conteúdo do Android, e fora do backup
  automático do Google (`allowBackup` desligado). O backup do Sigilo é só o arquivo descrito abaixo.
- Campos de senha entregam bolinhas, e não o texto, aos serviços de acessibilidade enquanto estão
  ocultos.
- O gerador usa a fonte de aleatoriedade criptográfica do sistema (`SecureRandom`).

## Backup

O backup é o próprio `vault.sgl`, cifrado, e só abre com a senha mestra que valia quando foi feito.
O app tem três caminhos, todos em **Ajustes**:

- **Backup automático.** Você escolhe um arquivo de destino uma vez, pelo seletor de arquivos do
  Android, e o app guarda a permissão de gravar nele. A cada mudança no cofre, depois de cerca de 2
  segundos sem novas mudanças, o app regrava o arquivo. O app não ganha acesso à internet com isso:
  se o destino estiver numa pasta do Google Drive, quem envia para a nuvem é o app do Drive.
- **Salvar uma cópia agora.** Exportação manual, com a mesma conferência.
- **Enviar para outro aparelho.** O app faz uma cópia temporária na pasta de cache dele e entrega
  ao compartilhamento do Android com permissão **só de leitura, só daquele arquivo e só para quem
  recebe**. A cópia é apagada quando o cofre muda. Enviar **não** conta como backup, porque o app
  não sabe se o arquivo chegou.

Limites do backup automático, ditos com franqueza:

- Cada gravação é lida de volta e comparada byte a byte, e só então conta como backup. Se o provedor
  do destino não deixa reler, a gravação vale sem essa conferência. Se a releitura responde que o
  arquivo não existe, a gravação conta como falha.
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
arquivos). O Android não conhece a extensão `.sgl`, então o arquivo chega como "dados binários" e o
filtro é por esse tipo. Por isso o app trata o arquivo como **entrada não confiável**, igual a
qualquer backup:

- só endereços `content://` são aceitos, e o app guarda só o endereço; quem lê o arquivo é a tela de
  primeiro acesso;
- a leitura para em 16 MiB, para um arquivo enorme não derrubar o app;
- nada é restaurado sem a senha mestra do próprio arquivo, e um arquivo que não é do Sigilo, está
  corrompido ou é de uma versão mais nova só gera uma mensagem de erro;
- se o aparelho já tem um cofre, o arquivo é ignorado e o app explica por quê. Restaurar nunca
  sobrescreve um cofre existente.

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

## Por que não há sincronização em nuvem

Dá para sincronizar com segurança (cifrando no aparelho antes de enviar), mas um servidor é mais uma
peça para manter e atacar, e exigiria dar ao app acesso à internet. O backup cifrado em arquivo
entrega a recuperação de desastre sem nada disso: ele só abre com a senha mestra, então pode ficar
em qualquer lugar (computador, pendrive, uma pasta que o app do seu provedor sincronize).

## O que foi e o que não foi validado

Tudo foi validado em emulador (Android 16) e nos testes automatizados. A atualização também: a
1.0.0 foi instalada do zero, ganhou um cofre com histórico e biometria, e a 1.1.0 foi instalada por
cima. O cofre abriu com a digital e com a senha mestra, com o histórico intacto.

No aparelho real, ainda falta conferir três coisas:

- o chip StrongBox. A reserva para o TEE tem teste, mas não foi exercitada num chip que falhe de
  verdade. O emulador não tem hardware seguro: nele o Keystore guarda a chave em software;
- o Google Drive como destino do backup automático;
- o vidro fosco e as animações na tela e no processador do aparelho.
