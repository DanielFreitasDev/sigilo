# O Bouncy Castle referencia APIs opcionais do JDK que não existem no Android e que o Sigilo não
# usa (só o Argon2id, da API leve, entra no app).
-dontwarn javax.naming.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.bouncycastle.x509.**

# argon2kt: o código em C chama de volta métodos Kotlin pelo nome; se o R8 os renomeasse ou
# removesse, a derivação da chave falharia só no build de release.
-keep class com.lambdapioneer.argon2kt.** { *; }

# Nomes de classe em stack traces de falha continuam legíveis sem expor a lógica.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
