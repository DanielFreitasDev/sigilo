---
name: Arquivo de verificação de dependências sai incompleto com o cache aquecido
description: --write-verification-metadata só lista o que o Gradle baixa naquela execução; gere com GRADLE_USER_HOME vazio e cobrindo todas as tarefas
type: project
category: gotcha
date: 2026-11-29
---
Gere `gradle/verification-metadata.xml` com um `GRADLE_USER_HOME` vazio e com TODAS as tarefas que o projeto e o CI rodam. Gerado com o cache do dia a dia, ele passa na sua máquina e falha num executor limpo.

**Problema/Contexto:** o Gradle 9.9.3 escreve no arquivo o SHA-256 do que resolve naquela execução. Com o cache aquecido, POMs e arquivos `.module` de BOMs (as listas de versões alinhadas, como o `compose-bom`) já estão em disco e não entram. A primeira rodada num home limpo falhou com 6 artefatos desses.
**Por que importa:** o build no CI roda em modo estrito: um artefato fora da lista derruba tudo com "Dependency verification failed". Os PRs do Dependabot também vão falhar no CI até alguém regenerar o arquivo, e é isso mesmo que se quer (a mudança de dependência passa por uma pessoa).
**Como aplicar:** `GRADLE_USER_HOME=$(mktemp -d) ./gradlew --no-configuration-cache --write-verification-metadata sha256 spotlessCheck :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest`, depois leia o diff: cada linha nova é uma biblioteca ou versão que passa a ser confiada. Um `--dry-run` cria `verification-metadata.dryrun.xml`; apague. Limite conhecido: o Robolectric baixa a imagem `android-all` por conta própria, fora dessa conferência (só afeta testes).
**Evidência:** commit `146c9c2` (596 componentes); trocar um caractere do hash do `zxcvbn` ou do plugin do Spotless derruba o build; a suíte completa passou com o arquivo num `GRADLE_USER_HOME` e num `user.home` vazios.
