---
name: Campo seguro do Compose expõe a senha à acessibilidade
description: SecureTextField mascara só o desenho; o texto real vai para os serviços de acessibilidade
type: project
category: gotcha
date: 2026-11-29
---
Todo campo de senha deve usar `SecretField` (em `ui/components/Controls.kt`), que sobrescreve a semântica `editableText` com bolinhas enquanto o campo está oculto.

**Problema/Contexto:** no Compose 1.13, `TextFieldDecoratorModifier.applySemantics` publica `editableText = outputText`, e a máscara do campo seguro é aplicada depois, só na camada visual. O `uiautomator dump` mostrava a senha mestra em texto puro num nó marcado `password="true"`.
**Por que importa:** qualquer serviço de acessibilidade autorizado no aparelho leria a senha mestra enquanto ela é digitada.
**Como aplicar:** não use `OutlinedSecureTextField` direto. Ao atualizar o Compose, repita a verificação com `uiautomator dump`: se a biblioteca passar a mascarar sozinha, a sobrescrita pode sair.
**Evidência:** dump do emulador em 29/11/2026 (antes: senha em claro; depois: bolinhas); fonte `foundation/text/input/internal/TextFieldDecoratorModifier.kt` da versão 1.13.0.
