package io.github.danielfreitasdev.sigilo.ui.generator

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.core.generator.PasswordGenerator
import io.github.danielfreitasdev.sigilo.data.StrengthService
import io.github.danielfreitasdev.sigilo.ui.LocalAppContainer
import io.github.danielfreitasdev.sigilo.ui.rememberSecretCopier

class GeneratorViewModel(generator: PasswordGenerator, strength: StrengthService) : ViewModel() {
    val controller = GeneratorController(generator, strength, viewModelScope)
}

/** Aba Gerador: sugestões avulsas, para usar em algo que ainda não está no cofre. */
@Composable
fun GeneratorScreen() {
    val container = LocalAppContainer.current
    val viewModel = viewModel { GeneratorViewModel(container.generator, container.strength) }
    val copy = rememberSecretCopier()
    val label = stringResource(R.string.label_password)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 20.dp, bottom = 32.dp)
    ) {
        Text(stringResource(R.string.generator_title), style = MaterialTheme.typography.headlineLarge)
        Text(
            text = stringResource(R.string.generator_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)
        )
        GeneratorPanel(viewModel.controller, SuggestionAction.COPY, onPick = { copy(label, it) })
    }
}
