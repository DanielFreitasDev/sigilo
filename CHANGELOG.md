# Mudanças

O formato segue o [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/) e as versões seguem o
[Versionamento Semântico](https://semver.org/lang/pt-BR/).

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

[1.1.0]: https://github.com/DanielFreitasDev/sigilo/compare/v1.0.0...v1.1.0
[1.0.0]: https://github.com/DanielFreitasDev/sigilo/releases/tag/v1.0.0
