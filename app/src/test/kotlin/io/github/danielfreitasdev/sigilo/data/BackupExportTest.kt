package io.github.danielfreitasdev.sigilo.data

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.github.danielfreitasdev.sigilo.AppNotice
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class BackupExportTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val notices = MutableStateFlow<AppNotice?>(null)
    private val export = BackupExport(context, CoroutineScope(Dispatchers.Default), notices)
    private val destination = File(context.cacheDir, "sigilo-backup.sgl")

    private fun awaitNotice(): AppNotice = runBlocking { withTimeout(10_000) { notices.first { it != null }!! } }

    @Test
    fun `grava no destino escolhido os bytes preparados`() {
        export.prepare(byteArrayOf(1, 2, 3, 4))

        export.onDestinationChosen(Uri.fromFile(destination))

        assertEquals(AppNotice.BACKUP_SAVED, awaitNotice())
        assertContentEquals(byteArrayOf(1, 2, 3, 4), destination.readBytes())
    }

    @Test
    fun `sem os bytes em maos avisa a falha em vez de deixar um backup vazio passar por bom`() {
        // É o que sobra quando o processo do app é encerrado com o seletor de arquivos aberto.
        destination.writeBytes(ByteArray(0))

        export.onDestinationChosen(Uri.fromFile(destination))

        assertEquals(AppNotice.BACKUP_FAILED, awaitNotice())
    }

    @Test
    fun `desistir da escolha nao avisa nada e descarta os bytes`() {
        export.prepare(byteArrayOf(9))

        export.onDestinationChosen(null)
        export.onDestinationChosen(Uri.fromFile(destination))

        // A desistência descartou os bytes: a escolha seguinte não tem o que gravar.
        assertEquals(AppNotice.BACKUP_FAILED, awaitNotice())
        assertFalse(destination.exists() && destination.length() > 0)
    }
}
