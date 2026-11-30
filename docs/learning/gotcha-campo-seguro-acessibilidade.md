---
name: Campo seguro do Compose expõe a senha à acessibilidade
description: SecureTextField mascara só o desenho; o texto real fica em duas propriedades da árvore da tela (editableText e inputText)
type: project
category: gotcha
date: 2026-11-29
updated: 2026-11-29
---
Todo campo de senha deve usar `SecretField` (em `ui/components/Controls.kt`), que sobrescreve com bolinhas as duas propriedades de semântica que levam o texto digitado, `editableText` e `inputText`, enquanto o campo está oculto.

**Problema/Contexto:** no Compose 1.13, `TextFieldDecoratorModifier.applySemantics` publica `editableText` e `inputText` com o texto original, e a máscara do campo seguro é aplicada depois, só na camada visual. O `uiautomator dump` mostrava a senha mestra em texto puro num nó marcado `password="true"`. A primeira correção cobriu só `editableText`, que é a propriedade que a ponte de acessibilidade lê. A `inputText` continuou com a senha: no Compose UI 1.13.0 quem a lê é o `AndroidAutofillManager.notifyAutofillManager`, que repassa o valor ao preenchimento automático do Android.
**Por que importa:** qualquer serviço de acessibilidade autorizado no aparelho leria a senha mestra enquanto ela é digitada; e o texto original seguia para o serviço de preenchimento automático do sistema, de quem o app já se exclui por outro caminho (`importantForAutofill` na janela).
**Como aplicar:** não use `OutlinedSecureTextField` direto. `SecretFieldTest` varre a árvore inteira atrás da senha, em qualquer propriedade de texto: se uma versão nova do Compose criar uma terceira propriedade, acrescente-a à varredura do teste e à máscara. Ao atualizar o Compose, repita também a verificação com `uiautomator dump`: se a biblioteca passar a mascarar sozinha, a sobrescrita pode sair.
**Evidência:** dump do emulador em 29/11/2026 (antes: senha em claro; depois: bolinhas); fonte `foundation/text/input/internal/TextFieldDecoratorModifier.kt` da versão 1.13.0. Na auditoria de 29/11/2026, `SecretFieldTest` falhou com a senha em `InputText` ao lado das bolinhas de `EditableText`; o `javap` das classes do `ui-android` 1.13.0 mostra `getInputText` só em `AndroidAutofillManager`.
