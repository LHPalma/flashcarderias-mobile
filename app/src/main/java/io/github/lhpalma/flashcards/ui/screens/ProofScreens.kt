// Demonstrações em passagens: a lista do deck, o passo a passo e o editor.
package io.github.lhpalma.flashcards.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.core.ProofParse
import io.github.lhpalma.flashcards.core.ProofStep
import io.github.lhpalma.flashcards.core.ProofText
import io.github.lhpalma.flashcards.core.formatDue
import io.github.lhpalma.flashcards.core.labelMedia
import io.github.lhpalma.flashcards.core.mathPreview
import io.github.lhpalma.flashcards.core.parseMissed
import io.github.lhpalma.flashcards.core.parseProof
import io.github.lhpalma.flashcards.core.proofOptions
import io.github.lhpalma.flashcards.core.startOfDay
import io.github.lhpalma.flashcards.data.Proof
import io.github.lhpalma.flashcards.ui.components.ConfirmDialog
import io.github.lhpalma.flashcards.ui.components.DialogTitle
import io.github.lhpalma.flashcards.ui.components.EmptyText
import io.github.lhpalma.flashcards.ui.components.Hint
import io.github.lhpalma.flashcards.ui.components.IconKey
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import io.github.lhpalma.flashcards.ui.components.Label
import io.github.lhpalma.flashcards.ui.components.LcdDialog
import io.github.lhpalma.flashcards.ui.components.LcdField
import io.github.lhpalma.flashcards.ui.components.LcdIcons
import io.github.lhpalma.flashcards.ui.components.MathText
import io.github.lhpalma.flashcards.ui.components.OutlineBox
import io.github.lhpalma.flashcards.ui.components.Page
import io.github.lhpalma.flashcards.ui.components.Panel
import io.github.lhpalma.flashcards.ui.components.RichText
import io.github.lhpalma.flashcards.ui.components.up
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import io.github.lhpalma.flashcards.ui.theme.Type
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val FORMAT_HINT =
    "Primeiro o enunciado. Depois, para cada passagem: # pergunta, + linha certa, - linhas erradas e, se quiser, " +
        "? o porquê. Fórmulas entre \\( e \\)."

private fun passages(n: Int) = if (n == 1) "1 passagem" else "$n passagens"

/** O começo do enunciado, para a lista. */
private fun title(p: Proof): String {
    val text = (parseProof(p.source) as? ProofParse.Ok)?.proof?.statement ?: p.source
    return mathPreview(labelMedia(text), 160)
}

/** Se o dia da revisão já chegou. */
fun proofIsDue(p: Proof, now: Long): Boolean = p.due != null && p.due <= now

/** "em 3 d": quando é a revisão marcada para um dia que ainda não chegou. */
private fun inTime(due: Long, now: Long) = "em ${formatDue(due, startOfDay(now))}"

private fun status(p: Proof, now: Long): String {
    val total = (parseProof(p.source) as? ProofParse.Ok)?.proof?.steps?.size ?: return "COM ERRO NO TEXTO"
    val state = when {
        p.position > 0 || p.missed.isNotEmpty() -> "PAROU NA PASSAGEM ${p.position + 1} DE $total"
        p.doneAt != null -> "${total - parseMissed(p.lastMissed).size} DE $total DE PRIMEIRA"
        p.due != null -> passages(total).up()
        else -> "NOVA · ${passages(total).up()}"
    }
    val due = p.due ?: return state
    return "$state · " + if (proofIsDue(p, now)) "REVISAR HOJE" else "REVISÃO ${inTime(due, now).up()}"
}

/* ---------- lista ---------- */

class ProofsViewModel(private val app: FlashcardsApp, private val deckId: Long) : ViewModel() {
    val proofs = app.repo.observeProofsOfDeck(deckId).map<List<Proof>, List<Proof>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun create(source: String) = viewModelScope.launch { app.repo.saveProof(deckId, null, source) }
}

@Composable
fun ProofsScreen(deckId: Long, onBack: () -> Unit, open: (Long) -> Unit) {
    val vm = appViewModel(key = "proofs-$deckId") { ProofsViewModel(it, deckId) }
    val proofs by vm.proofs.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val lcd = LocalLcd.current

    Page(
        title = "Demonstrações",
        small = true,
        onBack = onBack,
        scroll = false,
        bottom = { Key("[+] Nova demonstração", { creating = true }, Modifier.fillMaxWidth()) },
    ) {
        val list = proofs
        when {
            list == null -> EmptyText("Carregando…")
            list.isEmpty() -> EmptyText("Nenhuma demonstração neste deck.")
            else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val now = System.currentTimeMillis()
                // As que vencem hoje vêm primeiro.
                items(list.sortedBy { !proofIsDue(it, now) }, key = { it.id }) { p ->
                    val shape = RoundedCornerShape(10.dp)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(lcd.bg)
                            .border(2.dp, lcd.panel, shape)
                            .clickable(onClickLabel = "Abrir demonstração") { open(p.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(remember(p) { status(p, now) }, style = Type.mono(11.sp, 0.14.em), color = lcd.muted)
                        MathText(listOf(remember(p.source) { title(p) } to false), Type.mono(16.sp))
                    }
                }
            }
        }
    }
    if (creating) ProofEditor(null, onSave = { vm.create(it) }, onDelete = {}, onClose = { creating = false })
}

/* ---------- passo a passo ---------- */

class ProofViewModel(private val app: FlashcardsApp, private val proofId: Long) : ViewModel() {
    data class Ui(val loaded: Boolean = false, val proof: Proof? = null)

    val ui = app.repo.observeProof(proofId).map { Ui(true, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Ui())

    /** Alternativas erradas já tentadas na passagem atual. */
    val tried = MutableStateFlow<Set<String>>(emptySet())

    /** Passagens erradas da tentativa que acabou de terminar; nulo enquanto há passagem para responder. */
    val finished = MutableStateFlow<Set<Int>?>(null)

    fun pick(proof: Proof, step: ProofStep, option: String) = viewModelScope.launch {
        val correct = option == step.answer
        if (!correct) tried.value = tried.value + option
        val missed = app.repo.answerProof(proofId, proof.runs, proof.position, correct)
        if (correct) tried.value = emptySet()
        if (missed != null) finished.value = missed
    }

    fun restart() {
        tried.value = emptySet()
        finished.value = null
    }

    fun save(deckId: Long, source: String) = viewModelScope.launch {
        restart()
        app.repo.saveProof(deckId, proofId, source)
    }

    fun delete(after: () -> Unit) = viewModelScope.launch {
        app.repo.deleteProof(proofId)
        after()
    }
}

@Composable
fun ProofScreen(proofId: Long, onBack: () -> Unit) {
    val vm = appViewModel(key = "proof-$proofId") { ProofViewModel(it, proofId) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val tried by vm.tried.collectAsStateWithLifecycle()
    val finished by vm.finished.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(false) }

    val proof = ui.proof
    if (proof == null) {
        Page(title = "Demonstração", small = true, onBack = onBack) {
            EmptyText(if (ui.loaded) "Demonstração não encontrada." else "Carregando…")
        }
        return
    }
    val parsed = remember(proof.source) { parseProof(proof.source) }
    val text = (parsed as? ProofParse.Ok)?.proof
    val done = finished
    val position = if (text == null) 0 else if (done != null) text.steps.size else proof.position.coerceIn(0, text.steps.size - 1)

    Page(
        title = "Demonstração",
        eyebrow = when {
            text == null -> "COM ERRO"
            done != null -> "COMPLETA"
            else -> "PASSAGEM ${position + 1} DE ${text.steps.size}"
        },
        small = true,
        onBack = onBack,
        scroll = false,
        actions = { IconKey(LcdIcons.More, "Editar demonstração", { editing = true }) },
    ) {
        if (text == null) {
            EmptyText((parsed as ProofParse.Error).message)
        } else {
            ProofBody(text, proof, position, tried, done, onPick = { vm.pick(proof, text.steps[position], it) }, onRestart = vm::restart, onBack = onBack)
        }
    }
    if (editing) {
        ProofEditor(proof.source, onSave = { vm.save(proof.deckId, it) }, onDelete = { vm.delete(onBack) }, onClose = { editing = false })
    }
}

/** O enunciado, as linhas já demonstradas e a passagem da vez (ou o resultado). */
@Composable
private fun ProofBody(
    text: ProofText,
    proof: Proof,
    position: Int,
    tried: Set<String>,
    done: Set<Int>?,
    onPick: (String) -> Unit,
    onRestart: () -> Unit,
    onBack: () -> Unit,
) {
    val list = rememberLazyListState()
    // Cada passagem nova traz a pergunta para a tela (o item 0 é o enunciado).
    LaunchedEffect(position, done != null) { if (position > 0) list.animateScrollToItem(position + 1) else list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "statement") { Panel { RichText(text.statement, Type.mono(17.sp)) } }
        items(position, key = { "line-$it" }) { i ->
            OutlineBox(gap = 6.dp) {
                Label("${i + 1}. ${if (done != null && i in done) "errou antes de acertar" else "ok"}")
                RichText(text.steps[i].answer, Type.mono(16.sp))
            }
        }
        if (done == null) {
            val step = text.steps[position]
            item(key = "question-$position") {
                if (step.question.isEmpty()) Label("Qual é a próxima linha?") else RichText(step.question, Type.mono(16.sp))
            }
            val options = proofOptions(step, proof.id * 1_000_003 + proof.runs * 101L + position)
            items(options, key = { "option-$position-$it" }) { option ->
                Option(option, wrong = option in tried) { onPick(option) }
            }
            if (tried.isNotEmpty()) {
                item(key = "why-$position") {
                    OutlineBox(gap = 6.dp) {
                        Label("Não é essa")
                        if (step.why.isEmpty()) Text("Tente outra.", style = Type.mono(14.sp)) else RichText(step.why, Type.mono(14.sp))
                    }
                }
            }
        } else {
            item(key = "result") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Panel {
                        Label("■ Demonstração completa", onPanel = true)
                        Text(
                            "${text.steps.size - done.size} de ${text.steps.size} de primeira." +
                                if (done.isEmpty()) "" else " Reveja: ${done.sorted().joinToString(", ") { "${it + 1}" }}.",
                            style = Type.mono(15.sp),
                        )
                        val now = System.currentTimeMillis()
                        proof.due?.takeIf { it > now }?.let { Text("Próxima revisão ${inTime(it, now)}.", style = Type.mono(15.sp)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Key("Refazer", onRestart, Modifier.weight(1f), KeyVariant.OUTLINE)
                        Key("Voltar à lista", onBack, Modifier.weight(1f))
                    }
                }
            }
        }
        item(key = "end") { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun Option(text: String, wrong: Boolean, onClick: () -> Unit) {
    val lcd = LocalLcd.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(2.dp, if (wrong) lcd.muted else lcd.panel, shape)
            .clickable(enabled = !wrong, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (wrong) Label("✕ errada")
        RichText(text, Type.mono(16.sp))
    }
}

/* ---------- editor ---------- */

/** [source] nulo = demonstração nova. */
@Composable
private fun ProofEditor(source: String?, onSave: (String) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    var text by remember { mutableStateOf(source ?: "") }
    var confirm by remember { mutableStateOf(false) }
    val parsed = remember(text) { parseProof(text) }
    LcdDialog(onClose) {
        DialogTitle(if (source == null) "Nova demonstração" else "Editar demonstração")
        LcdField(
            "Texto da demonstração", text, { text = it }, singleLine = false, minLines = 10, style = Type.mono(14.sp),
            autoFocus = source == null, capitalization = KeyboardCapitalization.None,
            placeholder = "Enunciado\n\n# pergunta\n+ linha certa\n- linha errada\n? por quê",
        )
        Hint(FORMAT_HINT)
        if (text.isNotBlank()) {
            Label(
                when (parsed) {
                    is ProofParse.Ok -> passages(parsed.proof.steps.size)
                    is ProofParse.Error -> parsed.message
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (source != null) Key("Excluir", { confirm = true }, variant = KeyVariant.OUTLINE)
            Key("Cancelar", onClose, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key("Salvar ▮", { onSave(text.trim()); onClose() }, Modifier.weight(1f), enabled = parsed is ProofParse.Ok)
        }
    }
    if (confirm) {
        ConfirmDialog(
            "Excluir demonstração", "Excluir esta demonstração? Não dá para desfazer.", "Excluir",
            onConfirm = { onDelete(); onClose() }, onDismiss = { confirm = false },
        )
    }
}
