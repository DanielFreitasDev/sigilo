import java.time.Duration
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Núcleo do Sigilo em Kotlin puro (sem Android): criptografia, formato do cofre, gerador e
// medidor de força de senhas. Por não depender do Android, tudo aqui é testado direto na JVM.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

dependencies {
    implementation(libs.bouncycastle)
    implementation(libs.zxcvbn)
    implementation(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.withType<Test>().configureEach {
    // O Argon2id com os parâmetros reais reserva 64 MiB por derivação.
    maxHeapSize = "1g"
    // Um teste que nunca termina vira falha do build, com mensagem, em vez de uma execução parada.
    timeout.set(Duration.ofMinutes(20))
}
