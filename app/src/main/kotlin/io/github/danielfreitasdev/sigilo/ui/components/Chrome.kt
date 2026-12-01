package io.github.danielfreitasdev.sigilo.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.danielfreitasdev.sigilo.R
import io.github.danielfreitasdev.sigilo.ui.theme.LocalSigiloColors
import kotlin.math.abs

/** Margem lateral das telas. */
val ScreenPadding: Dp = 20.dp

/**
 * Espaço que as barras flutuantes do app (a navegação entre abas) ocupam no pé da tela. As telas
 * somam isto ao fim do conteúdo, para a última linha não ficar escondida atrás do vidro.
 */
val LocalBottomChrome = compositionLocalOf { 0.dp }

/** Altura reservada no alto para os botões flutuantes, fora a barra de status. */
private val TopChromeHeight = 64.dp

/** Até onde, abaixo da barra de status, o véu do alto esmaece o conteúdo que rola por trás dele. */
private val TopVeilFade = 32.dp

/** Marca do véu do alto para os testes de legibilidade, que não medem o texto esmaecido por ele. */
internal const val TOP_VEIL_TAG = "veu-do-alto"

/**
 * Moldura das telas internas. O conteúdo ocupa a tela inteira e rola por baixo de botões de vidro
 * que flutuam no alto (voltar e ações) e, opcionalmente, de uma faixa de ação presa ao pé.
 *
 * @param content recebe o espaço a reservar no alto e no pé para nada ficar atrás do vidro.
 */
@Composable
fun FloatingScaffold(
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    dock: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit
) {
    val haze = rememberHazeState()
    val density = LocalDensity.current
    var dockHeight by remember { mutableStateOf(0.dp) }
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val background = MaterialTheme.colorScheme.background

    // O teclado encolhe a moldura inteira: a área de rolagem termina acima dele, e é isso que faz
    // o campo em foco ser trazido para a vista em vez de ficar escondido atrás das teclas.
    Box(modifier.fillMaxSize().imePadding()) {
        val topInset = statusBar + if (onBack != null) TopChromeHeight else 12.dp
        val bottomInset = if (dock != null) dockHeight + 16.dp else navigationBar + LocalBottomChrome.current + 24.dp
        // O conteúdo passa por baixo do vidro, então a área de rolagem é maior que a faixa livre da
        // tela. Sem isto, "trazer o campo em foco para a vista" o deixaria atrás da faixa do pé.
        val bringIntoView = with(density) { remember(topInset, bottomInset) { BetweenChrome(topInset.toPx(), bottomInset.toPx()) } }
        Box(Modifier.fillMaxSize().hazeSource(haze)) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoView) {
                content(PaddingValues(top = topInset, bottom = bottomInset))
            }
        }
        // Véu no alto: a faixa da barra de status fica praticamente opaca (relógio e ícones do
        // sistema precisam continuar legíveis) e o conteúdo some suavemente logo abaixo dela.
        val veilHeight = statusBar + TopVeilFade
        Box(
            Modifier
                .fillMaxWidth()
                .height(veilHeight)
                .testTag(TOP_VEIL_TAG)
                .drawBehind {
                    val solidUntil = (statusBar / veilHeight).coerceIn(0f, 1f)
                    drawRect(
                        Brush.verticalGradient(
                            0f to background,
                            solidUntil * 0.85f to background.copy(alpha = 0.94f),
                            1f to background.copy(alpha = 0f)
                        )
                    )
                }
        )
        CompositionLocalProvider(LocalGlassSource provides haze) {
            if (onBack != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back), onBack)
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
                }
            }
            if (dock != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .onSizeChanged { dockHeight = with(density) { it.height.toDp() } }
                        .glass(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        // Com o teclado aberto, a moldura já terminou acima dele e a faixa sobe junto:
                        // a ação principal continua à vista enquanto se digita.
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = ScreenPadding, vertical = 14.dp)
                ) { dock() }
            }
        }
    }
}

/**
 * Onde um item deve parar ao ser trazido para a vista: na faixa livre entre as barras flutuantes,
 * e não em qualquer ponto da área de rolagem (parte dela fica atrás do vidro).
 */
private class BetweenChrome(private val top: Float, private val bottom: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val aboveFreeArea = offset - top
        val belowFreeArea = offset + size - (containerSize - bottom)
        return when {
            // Já está inteiro na faixa livre, ou é maior que ela: não mexe.
            aboveFreeArea >= 0 && belowFreeArea <= 0 -> 0f

            aboveFreeArea < 0 && belowFreeArea > 0 -> 0f

            abs(aboveFreeArea) < abs(belowFreeArea) -> aboveFreeArea

            else -> belowFreeArea
        }
    }
}

/** Botão redondo de vidro, que flutua sobre o conteúdo. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface
) {
    Box(
        modifier = modifier.size(48.dp).glass(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** Título de tela, na serifada da marca, com uma linha de apoio opcional. */
@Composable
fun ScreenTitle(title: String, modifier: Modifier = Modifier, eyebrow: String? = null, subtitle: String? = null) {
    Column(modifier) {
        if (eyebrow != null) {
            Text(eyebrow, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() }
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

private val SegmentedHeight = 46.dp
private val SegmentedInset = 4.dp
private val SegmentLabelPadding = 6.dp

/**
 * Escolha única entre poucas opções. A marca da opção ativa desliza de uma para a outra com uma
 * mola, em vez de pular: o olho acompanha a mudança. Com a fonte do sistema ampliada, o controle
 * fica mais alto e, se um rótulo não couber na largura, todos encolhem juntos: um rótulo cortado
 * não se lê.
 */
@Composable
fun SegmentedControl(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val dark = LocalSigiloColors.current.isDark
    val scheme = MaterialTheme.colorScheme
    val thumb = if (dark) scheme.surfaceBright else scheme.surfaceContainerLowest
    val textStyle = MaterialTheme.typography.labelLarge
    // A altura acompanha a fonte do sistema: ampliada, a linha do rótulo não cabe na altura normal.
    val lineHeight = with(LocalDensity.current) { if (textStyle.lineHeight.isSp) textStyle.lineHeight.toDp() else 0.dp }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(max(SegmentedHeight, lineHeight + SegmentedInset * 2 + 4.dp))
            .clip(CircleShape)
            .background(scheme.surfaceContainerHigh)
            .padding(SegmentedInset)
    ) {
        val slot = maxWidth / options.size
        val offset by animateDpAsState(slot * selected, spring(dampingRatio = 0.78f, stiffness = 420f), label = "opção ativa")
        val labelStyle = fittingStyle(options, textStyle, slot - SegmentLabelPadding * 2)
        Box(
            Modifier
                .offset { IntOffset(offset.roundToPx(), 0) }
                .width(slot)
                .fillMaxHeight()
                .shadow(if (dark) 0.dp else 2.dp, CircleShape)
                .clip(CircleShape)
                .background(thumb)
                .border(1.dp, if (dark) scheme.outlineVariant else Color.Transparent, CircleShape)
        )
        Row(Modifier.fillMaxSize().selectableGroup()) {
            options.forEachIndexed { index, label ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .selectable(selected = index == selected, role = Role.RadioButton, onClick = { onSelect(index) }),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = labelStyle,
                        color = if (index == selected) scheme.onSurface else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = SegmentLabelPadding)
                    )
                }
            }
        }
    }
}

/** Uma aba da navegação principal. */
data class NavTab(val icon: ImageVector, val label: String)

/** Ação principal da aba atual, num botão redondo ao lado da navegação (ex.: "Nova senha"). */
data class NavAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/**
 * Navegação entre as abas: uma cápsula de vidro que flutua no pé da tela, com o conteúdo passando
 * desfocado por trás. A marca da aba ativa desliza entre as posições.
 *
 * A ação principal da aba, quando há, fica num botão redondo ao lado da cápsula: ao alcance do
 * polegar e sem cobrir a lista, como um botão flutuante solto cobriria.
 */
@Composable
fun FloatingNavBar(tabs: List<NavTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, action: NavAction? = null) {
    val scheme = MaterialTheme.colorScheme
    val background = scheme.background
    // Enquanto o botão sai de cena, ele continua mostrando a ação que tinha.
    var shownAction by remember { mutableStateOf(action) }
    if (action != null) shownAction = action
    // A cápsula tem altura fixa. Com a fonte do sistema muito ampliada os rótulos seriam cortados;
    // aqui eles crescem só até 1,3 vez (o ícone ao lado já diz qual é a aba).
    val density = LocalDensity.current
    val capped = remember(density) { Density(density.density, density.fontScale.coerceAtMost(1.3f)) }

    CompositionLocalProvider(LocalDensity provides capped) {
        FloatingNavBarContent(tabs, selected, onSelect, modifier, action, shownAction, background)
    }
}

@Composable
private fun FloatingNavBarContent(
    tabs: List<NavTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
    action: NavAction?,
    shownAction: NavAction?,
    background: Color
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            // O conteúdo esmaece antes de chegar à barra, em vez de aparecer recortado em volta dela.
            .drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        0f to background.copy(alpha = 0f),
                        0.42f to background.copy(alpha = 0.90f),
                        0.72f to background,
                        1f to background
                    )
                )
            }
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = ScreenPadding, end = ScreenPadding, top = 28.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(Modifier.widthIn(max = 460.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .height(FloatingNavBarHeight)
                    .shadow(18.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                    .glass(CircleShape)
                    .padding(6.dp)
            ) {
                val slot = maxWidth / tabs.size
                val offset by animateDpAsState(
                    slot * selected.coerceAtLeast(0),
                    spring(dampingRatio = 0.72f, stiffness = 380f),
                    label = "aba ativa"
                )
                if (selected >= 0) {
                    Box(
                        Modifier.offset {
                            IntOffset(offset.roundToPx(), 0)
                        }.width(slot).fillMaxHeight().clip(CircleShape).background(scheme.secondaryContainer)
                    )
                }
                Row(Modifier.fillMaxSize().selectableGroup()) {
                    tabs.forEachIndexed { index, tab ->
                        val active = index == selected
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) }),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            val color = if (active) scheme.primary else scheme.onSurfaceVariant
                            CompositionLocalProvider(LocalContentColor provides color) {
                                Icon(tab.icon, contentDescription = null, modifier = Modifier.size(22.dp))
                                Text(tab.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = action != null,
                enter =
                    expandHorizontally(spring(dampingRatio = 0.75f, stiffness = 380f)) +
                        scaleIn(spring(dampingRatio = 0.6f, stiffness = 380f)) +
                        fadeIn(),
                exit = shrinkHorizontally() + scaleOut() + fadeOut()
            ) {
                shownAction?.let { current ->
                    Box(
                        modifier = Modifier
                            .padding(start = 10.dp)
                            .size(FloatingNavBarHeight)
                            .shadow(18.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                            .clip(CircleShape)
                            .background(scheme.primary)
                            .clickable(role = Role.Button, onClick = current.onClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(current.icon, contentDescription = current.label, tint = scheme.onPrimary, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}

val FloatingNavBarHeight: Dp = 64.dp

/** Quanto a navegação flutuante ocupa no pé da tela, com as margens, fora a barra do sistema. */
val FloatingNavBarFootprint: Dp = FloatingNavBarHeight + 24.dp
