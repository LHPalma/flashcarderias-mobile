package io.github.lhpalma.flashcards.ui.screens

import io.github.lhpalma.flashcards.ui.components.OcclusionImage
import io.github.lhpalma.flashcards.ui.components.RichText
import io.github.lhpalma.flashcards.core.stripMedia
import io.github.lhpalma.flashcards.core.labelMedia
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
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
import io.github.lhpalma.flashcards.core.studyProgress
import io.github.lhpalma.flashcards.core.AnswerCheck
import io.github.lhpalma.flashcards.core.DiffKind
import io.github.lhpalma.flashcards.core.Next
import io.github.lhpalma.flashcards.core.SchedulerConfig
import io.github.lhpalma.flashcards.core.answerDuration
import io.github.lhpalma.flashcards.core.NoteType
import io.github.lhpalma.flashcards.core.Occlusion
import io.github.lhpalma.flashcards.core.clozeAnswer
import io.github.lhpalma.flashcards.core.clozeRender
import io.github.lhpalma.flashcards.core.compareAnswer
import io.github.lhpalma.flashcards.core.StudyMode
import io.github.lhpalma.flashcards.core.practiceStep
import io.github.lhpalma.flashcards.core.dayNumber
import io.github.lhpalma.flashcards.core.formatPracticeDone
import io.github.lhpalma.flashcards.core.parsePracticeDone
import io.github.lhpalma.flashcards.core.buildTree
import io.github.lhpalma.flashcards.core.findNode
import io.github.lhpalma.flashcards.core.formatCountdown
import io.github.lhpalma.flashcards.core.pickNext
import io.github.lhpalma.flashcards.core.subtreeDeckIds
import io.github.lhpalma.flashcards.ai.Explainer
import io.github.lhpalma.flashcards.data.Card
import io.github.lhpalma.flashcards.data.Note
import io.github.lhpalma.flashcards.ui.components.MathText
import io.github.lhpalma.flashcards.ui.components.DialogTitle
import io.github.lhpalma.flashcards.ui.components.Hint
import io.github.lhpalma.flashcards.ui.components.LcdDialog
import io.github.lhpalma.flashcards.ui.components.Chip
import io.github.lhpalma.flashcards.ui.components.EmptyText
import io.github.lhpalma.flashcards.ui.components.IconKey
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import io.github.lhpalma.flashcards.ui.components.Label
import io.github.lhpalma.flashcards.ui.components.LcdField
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

data class StudyUi(
    val title: String = "…",
    val loading: Boolean = true,
    val queue: List<Long> = emptyList(), // o primeiro disponível é a ficha da vez
    val cards: Map<Long, Card> = emptyMap(),
    val total: Int = 0,
    val finished: Int = 0,
    val seen: Set<Long> = emptySet(), // fichas já respondidas pelo menos uma vez nesta sessão (para o contador)
    val tally: Map<Grade, Int> = GRADES.associateWith { 0 },
    val missed: List<Long> = emptyList(),
    val flipped: Boolean = false,
    val ahead: Boolean = false, // "Estudar agora": adianta uma ficha que ainda estava esperando o prazo
    val now: Long = System.currentTimeMillis(),
    val mode: LearningMode = LearningMode.FAST,
    val scheduler: SchedulerConfig = SchedulerConfig(),
    val studyMode: StudyMode = StudyMode.DUE,
    val tag: String? = null,
    val typeDecks: Set<Long> = emptySet(), // decks em que se digita a resposta
    val typed: String = "", // o que foi digitado para a ficha da vez
    val guessed: Boolean = false, // "acertei, mas chutei" marcado para a ficha da vez
    val notes: Map<Long, Note> = emptyMap(), // notas das fichas (lacunas, invertidas)
    val learning: Boolean = false, // "Não sei": a ficha da vez virou no modo aprender
    val unknownCount: Int = 0, // quantos "Não sei" nesta sessão
    val hasKey: Boolean = false, // há chave da API nos Ajustes (mostra "Explicar com IA")
    val deckNames: Map<Long, String> = emptyMap(), // contexto para a explicação da IA
    val ai: ExplainState = ExplainState.Idle, // explicação da IA da ficha da vez
    val editing: String? = null, // explicação sendo escrita (o diálogo fica aberto enquanto não é nulo)
    val doneBefore: Int = 0, // fichas já feitas hoje antes desta sessão (o contador conta o dia, não só a sessão)
    val resumed: Boolean = false, // treino retomado de onde parou (mostra "Recomeçar")
) {
    /**
     * Qual ficha vem agora: uma ficha que você errou (1 min) ou achou difícil (6 min) só volta quando esse
     * prazo passa. Se só restarem essas, mostra a espera em vez de repetir a ficha na hora.
     * No treino não há prazos: as fichas vêm na ordem da fila.
     */
    val next: Next
        get() = if (studyMode.practice) queue.firstOrNull { it in cards }?.let { Next.Card(it) } ?: Next.Done
        else pickNext(queue, cards, now, ahead)
    val current: Card? get() = (next as? Next.Card)?.let { cards[it.id] }
    val answered: Int get() = tally.values.sum()
    val practice: Boolean get() = studyMode.practice

    /** A ficha da vez pede para digitar a resposta antes de virar? */
    val typing: Boolean get() = current?.deckId?.let { it in typeDecks } == true

    /** "ESTUDANDO", "REVISÃO RÁPIDA · #VERBOS"... */
    val eyebrow: String get() = studyMode.label + (tag?.let { " · #$it" } ?: "")

    val emptyText: String
        get() = when {
            studyMode == StudyMode.MISSED -> "Você não errou nenhuma ficha hoje ■"
            tag != null -> "Nada para estudar agora com essa tag ■"
            else -> "Nada para estudar agora ■"
        }
}

/** A explicação pedida à IA no modo aprender. */
sealed interface ExplainState {
    data object Idle : ExplainState
    data object Busy : ExplainState
    data class Done(val text: String) : ExplainState
    data class Failed(val message: String) : ExplainState
}

/**
 * Escopo da rota: "all" (tudo), "g12" (o grupo 12 e tudo dentro dele) ou "5" (o deck 5).
 * [studyMode] escolhe a sessão (as de hoje, só as erradas, revisão rápida) e [tag] limita a um assunto.
 */
class StudyViewModel(private val app: FlashcardsApp, scope: String, private val studyMode: StudyMode, private val tag: String?) : ViewModel() {
    private val repo = app.repo
    val groupId: Long? = if (Regex("^g\\d+$").matches(scope)) scope.drop(1).toLong() else null
    val deckId: Long? = if (scope == "all" || groupId != null) null else scope.toLongOrNull()
    val ui = MutableStateFlow(StudyUi())
    private var busy = false

    // Treino: as fichas já acertadas hoje ficam guardadas, para continuar de onde parou ao sair e entrar de novo.
    private val practiceKey = "$scope/${studyMode.route}/${tag ?: ""}"
    private val practiceDone = HashSet<Long>()
    private var practiceAll: List<Card> = emptyList()

    // Quando a ficha da vez apareceu, para medir o tempo de resposta. A "apresentação" muda a cada ficha mostrada,
    // inclusive quando a mesma ficha volta.
    private var shownKey: Pair<Long?, Int>? = null
    private var shownAt = 0L

    private fun markShown() {
        val s = ui.value
        val key = s.current?.id to s.answered
        if (key != shownKey) {
            shownKey = key
            shownAt = System.currentTimeMillis()
        }
    }

    private fun change(f: (StudyUi) -> StudyUi) {
        ui.update(f)
        markShown()
    }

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
            val full = when (studyMode) {
                StudyMode.DUE -> repo.buildQueue(deckIds, now, tag)
                StudyMode.MISSED -> repo.missedToday(deckIds, now, tag)
                StudyMode.CRAM -> repo.cramCards(deckIds, tag, now)
            }
            var queue = full
            val doneBefore = if (studyMode.practice) {
                practiceAll = full
                practiceDone += parsePracticeDone(app.prefs.practiceProgress(practiceKey), dayNumber(now))
                queue = full.filter { it.id !in practiceDone }
                if (queue.isEmpty()) { // tudo visto hoje: começa de novo
                    practiceDone.clear()
                    app.prefs.setPracticeProgress(practiceKey, null)
                    queue = full
                }
                full.size - queue.size
            } else {
                // Fichas já respondidas hoje que não voltam nesta fila (as de Errei/Difícil voltam e contam de novo).
                val inQueue = full.mapTo(HashSet()) { it.id }
                repo.studiedToday(deckIds, now, tag).count { it !in inQueue }
            }
            ui.update {
                it.copy(
                    title = title, loading = false, queue = queue.map { c -> c.id }, cards = queue.associateBy { c -> c.id },
                    total = queue.size, now = now, mode = repo.settings().learningMode, scheduler = repo.settings().scheduler, studyMode = studyMode, tag = tag,
                    typeDecks = repo.typeAnswerDecks(),
                    notes = repo.allNotes().associateBy { n -> n.id },
                    deckNames = app.db.dao().decks().associate { d -> d.id to d.name },
                    doneBefore = doneBefore,
                    resumed = studyMode.practice && doneBefore > 0,
                )
            }
            markShown()
        }
        viewModelScope.launch {
            repo.observeSettings().collect { s -> ui.update { it.copy(mode = s.learningMode, scheduler = s.scheduler) } }
        }
        viewModelScope.launch {
            app.secrets.apiKey.collect { k -> ui.update { it.copy(hasKey = k != null) } }
        }
    }

    fun flip() = ui.update { if (it.current != null) it.copy(flipped = true) else it }

    fun type(text: String) = ui.update { it.copy(typed = text) }

    /** "Não sei": vira a ficha no modo aprender (a resposta e a explicação em destaque, sem as notas). */
    fun dontKnow() = ui.update { if (it.current != null && !it.flipped) it.copy(flipped = true, learning = true, guessed = false) else it }

    /** "Entendi, próxima": o "Não sei" conta como Errei, então a ficha volta em 1 minuto para você tentar lembrar. */
    fun understood() {
        if (ui.value.learning) grade(1)
    }

    /** Pede ao Claude uma explicação da ficha da vez (só com a chave dos Ajustes, e só quando a pessoa toca). */
    fun explainWithAi() {
        val s = ui.value
        val card = s.current ?: return
        val key = app.secrets.apiKey.value ?: return
        if (s.ai == ExplainState.Busy) return
        ui.update { it.copy(ai = ExplainState.Busy) }
        viewModelScope.launch {
            val out = app.explainer.explain(key, labelMedia(card.front, keepDiagrams = true), labelMedia(card.back, keepDiagrams = true), s.deckNames[card.deckId], card.tags)
            val state = when (out) {
                is Explainer.Outcome.Text -> ExplainState.Done(out.text)
                is Explainer.Outcome.Failed -> ExplainState.Failed(out.message)
            }
            // Se a pessoa já passou para outra ficha, a resposta não vale mais.
            ui.update { cur -> if (cur.current?.id == card.id && cur.learning) cur.copy(ai = state) else cur }
        }
    }

    fun editExplanation(start: String) = ui.update { it.copy(editing = start) }

    fun typeExplanation(text: String) = ui.update { if (it.editing != null) it.copy(editing = text) else it }

    fun cancelExplanation() = ui.update { it.copy(editing = null) }

    /** Guarda a explicação na ficha (ou na nota, e então em todas as fichas dela) para as próximas vezes. */
    fun saveExplanation(text: String) {
        val card = ui.value.current ?: return
        val clean = text.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repo.saveExplanation(card, clean)
            ui.update { s ->
                val sameNote = { c: Card -> c.id == card.id || (card.noteId != null && c.noteId == card.noteId) }
                val notes = card.noteId?.let { id -> s.notes[id]?.let { n -> s.notes + (id to n.copy(explanation = clean)) } } ?: s.notes
                s.copy(
                    cards = s.cards.mapValues { (_, c) -> if (sameNote(c)) c.copy(explanation = clean) else c },
                    notes = notes,
                    editing = null,
                    ai = ExplainState.Idle,
                )
            }
        }
    }

    fun toggleGuess() = ui.update { if (it.flipped && !it.practice) it.copy(guessed = !it.guessed) else it }

    fun studyAhead() = change { it.copy(ahead = true, now = System.currentTimeMillis()) }

    /** Atualiza a hora (para a contagem regressiva e para as fichas que voltam do prazo). */
    fun tick() = change { it.copy(now = System.currentTimeMillis()) }

    fun grade(g: Grade) {
        val current = ui.value.current ?: return
        if (busy || !ui.value.flipped) return
        if (studyMode.practice) return practice(current.id, g)
        busy = true
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                // Grava mesmo se a pessoa sair da tela logo depois de responder (a tela fechando cancela o resto).
                val updated = withContext(NonCancellable) {
                    repo.gradeCard(current.id, g, now, answerDuration(shownAt, now), ui.value.guessed, unknown = ui.value.learning)
                }
                change { s ->
                    val rest = s.queue.filter { it != updated.id }
                    // Fichas ainda em aprendizado e com prazo curto voltam ao fim da fila desta sessão.
                    val again = updated.state == CardState.LEARNING && updated.due - now < 20 * MIN
                    s.copy(
                        cards = s.cards + (updated.id to updated),
                        queue = if (again) rest + updated.id else rest,
                        finished = s.finished + if (again) 0 else 1,
                        seen = s.seen + updated.id,
                        tally = s.tally + (g to (s.tally.getValue(g) + 1)),
                        missed = if (g == 1 && updated.id !in s.missed) s.missed + updated.id else s.missed,
                        flipped = false,
                        ahead = false,
                        typed = "",
                        guessed = false,
                        now = System.currentTimeMillis(),
                        unknownCount = s.unknownCount + if (s.learning) 1 else 0,
                        learning = false,
                        ai = ExplainState.Idle,
                        editing = null,
                    )
                }
            } finally {
                busy = false
            }
        }
    }

    /** Recomeça o treino do zero (esquece as fichas já vistas hoje). */
    fun restartPractice() {
        if (!studyMode.practice) return
        practiceDone.clear()
        app.prefs.setPracticeProgress(practiceKey, null)
        change {
            it.copy(
                queue = practiceAll.map { c -> c.id }, cards = practiceAll.associateBy { c -> c.id }, total = practiceAll.size,
                finished = 0, seen = emptySet(), tally = GRADES.associateWith { 0 }, missed = emptyList(), flipped = false, typed = "",
                learning = false, ai = ExplainState.Idle, editing = null, doneBefore = 0, resumed = false, unknownCount = 0,
            )
        }
    }

    /**
     * Resposta no treino: o agendamento não muda. "Errei" (1) volta para o fim da fila; o resto conta como acerto, e a
     * ficha fica guardada como vista hoje (para continuar de onde parou).
     */
    private fun practice(id: Long, g: Grade) = change { s ->
        val correct = g != 1
        if (correct && practiceDone.add(id)) {
            app.prefs.setPracticeProgress(practiceKey, formatPracticeDone(dayNumber(System.currentTimeMillis()), practiceDone))
        }
        s.copy(
            queue = practiceStep(s.queue, id, correct),
            finished = s.finished + if (correct) 1 else 0,
            seen = s.seen + id,
            tally = s.tally + (g to (s.tally.getValue(g) + 1)),
            missed = if (!correct && id !in s.missed) s.missed + id else s.missed,
            flipped = false,
            typed = "",
            unknownCount = s.unknownCount + if (s.learning) 1 else 0,
            learning = false,
            ai = ExplainState.Idle,
            editing = null,
        )
    }
}

@Composable
fun StudyScreen(scope: String, mode: String?, tag: String?, onLeave: () -> Unit) {
    val studyMode = StudyMode.fromRoute(mode)
    val vm = appViewModel(key = "study-$scope-${studyMode.route}-$tag") { StudyViewModel(it, scope, studyMode, tag) }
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
        ui.loading -> Page(eyebrow = ui.eyebrow, title = ui.title, small = true, actions = leave) { EmptyText("Carregando…") }

        ui.total == 0 -> Page(
            eyebrow = ui.eyebrow, title = ui.title, small = true, actions = leave,
            bottom = { Key("Voltar", onLeave, variant = KeyVariant.BAR) },
        ) { EmptyText(ui.emptyText) }

        next is Next.Wait -> {
            val (mm, ss) = formatCountdown(next.nextDue - ui.now)
            val n = next.waiting
            Page(
                eyebrow = ui.eyebrow, title = ui.title, small = true, actions = leave,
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
    val grades = if (ui.practice) listOf(1 to "Errei", 3 to "Acertei") else GRADES.map { it to GRADE_LABEL.getValue(it) }
    Page(
        eyebrow = ui.eyebrow, title = ui.title, small = true, actions = leave,
        bottom = { Key("▶ Concluir", onLeave, variant = KeyVariant.BAR) },
    ) {
        Panel(gap = 14.dp) {
            Label("Sessão concluída", onPanel = true)
            Seg(pct, digits = 3, size = 72.sp, onPanel = true)
            Label("% de acerto em $sum ${if (ui.practice) "respostas" else "revisões"}", onPanel = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((g, label) in grades) Label("$label ${t.getValue(g)}", color = GradeColors.fg(g))
            }
            if (ui.unknownCount > 0) Label("Não sabia ${ui.unknownCount} · contam como Errei", onPanel = true)
            if (ui.practice) Label("Treino: o agendamento das fichas não mudou.", onPanel = true)
            if (ui.missed.isNotEmpty()) {
                Label("Fichas que você errou (${ui.missed.size})", onPanel = true)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (id in ui.missed) Text("• ${labelMedia(ui.cards[id]?.front ?: "")}", style = Type.mono(14.sp))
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
    // Volta o foco para a tela ao virar a ficha (o campo de resposta some), para as teclas 1 a 4 funcionarem.
    LaunchedEffect(ui.flipped) { if (!ui.typing || ui.flipped) runCatching { focus.requestFocus() } }
    val note = current.noteId?.let { ui.notes[it] }
    val cloze = note?.takeIf { it.type == NoteType.CLOZE }
    val occ = note?.takeIf { it.type == NoteType.OCCLUSION }
    val occlusion = remember(occ) { occ?.let { Occlusion.parse(it.masks) } }
    val occImage = remember(occ) { occ?.let { firstImage(it.front) } }
    // No cloze, a resposta a digitar é só o trecho escondido; na oclusão, o rótulo da região.
    val expected = stripMedia(
        when {
            cloze != null -> clozeAnswer(cloze.front, current.ord)
            occlusion != null -> occlusion.answer(current.ord)
            else -> current.back
        },
    )
    val check = remember(current.id, ui.flipped, ui.typing) { if (ui.typing && ui.flipped) compareAnswer(ui.typed, expected) else null }
    val kind = when {
        cloze != null -> "Lacuna ${current.ord}"
        occ != null -> "Oclusão ${current.ord}"
        note != null && current.ord == 1 -> "Invertida"
        else -> null
    }

    val labels = remember(current, ui.flipped, ui.scheduler, ui.guessed) { ui.scheduler.labels(current.srs, System.currentTimeMillis(), ui.guessed) }
    val remaining = ui.queue.mapNotNull { ui.cards[it]?.state }
    val n = remaining.count { it == CardState.NEW }
    val a = remaining.count { it == CardState.LEARNING }
    val r = remaining.count { it == CardState.REVIEW }
    // O contador conta o dia: o que já foi feito antes de entrar nesta sessão entra na conta.
    val progress = studyProgress(ui.doneBefore, ui.finished, ui.seen.size, ui.total, current.id in ui.seen)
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
                if (ui.typing && !ui.flipped) return@onKeyEvent false // digitando: as teclas são do campo
                if (ui.learning) {
                    // Modo aprender: só "Entendi, próxima".
                    return@onKeyEvent when (e.key) {
                        HwKey.Spacebar, HwKey.Enter, HwKey.NumPadEnter, HwKey.One, HwKey.NumPad1 -> { vm.understood(); true }
                        else -> false
                    }
                }
                when (e.key) {
                    HwKey.N -> { vm.dontKnow(); true } // N de "não sei"
                    HwKey.Spacebar, HwKey.Enter, HwKey.NumPadEnter -> { vm.flip(); true }
                    HwKey.One, HwKey.NumPad1 -> { if (ui.flipped) grade(1); true }
                    HwKey.Two, HwKey.NumPad2 -> { if (ui.flipped) grade(if (ui.practice) 3 else 2); true }
                    HwKey.Three, HwKey.NumPad3 -> { if (ui.flipped) grade(3); true }
                    HwKey.Four, HwKey.NumPad4 -> { if (ui.flipped) grade(if (ui.practice) 3 else 4); true }
                    HwKey.C -> { vm.toggleGuess(); true } // C de "chutei"
                    else -> false
                }
            },
    ) {
        Page(
            eyebrow = ui.eyebrow, title = ui.title, small = true, actions = leave, scroll = false,
            bottom = {
                if (!ui.flipped && ui.typing) {
                    LcdField(
                        "Sua resposta", ui.typed, vm::type, showLabel = false, placeholder = "> DIGITE A RESPOSTA_",
                        style = Type.mono(18.sp, 0.04.em), capitalization = KeyboardCapitalization.None,
                        autoFocus = true, onDone = vm::flip,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Key("? Não sei", vm::dontKnow, Modifier.weight(1f), KeyVariant.OUTLINE)
                        Key("▶ Conferir", vm::flip, Modifier.weight(1.6f))
                    }
                } else if (!ui.flipped) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Key("? Não sei", vm::dontKnow, Modifier.weight(1f), KeyVariant.OUTLINE)
                        Key("▶ Mostrar resposta", vm::flip, Modifier.weight(1.6f))
                    }
                } else if (ui.learning) {
                    Key("▶ Entendi, próxima", vm::understood, variant = KeyVariant.BAR)
                    if (!ui.practice) Label("Conta como Errei: a ficha volta em 1 minuto para você tentar lembrar")
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ui.practice) {
                            // Treino: só "errei" (volta para o fim da fila) e "acertei".
                            GradeKey(1, "de novo", Modifier.weight(1f), dots = false) { grade(1) }
                            GradeKey(3, "ok", Modifier.weight(1f), label = "Acertei", dots = false) { grade(3) }
                        } else {
                            for (g in GRADES) GradeKey(g, labels.getValue(g), Modifier.weight(1f)) { grade(g) }
                        }
                    }
                    if (!ui.practice) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Chip("? Acertei, mas chutei", ui.guessed, vm::toggleGuess)
                            if (ui.guessed) Label("Bom e Fácil contam como Difícil", modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${pad(progress.pos, 2)}/${pad(progress.all, 2)}", style = Type.mono(12.sp, 0.1.em))
                // Cheio: fichas concluídas. Meio-tom: vistas, mas que ainda voltam nesta sessão.
                SegBar(
                    maxOf(1, progress.lit),
                    lcd.ink,
                    lcd.ink.copy(alpha = 0.16f),
                    Modifier.weight(1f),
                    partial = progress.seenLit,
                    partialColor = lcd.ink.copy(alpha = 0.45f),
                )
                Text("N${pad(n, 2)} A${pad(a, 2)} R${pad(r, 2)}", style = Type.mono(12.sp, 0.1.em))
            }
            if (ui.practice) Label("Treino: as respostas não mudam o agendamento")
            if (ui.resumed) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Label("Continuando: ${ui.doneBefore} já vistas hoje", modifier = Modifier.weight(1f))
                    Key("Recomeçar", vm::restartPractice, variant = KeyVariant.OUTLINE, compact = true)
                }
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
                                FaceHeader(listOfNotNull("Frente", kind).joinToString(" · "), tag, lcd.pm)
                                if (cloze != null) {
                                    ClozeText(clozeRender(cloze.front, current.ord, reveal = false), lcd.pt, lcd.panel, hidden = true)
                                } else if (occlusion != null && occImage != null) {
                                    Column(Modifier.padding(vertical = 14.dp)) {
                                        OcclusionImage(occImage.file, occImage.alt, occlusion, current.ord, reveal = false)
                                    }
                                } else {
                                    CardText(current.front, 38.sp)
                                }
                                Text(if (ui.typing) "DIGITE A RESPOSTA ABAIXO █" else "TOQUE PARA VER A RESPOSTA █", style = Type.mono(13.sp, 0.12.em), color = lcd.pm)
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
                                FaceHeader(listOfNotNull(if (ui.learning) "Aprender" else "Verso", kind).joinToString(" · "), tag, lcd.panel)
                                Column {
                                    if (cloze == null && occ == null) {
                                        MathText(listOf("> ${labelMedia(current.front)}" to false), Type.mono(13.sp, 0.06.em), Modifier.padding(bottom = 12.dp))
                                    }
                                    if (check != null && !ui.learning) TypedCheck(check, ui.typed.isBlank())
                                    if (cloze != null) {
                                        ClozeText(clozeRender(cloze.front, current.ord, reveal = true), lcd.panel, lcd.back, hidden = false)
                                        if (cloze.back.isNotBlank()) RichText(listOf(cloze.back to false), Type.mono(15.sp), Modifier.padding(bottom = 12.dp))
                                    } else if (occlusion != null && occImage != null) {
                                        Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            OcclusionImage(occImage.file, occImage.alt, occlusion, current.ord, reveal = true)
                                            occlusion.answer(current.ord).takeIf { it.isNotEmpty() }?.let { CardText(it, 28.sp) }
                                            occ?.back?.takeIf { it.isNotBlank() }?.let { RichText(listOf(it to false), Type.mono(15.sp)) }
                                        }
                                    } else {
                                        CardText(current.back, 28.sp)
                                    }
                                    if (ui.learning) {
                                        LearnPanel(current, ui, vm)
                                    } else if (current.explanation.isNotBlank()) {
                                        Explanation(current.explanation)
                                    }
                                }
                                Text(if (ui.learning) "LEIA, ENTENDA E SIGA █" else "QUÃO BEM VOCÊ LEMBROU?", style = Type.mono(13.sp, 0.12.em))
                            }
                        }
                    }
                }
            }
        }
        ui.editing?.let { text -> ExplanationDialog(text, vm::typeExplanation, { vm.saveExplanation(text) }, vm::cancelExplanation) }
    }
}

/**
 * Modo aprender: a explicação da ficha em destaque. Sem explicação, a pessoa escreve uma (funciona sem chave de API)
 * ou, se tiver chave, pede ao Claude; a da IA só fica na ficha se ela tocar em "Guardar na ficha".
 */
@Composable
private fun LearnPanel(card: Card, ui: StudyUi, vm: StudyViewModel) {
    val ai = ui.ai
    when {
        card.explanation.isNotBlank() -> Explanation(card.explanation, title = "Entenda", prominent = true)
        ai is ExplainState.Done -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Explanation(ai.text, title = "Explicação da IA", prominent = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Key("Guardar na ficha", { vm.saveExplanation(ai.text) }, Modifier.weight(1f), compact = true)
                Key("Editar", { vm.editExplanation(ai.text) }, Modifier.weight(1f), KeyVariant.OUTLINE, compact = true)
            }
        }
        else -> Column(
            Modifier
                .fillMaxWidth()
                .border(width = 2.dp, color = LocalContentColor.current.copy(alpha = 0.35f), shape = RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("ESTA FICHA AINDA NÃO TEM EXPLICAÇÃO", style = Type.mono(11.sp, 0.16.em))
            Text(
                "Escreva com suas palavras o porquê da resposta: explicar ajuda a aprender, e o texto aparece nas próximas vezes.",
                style = Type.mono(14.sp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Key("✎ Escrever", { vm.editExplanation("") }, Modifier.weight(1f), KeyVariant.OUTLINE, compact = true)
                if (ui.hasKey) {
                    val busy = ai == ExplainState.Busy
                    Key(if (busy) "Explicando…" else "Explicar com IA", vm::explainWithAi, Modifier.weight(1f), KeyVariant.OUTLINE, compact = true, enabled = !busy)
                }
            }
            if (ai is ExplainState.Failed) Text(ai.message, style = Type.mono(13.sp))
        }
    }
}

/** Escrever (ou ajustar) a explicação da ficha durante o estudo. */
@Composable
private fun ExplanationDialog(text: String, onChange: (String) -> Unit, onSave: () -> Unit, onClose: () -> Unit) {
    LcdDialog(onClose) {
        DialogTitle("Explicação da ficha")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LcdField("Explicação / por quê", text, onChange, singleLine = false, minLines = 4, style = Type.mono(16.sp), autoFocus = true)
            Hint("O raciocínio, um exemplo ou um jeito de lembrar. Fórmulas entre \\( e \\) aparecem desenhadas.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("Cancelar", onClose, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key("Guardar ▮", onSave, Modifier.weight(1f), enabled = text.isNotBlank())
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

/**
 * O que você digitou, comparado com a resposta: trechos iguais normais, os que sobraram riscados e os que
 * faltaram em destaque (invertidos, escuro sobre claro).
 */
@Composable
private fun TypedCheck(check: AnswerCheck, empty: Boolean) {
    val lcd = LocalLcd.current
    val text = buildAnnotatedString {
        for (p in check.parts) {
            val style = when (p.kind) {
                DiffKind.SAME -> SpanStyle()
                DiffKind.EXTRA -> SpanStyle(textDecoration = TextDecoration.LineThrough, color = lcd.panel.copy(alpha = 0.55f))
                DiffKind.MISSING -> SpanStyle(background = lcd.panel, color = lcd.back)
            }
            withStyle(style) { append(p.text) }
        }
    }
    Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            when {
                check.correct -> "SUA RESPOSTA · ✓ CERTO"
                empty -> "SUA RESPOSTA · (EM BRANCO)"
                else -> "SUA RESPOSTA · ✗ DIFERENTE"
            },
            style = Type.mono(11.sp, 0.16.em),
        )
        if (!empty) Text(text, style = Type.mono(18.sp))
    }
}

/** O "por quê" da resposta, separado por um fio, no verso da ficha. [prominent] no modo aprender: fio mais forte e letra maior. */
@Composable
private fun Explanation(text: String, title: String = "Por quê", prominent: Boolean = false) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(width = if (prominent) 3.dp else 2.dp, color = LocalContentColor.current.copy(alpha = if (prominent) 0.7f else 0.35f), shape = RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title.up(), style = Type.mono(11.sp, 0.16.em))
        RichText(text, Type.mono(if (prominent) 17.sp else 15.sp))
    }
}

/**
 * Texto de lacunas com o trecho da vez destacado (invertido: [markBg] de fundo, [markFg] na letra). O tamanho da
 * letra diminui em textos longos, que são comuns em lacunas (um parágrafo de livro, por exemplo). Com [hidden], o
 * destaque é a dica da lacuna escondida (texto, mesmo dentro de uma fórmula).
 */
@Composable
private fun ClozeText(parts: List<Pair<String, Boolean>>, markBg: androidx.compose.ui.graphics.Color, markFg: androidx.compose.ui.graphics.Color, hidden: Boolean) {
    val length = parts.sumOf { it.first.length }
    val size = when {
        length > 220 -> 20.sp
        length > 120 -> 24.sp
        length > 60 -> 28.sp
        else -> 34.sp
    }
    RichText(parts, Type.lcd(size).copy(lineHeight = size * 1.15), Modifier.padding(vertical = 14.dp), markBg, markFg, maskIsText = hidden)
}

@Composable
private fun CardText(text: String, size: androidx.compose.ui.unit.TextUnit) {
    // O texto da ficha fica como foi escrito: em caixa-alta, δ vira Δ, n vira N, "Co" vira "CO" (a notação perde o sentido).
    // Fórmulas entre \( \) ou \[ \] são desenhadas pelo KaTeX.
    RichText(text, Type.lcd(size).copy(lineHeight = size * 1.02), Modifier.padding(vertical = 14.dp))
}

/** Tecla de resposta: nome, prazo que ela vai gerar e de 1 a 4 quadradinhos acesos. */
@Composable
private fun GradeKey(
    g: Grade,
    due: String,
    modifier: Modifier,
    label: String = GRADE_LABEL.getValue(g),
    dots: Boolean = true,
    onClick: () -> Unit,
) {
    val fg = GradeColors.fg(g)
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier
            .heightIn(min = 80.dp)
            .clip(shape)
            .background(GradeColors.bg(g))
            .border(2.dp, fg, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = if (dots) "$label, volta em $due" else label }
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label.up(), style = Type.mono(13.sp, 0.06.em), color = fg, maxLines = 1)
        Text(due.up(), style = Type.lcd(28.sp).copy(lineHeight = 28.sp), color = fg, maxLines = 1)
        if (dots) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (i in 1..4) Box(Modifier.size(8.dp).background(if (i <= g) fg else fg.copy(alpha = 0.25f)))
            }
        }
        Spacer(Modifier)
    }
}
