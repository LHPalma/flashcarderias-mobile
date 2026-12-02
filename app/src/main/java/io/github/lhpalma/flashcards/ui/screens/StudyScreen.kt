package io.github.lhpalma.flashcards.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key as HwKey
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.core.CardState
import io.github.lhpalma.flashcards.core.GRADES
import io.github.lhpalma.flashcards.core.GRADE_LABEL
import io.github.lhpalma.flashcards.core.Grade
import io.github.lhpalma.flashcards.core.LearningMode
import io.github.lhpalma.flashcards.core.MIN
import io.github.lhpalma.flashcards.core.Next
import io.github.lhpalma.flashcards.core.buildTree
import io.github.lhpalma.flashcards.core.findNode
import io.github.lhpalma.flashcards.core.formatCountdown
import io.github.lhpalma.flashcards.core.pickNext
import io.github.lhpalma.flashcards.core.previewLabels
import io.github.lhpalma.flashcards.core.subtreeDeckIds
import io.github.lhpalma.flashcards.data.Card
import io.github.lhpalma.flashcards.ui.components.EmptyText
import io.github.lhpalma.flashcards.ui.components.IconKey
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import io.github.lhpalma.flashcards.ui.components.Label
import io.github.lhpalma.flashcards.ui.components.LcdIcons
import io.github.lhpalma.flashcards.ui.components.Page
import io.github.lhpalma.flashcards.ui.components.Panel
import io.github.lhpalma.flashcards.ui.components.Seg
import io.github.lhpalma.flashcards.ui.components.SegBar
import io.github.lhpalma.flashcards.ui.components.up
import io.github.lhpalma.flashcards.ui.theme.GradeColors
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import io.github.lhpalma.flashcards.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StudyUi(
    val title: String = "…",
    val loading: Boolean = true,
    val queue: List<Long> = emptyList(), // o primeiro disponível é a ficha da vez
    val cards: Map<Long, Card> = emptyMap(),
    val total: Int = 0,
    val finished: Int = 0,
    val tally: Map<Grade, Int> = GRADES.associateWith { 0 },
    val missed: List<Long> = emptyList(),
    val flipped: Boolean = false,
    val ahead: Boolean = false, // "Estudar agora": adianta uma ficha que ainda estava esperando o prazo
    val now: Long = System.currentTimeMillis(),
    val mode: LearningMode = LearningMode.FAST,
) {
    /**
     * Qual ficha vem agora: uma ficha que você errou (1 min) ou achou difícil (6 min) só volta quando esse
     * prazo passa. Se só restarem essas, mostra a espera em vez de repetir a ficha na hora.
     */
    val next: Next get() = pickNext(queue, cards, now, ahead)
    val current: Card? get() = (next as? Next.Card)?.let { cards[it.id] }
    val answered: Int get() = tally.values.sum()
}

/** Escopo da rota: "all" (tudo), "g12" (o grupo 12 e tudo dentro dele) ou "5" (o deck 5). */
class StudyViewModel(private val app: FlashcardsApp, scope: String) : ViewModel() {
    private val repo = app.repo
    val groupId: Long? = if (Regex("^g\\d+$").matches(scope)) scope.drop(1).toLong() else null
    val deckId: Long? = if (scope == "all" || groupId != null) null else scope.toLongOrNull()
    val ui = MutableStateFlow(StudyUi())
    private var busy = false

    init {
        viewModelScope.launch {
            val title: String
            val deckIds: List<Long>?
            when {
                groupId != null -> {
                    val groups = app.db.dao().groups()
                    val node = findNode(buildTree(groups, app.db.dao().decks()).roots, groupId)
                    title = groups.find { it.id == groupId }?.name ?: "Grupo"
                    deckIds = node?.let { subtreeDeckIds(it) } ?: emptyList()
                }
                deckId != null -> {
                    title = app.db.dao().deck(deckId)?.name ?: "Deck"
                    deckIds = listOf(deckId)
                }
                else -> {
                    title = "Todos os decks"
                    deckIds = null
                }
            }
            val now = System.currentTimeMillis()
            val queue = repo.buildQueue(deckIds, now)
            ui.update {
                it.copy(
                    title = title, loading = false, queue = queue.map { c -> c.id }, cards = queue.associateBy { c -> c.id },
                    total = queue.size, now = now, mode = repo.settings().learningMode,
                )
            }
        }
        viewModelScope.launch {
            repo.observeSettings().collect { s -> ui.update { it.copy(mode = s.learningMode) } }
        }
    }

    fun flip() = ui.update { if (it.current != null) it.copy(flipped = true) else it }

    fun studyAhead() = ui.update { it.copy(ahead = true, now = System.currentTimeMillis()) }

    /** Atualiza a hora (para a contagem regressiva e para as fichas que voltam do prazo). */
    fun tick() = ui.update { it.copy(now = System.currentTimeMillis()) }

    fun grade(g: Grade) {
        val current = ui.value.current ?: return
        if (busy || !ui.value.flipped) return
        busy = true
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val updated = repo.gradeCard(current.id, g, now)
                ui.update { s ->
                    val rest = s.queue.filter { it != updated.id }
                    // Fichas ainda em aprendizado e com prazo curto voltam ao fim da fila desta sessão.
                    val again = updated.state == CardState.LEARNING && updated.due - now < 20 * MIN
                    s.copy(
                        cards = s.cards + (updated.id to updated),
                        queue = if (again) rest + updated.id else rest,
                        finished = s.finished + if (again) 0 else 1,
                        tally = s.tally + (g to (s.tally.getValue(g) + 1)),
                        missed = if (g == 1 && updated.id !in s.missed) s.missed + updated.id else s.missed,
                        flipped = false,
                        ahead = false,
                        now = System.currentTimeMillis(),
                    )
                }
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun StudyScreen(scope: String, onLeave: () -> Unit) {
    val vm = appViewModel(key = "study-$scope") { StudyViewModel(it, scope) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val next = ui.next
    val leave: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = { IconKey(LcdIcons.Close, "Sair do estudo", onLeave) }

    // Enquanto espera, atualiza a cada segundo: a contagem anda e a ficha aparece quando o prazo passa.
    val waiting = next is Next.Wait
    LaunchedEffect(waiting) {
        while (waiting) {
            delay(1000)
            vm.tick()
        }
    }

    val current = ui.current
    when {
        ui.loading -> Page(eyebrow = "ESTUDANDO", title = ui.title, small = true, actions = leave) { EmptyText("Carregando…") }

        ui.total == 0 -> Page(
            eyebrow = "ESTUDANDO", title = ui.title, small = true, actions = leave,
            bottom = { Key("Voltar", onLeave, variant = KeyVariant.BAR) },
        ) { EmptyText("Nada para estudar agora ■") }

        next is Next.Wait -> {
            val (mm, ss) = formatCountdown(next.nextDue - ui.now)
            val n = next.waiting
            Page(
                eyebrow = "ESTUDANDO", title = ui.title, small = true, actions = leave,
                bottom = {
                    Key("▶ Estudar agora", vm::studyAhead, Modifier.fillMaxWidth())
                    Key("Terminar por hoje", onLeave, Modifier.fillMaxWidth(), KeyVariant.OUTLINE)
                },
            ) {
                Panel(gap = 14.dp) {
                    Label("Aguardando", onPanel = true)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
                        Seg(mm, size = 72.sp, onPanel = true)
                        Text(":", style = Type.lcd(72.sp).copy(lineHeight = 72.sp), modifier = Modifier.clearAndSetSemantics { })
                        Seg(ss, size = 72.sp, onPanel = true)
                    }
                    Text(
                        "${if (n == 1) "Falta 1 ficha" else "Faltam $n fichas"} em aprendizado. Elas voltam quando o prazo do botão " +
                            "(1 min, 6 min…) terminar. O que falta fica guardado.",
                        style = Type.mono(14.sp),
                        color = LocalLcd.current.pm,
                    )
                }
            }
        }

        current == null -> SessionDone(ui, leave, onLeave)

        else -> StudyCard(ui, current, vm, leave)
    }
}

@Composable
private fun SessionDone(ui: StudyUi, leave: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit, onLeave: () -> Unit) {
    val t = ui.tally
    val sum = t.values.sum()
    val pct = if (sum > 0) Math.round((t.getValue(3) + t.getValue(4)) * 100f / sum) else 0
    Page(
        eyebrow = "ESTUDANDO", title = ui.title, small = true, actions = leave,
        bottom = { Key("▶ Concluir", onLeave, variant = KeyVariant.BAR) },
    ) {
        Panel(gap = 14.dp) {
            Label("Sessão concluída", onPanel = true)
            Seg(pct, digits = 3, size = 72.sp, onPanel = true)
            Label("% de acerto em $sum revisões", onPanel = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (g in GRADES) Label("${GRADE_LABEL.getValue(g)} ${t.getValue(g)}", color = GradeColors.fg(g))
            }
            if (ui.missed.isNotEmpty()) {
                Label("Fichas que você errou (${ui.missed.size})", onPanel = true)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (id in ui.missed) Text("• ${ui.cards[id]?.front ?: ""}", style = Type.mono(14.sp))
                }
            }
        }
    }
}

@Composable
private fun StudyCard(ui: StudyUi, current: Card, vm: StudyViewModel, leave: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val lcd = LocalLcd.current
    val haptics = LocalHapticFeedback.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val labels = remember(current, ui.flipped, ui.mode) { previewLabels(current.srs, System.currentTimeMillis(), ui.mode) }
    val remaining = ui.queue.mapNotNull { ui.cards[it]?.state }
    val n = remaining.count { it == CardState.NEW }
    val a = remaining.count { it == CardState.LEARNING }
    val r = remaining.count { it == CardState.REVIEW }
    val lit = Math.round(ui.finished * 10f / ui.total)
    val pos = minOf(ui.finished + 1, ui.total)
    val tag = current.tags.lastOrNull() ?: ""
    val grade = { g: Grade ->
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        vm.grade(g)
    }

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .focusable()
            // Teclado físico (Chromebook, tablet com teclado): espaço/Enter mostra a resposta, 1 a 4 respondem.
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyUp) return@onKeyEvent false
                when (e.key) {
                    HwKey.Spacebar, HwKey.Enter, HwKey.NumPadEnter -> { vm.flip(); true }
                    HwKey.One, HwKey.NumPad1 -> { if (ui.flipped) grade(1); true }
                    HwKey.Two, HwKey.NumPad2 -> { if (ui.flipped) grade(2); true }
                    HwKey.Three, HwKey.NumPad3 -> { if (ui.flipped) grade(3); true }
                    HwKey.Four, HwKey.NumPad4 -> { if (ui.flipped) grade(4); true }
                    else -> false
                }
            },
    ) {
        Page(
            eyebrow = "ESTUDANDO", title = ui.title, small = true, actions = leave, scroll = false,
            bottom = {
                if (!ui.flipped) {
                    Key("▶ Mostrar resposta", vm::flip, variant = KeyVariant.BAR)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (g in GRADES) GradeKey(g, labels.getValue(g), Modifier.weight(1f)) { grade(g) }
                    }
                }
            },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${pad(pos, 2)}/${pad(ui.total, 2)}", style = Type.mono(12.sp, 0.1.em))
                SegBar(maxOf(1, lit), lcd.ink, lcd.ink.copy(alpha = 0.16f), Modifier.weight(1f))
                Text("N${pad(n, 2)} A${pad(a, 2)} R${pad(r, 2)}", style = Type.mono(12.sp, 0.1.em))
            }

            // A ficha vira em 3D ao mostrar a resposta. O "key" muda a cada ficha apresentada (inclusive quando a mesma
            // ficha volta), então a próxima nasce já virada para a frente, sem girar de volta mostrando a resposta nova.
            key(current.id, ui.answered) {
                val rotation by animateFloatAsState(
                    targetValue = if (ui.flipped) 180f else 0f,
                    animationSpec = tween(500, easing = FastOutSlowInEasing),
                    label = "flip",
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false) // como no app web: cresce até 470 dp, e não mais que isso
                        .heightIn(min = 260.dp, max = 470.dp)
                        .graphicsLayer {
                            rotationY = rotation
                            cameraDistance = 14f * density
                        },
                ) {
                    if (rotation <= 90f) {
                        Face(
                            Modifier
                                .background(lcd.panel)
                                .clickable(role = Role.Button, onClickLabel = "Mostrar resposta", onClick = vm::flip),
                        ) {
                            CompositionLocalProvider(LocalContentColor provides lcd.pt) {
                                FaceHeader("Frente", tag, lcd.pm)
                                CardText(current.front, 38.sp)
                                Text("TOQUE PARA VER A RESPOSTA █", style = Type.mono(13.sp, 0.12.em), color = lcd.pm)
                            }
                        }
                    } else {
                        Face(
                            Modifier
                                .graphicsLayer { rotationY = 180f }
                                .background(lcd.back)
                                .border(3.dp, lcd.panel, RoundedCornerShape(16.dp))
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            CompositionLocalProvider(LocalContentColor provides lcd.panel) {
                                FaceHeader("Verso", tag, lcd.panel)
                                Column {
                                    Text("> ${current.front}".up(), style = Type.mono(13.sp, 0.06.em), modifier = Modifier.padding(bottom = 12.dp))
                                    CardText(current.back, 28.sp)
                                    if (current.explanation.isNotBlank()) Explanation(current.explanation)
                                }
                                Text("QUÃO BEM VOCÊ LEMBROU?", style = Type.mono(13.sp, 0.12.em))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Face(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .then(modifier)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        content()
    }
}

@Composable
private fun FaceHeader(side: String, tag: String, color: androidx.compose.ui.graphics.Color) {
    Row(Modifier.fillMaxWidth()) {
        Text(side.up(), style = Type.mono(12.sp, 0.16.em), color = color, modifier = Modifier.weight(1f))
        Text(tag.up(), style = Type.mono(12.sp, 0.16.em), color = color)
    }
}

/** O "por quê" da resposta, separado por um fio, no verso da ficha. */
@Composable
private fun Explanation(text: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(width = 2.dp, color = LocalContentColor.current.copy(alpha = 0.35f), shape = RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("POR QUÊ", style = Type.mono(11.sp, 0.16.em))
        Text(text, style = Type.mono(15.sp))
    }
}

@Composable
private fun CardText(text: String, size: androidx.compose.ui.unit.TextUnit) {
    Text(text.up(), style = Type.lcd(size).copy(lineHeight = size * 1.02), modifier = Modifier.padding(vertical = 14.dp))
}

/** Tecla de resposta: nome, prazo que ela vai gerar e de 1 a 4 quadradinhos acesos. */
@Composable
private fun GradeKey(g: Grade, due: String, modifier: Modifier, onClick: () -> Unit) {
    val fg = GradeColors.fg(g)
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier
            .heightIn(min = 80.dp)
            .clip(shape)
            .background(GradeColors.bg(g))
            .border(2.dp, fg, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "${GRADE_LABEL.getValue(g)}, volta em $due" }
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(GRADE_LABEL.getValue(g).up(), style = Type.mono(13.sp, 0.06.em), color = fg, maxLines = 1)
        Text(due.up(), style = Type.lcd(28.sp).copy(lineHeight = 28.sp), color = fg, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (i in 1..4) Box(Modifier.size(8.dp).background(if (i <= g) fg else fg.copy(alpha = 0.25f)))
        }
        Spacer(Modifier)
    }
}
