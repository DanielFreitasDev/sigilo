# Política de segurança

O Sigilo guarda senhas, então falhas de segurança são tratadas com prioridade.

## Como relatar uma vulnerabilidade

**Não abra uma issue pública.** Use o relato privado do GitHub: na aba **Security** deste
repositório, clique em **Report a vulnerability**. Só os mantenedores veem o relato.

Inclua, se possível:

- a versão do app e do Android;
- o que um atacante consegue fazer e de que acesso ele precisa (aparelho na mão, root, outro app
  instalado, só o arquivo de backup);
- os passos para reproduzir.

## O que é considerado vulnerabilidade

Qualquer forma de ler, alterar ou destruir o conteúdo do cofre sem a senha mestra ou a biometria do
dono; de enfraquecer a criptografia; de contornar o bloqueio; ou de fazer segredos vazarem (logs,
área de transferência, acessibilidade, backups do sistema).

O modelo de ameaças e os limites conhecidos estão em [docs/SEGURANCA.md](docs/SEGURANCA.md). O que
está descrito lá como limite da plataforma (por exemplo, um aparelho com root comprometido enquanto
o cofre está aberto) não é tratado como vulnerabilidade do app.

## Versões com correção

Só a versão mais recente recebe correções.
