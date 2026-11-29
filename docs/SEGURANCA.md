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
| O celular quebra ou é perdido | O backup cifrado exportado nos Ajustes restaura tudo em outro aparelho. |
| Alguém cadastra uma digital nova no seu aparelho | O Android invalida a chave biométrica; o app volta a exigir a senha mestra. |

## Do que ele não protege

- **Aparelho comprometido enquanto o cofre está aberto.** Com o cofre aberto, as senhas estão na
  memória do app. Um malware com acesso de root, ou um serviço de acessibilidade que você tenha
  autorizado, pode ler o que está na tela. Nenhum gerenciador de senhas resolve isso.
- **Senha mestra fraca ou esquecida.** A senha mestra é a raiz de tudo. Não existe recuperação: sem
  ela (e sem backup aberto por ela) os dados estão perdidos. O app exige no mínimo 10 caracteres e
  nota "Forte".
- **Senha copiada.** Ao copiar, a senha fica na área de transferência até a limpeza automática
  (30 s por padrão). O app marca o conteúdo como sensível, mas outro app em primeiro plano pode lê-lo
  nesse intervalo.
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
  futuras, e nada no aparelho continua abrindo com a senha antiga.

### O arquivo

O cofre é um único arquivo (`vault.sgl`), usado também como backup:

```
"SGLV" | versão | parâmetros do Argon2id | sal | chave do cofre cifrada | conteúdo cifrado
```

Nada do conteúdo fica em claro: nome dos itens, usuários, anotações e senhas vão todos dentro da
parte cifrada. A gravação é **atômica** (ou a versão nova fica inteira, ou a antiga continua
intacta) e a versão anterior é mantida em `vault.bak`.

### A biometria

Não é um "se a digital bater, libera". Uma chave AES é criada dentro do **Android Keystore** (no
chip de segurança StrongBox, quando o aparelho tem, como o Knox Vault dos Galaxy) e configurada para
só funcionar logo depois de uma digital válida. Essa chave cifra a chave do cofre. Sem o dedo do
dono, nem com os arquivos do app copiados dá para recuperar a chave do cofre.

### Outras proteções

- Capturas de tela e a prévia na lista de apps recentes são bloqueadas (ajustável).
- O cofre tranca sozinho ao ficar em segundo plano (1 minuto por padrão) e na hora quando a tela
  apaga. Trancar zera a chave em memória e desmonta todas as telas com dados.
- O app fica fora do preenchimento automático e da captura de conteúdo do Android, e fora do backup
  automático do Google.
- Campos de senha entregam bolinhas, e não o texto, aos serviços de acessibilidade enquanto estão
  ocultos.
- O gerador usa a fonte de aleatoriedade criptográfica do sistema (`SecureRandom`).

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
em qualquer lugar (computador, pendrive, um servidor seu).
