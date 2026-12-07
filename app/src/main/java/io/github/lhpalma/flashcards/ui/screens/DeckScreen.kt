package io.github.lhpalma.flashcards.ui.screens

import androidx.compose.runtime.rememberCoroutineScope
import io.github.lhpalma.flashcards.writeDeck
import io.github.lhpalma.flashcards.readDeckText
import io.github.lhpalma.flashcards.ui.components.MathText
import io.github.lhpalma.flashcards.ui.components.RichText
import io.github.lhpalma.flashcards.core.hasImage
import io.github.lhpalma.flashcards.core.hasMedia
import io.github.lhpalma.flashcards.core.labelMedia
import io.github.lhpalma.flashcards.core.mathPreview
import android.app.DatePickerDialog
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.clock
import io.github.lhpalma.flashcards.core.CardState
import io.github.lhpalma.flashcards.core.endOfDay
import io.github.lhpalma.flashcards.core.formatDue
import io.github.lhpalma.flashcards.core.Algorithm
import io.github.lhpalma.flashcards.core.DAY_MS
import io.github.lhpalma.flashcards.core.recallChance
import io.github.lhpalma.flashcards.core.LEECH_LAPSES
import io.github.lhpalma.flashcards.core.MONTHS
import io.github.lhpalma.flashcards.core.WEEKDAYS
import io.github.lhpalma.flashcards.core.daysUntil
import io.github.lhpalma.flashcards.core.startOfDay
import io.github.lhpalma.flashcards.core.weekdayIndex
import io.github.lhpalma.flashcards.core.NoteType
import io.github.lhpalma.flashcards.core.Occlusion
import io.github.lhpalma.flashcards.core.clozeNumbers
import io.github.lhpalma.flashcards.core.normalizeCloze
import io.github.lhpalma.flashcards.core.clozeRender
import io.github.lhpalma.flashcards.core.hasMath
import io.github.lhpalma.flashcards.core.wrapCloze
import io.github.lhpalma.flashcards.core.StudyMode
import io.github.lhpalma.flashcards.core.naturalCompare
import io.github.lhpalma.flashcards.core.groupPath
import io.github.lhpalma.flashcards.core.isLeech
import io.github.lhpalma.flashcards.core.parseAnki
import io.github.lhpalma.flashcards.core.slug
import io.github.lhpalma.flashcards.core.stageBuckets
import io.github.lhpalma.flashcards.core.toAnki
import io.github.lhpalma.flashcards.core.waitingText
import io.github.lhpalma.flashcards.data.Card
import io.github.lhpalma.flashcards.data.Deck
import io.github.lhpalma.flashcards.data.DeckCounts
import io.github.lhpalma.flashcards.data.Group
import io.github.lhpalma.flashcards.data.Note
import io.github.lhpalma.flashcards.ui.components.Chip
import io.github.lhpalma.flashcards.ui.components.Choice
import io.github.lhpalma.flashcards.ui.components.ConfirmDialog
import io.github.lhpalma.flashcards.ui.components.DialogTitle
import io.github.lhpalma.flashcards.ui.components.EmptyText
import io.github.lhpalma.flashcards.ui.components.FieldLabel
import io.github.lhpalma.flashcards.ui.components.GroupSelect
import io.github.lhpalma.flashcards.ui.components.Hint
import io.github.lhpalma.flashcards.ui.components.IconKey
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import io.github.lhpalma.flashcards.ui.components.Label
import io.github.lhpalma.flashcards.ui.components.LcdDialog
import io.github.lhpalma.flashcards.ui.components.LcdField
import io.github.lhpalma.flashcards.ui.components.LcdValueField
import io.github.lhpalma.flashcards.ui.components.LcdIcons
import io.github.lhpalma.flashcards.ui.components.OutlineBox
import io.github.lhpalma.flashcards.ui.components.Panel
import io.github.lhpalma.flashcards.ui.components.Seg
import io.github.lhpalma.flashcards.ui.components.Page
import io.github.lhpalma.flashcards.ui.components.up
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import io.github.lhpalma.flashcards.ui.theme.Type
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DeckUi(
    val loaded: Boolean = false,
    val deck: Deck? = null,
    val groups: List<Group> = emptyList(),
    val cards: List<Card> = emptyList(),
    val counts: DeckCounts = DeckCounts.EMPTY,
    val notes: Map<Long, Note> = emptyMap(),
    val fsrs: Boolean = false, // mostra a chance de lembrar de cada ficha
    val unknown: Map<Long, Int> = emptyMap(), // quantas vezes cada ficha foi aberta com "Não sei"
) {
    fun noteOf(c: Card): Note? = c.noteId?.let { notes[it] }
}

class DeckViewModel(private val app: FlashcardsApp, private val deckId: Long) : ViewModel() {
    private val repo = app.repo
    val status = MutableStateFlow("")

    val ui = combine(
        repo.observeDeck(deckId),
        repo.observeGroups(),
        repo.observeCardsOfDeck(deckId),
        repo.observeCounts(clock(20_000)).map { it[deckId] ?: DeckCounts.EMPTY },
        combine(repo.observeNotesOfDeck(deckId), repo.observeSettings(), repo.observeUnknownCounts(deckId)) { list, s, unknown ->
            Triple(list.associateBy { it.id }, s.algorithm == Algorithm.FSRS, unknown)
        },
    ) { deck, groups, cards, counts, (notes, fsrs, unknown) -> DeckUi(true, deck, groups, cards, counts, notes, fsrs, unknown) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeckUi())

    /**
     * Salva o que veio do editor. Nota existente: edita a nota (e as fichas dela). Lacunas, oclusão ou "invertida" numa ficha
     * nova ou avulsa: cria a nota (a ficha avulsa vira a primeira ficha dela). O resto é uma ficha avulsa comum.
     */
    fun save(card: Card?, note: Note?, d: NoteDraft) = viewModelScope.launch {
        when {
            note != null -> repo.saveNote(deckId, note, note.type, d.front, d.back, d.explanation, d.tags, d.reverse, masks = d.masks)
            d.type != NoteType.BASIC || d.reverse ->
                repo.saveNote(deckId, null, d.type, d.front, d.back, d.explanation, d.tags, d.reverse, fromCard = card, masks = d.masks)
            else -> repo.saveCard(deckId, card, d.front, d.back, d.tags, d.explanation)
        }
    }

    val proofs = repo.observeProofsOfDeck(deckId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(card: Card, note: Note?) = viewModelScope.launch {
        if (note != null) repo.deleteNote(note.id) else repo.deleteCard(card.id)
    }
    fun rename(name: String) = viewModelScope.launch { repo.renameDeck(deckId, name) }
    fun move(groupId: Long?) = viewModelScope.launch { repo.moveDeck(deckId, groupId) }
    fun setTypeAnswer(on: Boolean) = viewModelScope.launch { repo.setTypeAnswer(deckId, on) }
    fun setExamDate(date: Long?) = viewModelScope.launch { repo.setExamDate(deckId, date) }

    fun importTxt(uri: Uri) = viewModelScope.launch {
        val name = app.files.displayName(uri)
        val parsed = runCatching { parseAnki(app.readDeckText(uri)) }.getOrNull()
        if (parsed == null || parsed.cards.isEmpty()) {
            status.value = "Não encontrei fichas em $name."
            return@launch
        }
        val n = repo.addCards(deckId, parsed.cards)
        val skipped = parsed.cards.size - n
        status.value = "$n fichas novas de $name${if (skipped > 0) " ($skipped já existiam)" else ""}."
    }

    /** O deck tem imagem? Então exporta em `.zip`, com as imagens. */
    suspend fun exportsZip(): Boolean = repo.ankiRows(deckId).any { hasImage(it.front + it.back + it.explanation) }

    /** Exporta no formato do Anki, com o caminho de grupos ("Livros::Meu Livro"); com [zip], junto com as imagens. */
    fun exportTxt(uri: Uri, zip: Boolean) = viewModelScope.launch {
        val s = ui.value
        val deck = s.deck ?: return@launch
        val path = groupPath(s.groups, deck.groupId) + deck.name
        status.value = try {
            app.writeDeck(uri, "${slug(deck.name)}.txt", toAnki(path.joinToString("::"), repo.ankiRows(deckId)), zip)
            "Deck exportado."
        } catch (e: Exception) {
            "Não consegui salvar o arquivo."
        }
    }

    fun deleteDeck(after: () -> Unit) = viewModelScope.launch {
        repo.deleteDeck(deckId)
        after()
    }
}

private fun stateLabel(c: Card, now: Long): String = when (c.state) {
    CardState.NEW -> "NOVA"
    CardState.LEARNING -> "APRENDENDO"
    CardState.REVIEW -> if (c.due <= endOfDay(now)) "REVISAR HOJE" else "REVISÃO EM ${formatDue(c.due, now).up()}"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeckScreen(
    deckId: Long,
    onBack: () -> Unit,
    study: (String) -> Unit,
    generate: () -> Unit = {},
    generated: Int = 0,
    onGeneratedShown: () -> Unit = {},
    openProofs: () -> Unit = {},
) {
    val vm = appViewModel(key = "deck-$deckId") { DeckViewModel(it, deckId) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val proofs by vm.proofs.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(generated) {
        if (generated > 0) {
            vm.status.value = if (generated == 1) "1 ficha gerada com IA entrou no deck." else "$generated fichas geradas com IA entraram no deck."
            onGeneratedShown()
        }
    }
    val lcd = LocalLcd.current
    var query by rememberSaveable { mutableStateOf("") }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var onlyLeeches by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Card?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var customStudy by remember { mutableStateOf(false) }

    val deck = ui.deck
    if (!ui.loaded || deck == null) {
        Page(title = if (ui.loaded) "Deck" else "…", onBack = onBack) {
            EmptyText(if (ui.loaded) "Deck não encontrado." else "Carregando…")
        }
        return
    }

    val all = ui.cards
    val now = System.currentTimeMillis()
    val tags = remember(all) {
        val count = HashMap<String, Int>()
        all.forEach { c -> c.tags.forEach { t -> count[t] = (count[t] ?: 0) + 1 } }
        // tags presentes em todas as fichas não ajudam a filtrar
        count.entries.filter { all.size < 2 || it.value < all.size }.sortedByDescending { it.value }.map { it.key to it.value }
    }
    val buckets = remember(all) { stageBuckets(all.map { it.state to it.interval }) }
    val max = maxOf(1, buckets.maxOf { it.count })
    val q = query.trim().lowercase()
    val leeches = remember(all) { all.count { isLeech(it.lapses) } }
    val shown = remember(all, q, tag, onlyLeeches) {
        all.mapIndexed { i, c -> (i + 1) to c }
            .filter { (_, c) ->
                (tag == null || tag in c.tags) &&
                    (!onlyLeeches || isLeech(c.lapses)) &&
                    (q.isEmpty() || "${c.front} ${c.back}".lowercase().contains(q))
            }
    }
    val toStudy = ui.counts.todo
    val path = groupPath(ui.groups, deck.groupId) // grupos acima deste deck, da raiz até o mais próximo

    Page(
        title = deck.name,
        small = true,
        eyebrow = "${if (path.isNotEmpty()) path.joinToString(" / ") else "DECK"} // ${pad(all.size, 3)} FICHAS",
        onBack = onBack,
        status = status,
        scroll = false,
        actions = { IconKey(LcdIcons.More, "Opções do deck", { menu = true }) },
    ) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "hist") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("Distribuição por estágio")
                    Row(
                        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = buckets.joinToString(", ") { "${it.label}: ${it.count}" } },
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (b in buckets) {
                            val lit = if (b.count == 0) 0 else maxOf(1, Math.round(b.count.toFloat() / max * 10))
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                for (i in 0 until 10) {
                                    Box(Modifier.fillMaxWidth().widthIn(max = 38.dp).height(11.dp).background(if (10 - i <= lit) lcd.ink else lcd.ink.copy(alpha = 0.16f)))
                                }
                                Text(pad(b.count, 2), style = Type.lcd(24.sp).copy(lineHeight = 24.sp), modifier = Modifier.padding(top = 4.dp))
                                Text(b.label, style = Type.mono(11.sp, 0.08.em), color = lcd.muted, maxLines = 1)
                            }
                        }
                    }
                }
            }
            item(key = "actions") {
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (toStudy > 0) {
                        Key("▶ Estudar · $toStudy", { study(deckId.toString()) }, Modifier.weight(1f))
                    } else {
                        val c = ui.counts
                        Key(
                            if (c.waiting > 0 && c.nextDue != null) waitingText(c.waiting, c.nextDue, now) else "Nada para hoje ■",
                            {}, Modifier.weight(1f), compact = true, enabled = false,
                        )
                    }
                    Key("[+] Nova ficha", { editing = null; editorOpen = true }, Modifier.weight(1f), KeyVariant.OUTLINE)
                }
            }
            item(key = "custom") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (all.isNotEmpty()) Key("Estudo personalizado", { customStudy = true }, Modifier.weight(1f), KeyVariant.OUTLINE, compact = true)
                    Key("Gerar com IA", generate, Modifier.weight(1f), KeyVariant.OUTLINE, compact = true)
                }
            }
            item(key = "proofs") {
                val toReview = proofs.count { proofIsDue(it, System.currentTimeMillis()) }
                Key(
                    when {
                        toReview > 0 -> "Demonstrações · $toReview para revisar"
                        proofs.isNotEmpty() -> "Demonstrações · ${proofs.size}"
                        else -> "Demonstrações"
                    },
                    openProofs, Modifier.fillMaxWidth(), KeyVariant.OUTLINE, compact = true,
                )
            }
            deck.examDate?.let { exam ->
                item(key = "exam") { ExamPanel(exam, all, now, onRemove = { vm.setExamDate(null) }) }
            }
            if (leeches > 0) {
                item(key = "leeches") {
                    OutlineBox(gap = 10.dp) {
                        Label("Fichas problemáticas · $leeches")
                        Text(
                            "${if (leeches == 1) "1 ficha foi errada" else "$leeches fichas foram erradas"} $LEECH_LAPSES vezes ou mais. " +
                                "Ficha que você erra sempre costuma estar mal formulada: tente reescrever, dividir em fichas menores " +
                                "ou adicionar uma explicação.",
                            style = Type.mono(14.sp),
                        )
                        Key(
                            if (onlyLeeches) "Ver todas as fichas" else "Ver as problemáticas",
                            { onlyLeeches = !onlyLeeches },
                            Modifier.fillMaxWidth(),
                            if (onlyLeeches) KeyVariant.SOLID else KeyVariant.OUTLINE,
                        )
                    }
                }
            }
            item(key = "search") {
                LcdField(
                    "Buscar nas fichas", query, { query = it }, showLabel = false, placeholder = "> BUSCAR_",
                    style = Type.mono(16.sp, 0.08.em), capitalization = KeyboardCapitalization.None,
                )
            }
            if (tags.isNotEmpty()) {
                item(key = "tags") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Todas ${all.size}", tag == null) { tag = null }
                        for ((t, n) in tags) Chip("$t $n", tag == t) { tag = if (tag == t) null else t }
                    }
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") { EmptyText(if (all.isEmpty()) "Deck vazio. Crie a primeira ficha." else "Nenhuma ficha encontrada.") }
            } else {
                items(shown, key = { it.second.id }) { (n, c) ->
                    CardRow(n, c, ui.noteOf(c), now, ui.fsrs, ui.unknown[c.id] ?: 0) { editing = c; editorOpen = true }
                }
            }
            item(key = "end") { Spacer(Modifier.height(8.dp)) }
        }
    }

    if (editorOpen) {
        val card = editing
        val note = card?.let { ui.noteOf(it) }
        NoteEditor(
            card = card,
            note = note,
            noteCards = note?.let { n -> all.count { it.noteId == n.id } } ?: 1,
            onSave = { d -> vm.save(card, note, d) },
            onDelete = { card?.let { vm.delete(it, note) } },
            onClose = { editorOpen = false },
        )
    }
    if (customStudy) {
        CustomStudyDialog(
            tags = remember(all) { all.flatMap { it.tags }.distinct().sortedWith { a, b -> naturalCompare(a, b) } },
            onStart = { mode, t ->
                customStudy = false
                study("$deckId?mode=${mode.route}" + (t?.let { "&tag=${Uri.encode(it)}" } ?: ""))
            },
            onClose = { customStudy = false },
        )
    }
    if (menu) {
        DeckMenu(
            deck = deck,
            groups = ui.groups,
            onRename = vm::rename,
            onMove = vm::move,
            onTypeAnswer = vm::setTypeAnswer,
            onExamDate = vm::setExamDate,
            onImport = vm::importTxt,
            onExport = vm::exportTxt,
            exportsZip = vm::exportsZip,
            onDelete = { vm.deleteDeck(onBack) },
            onClose = { menu = false },
        )
    }
}

/** "SEX 11 DEZ". */
private fun examLabel(exam: Long): String {
    val d = java.time.Instant.ofEpochMilli(exam).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    return "${WEEKDAYS[d.weekdayIndex()]} ${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}"
}

/** Contagem regressiva da prova e o que falta revisar antes dela. */
@Composable
private fun ExamPanel(exam: Long, cards: List<Card>, now: Long, onRemove: () -> Unit) {
    val left = daysUntil(now, exam)
    val examDay = startOfDay(exam)
    val fresh = cards.count { it.state == CardState.NEW }
    val pending = cards.count { it.state != CardState.NEW && it.due < examDay } // ainda têm uma revisão antes da prova
    Panel(gap = 10.dp) {
        Label("Prova · ${examLabel(exam)}", onPanel = true)
        when {
            left > 0 -> {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Seg(left, digits = 2, size = 50.sp, onPanel = true)
                    Label(if (left == 1) "dia: é amanhã" else "dias", onPanel = true, modifier = Modifier.padding(bottom = 8.dp))
                }
                Text(
                    "Faltam $pending ${if (pending == 1) "ficha" else "fichas"} para revisar antes da prova" +
                        (if (fresh > 0) " e $fresh ${if (fresh == 1) "nova" else "novas"} para ver." else "."),
                    style = Type.mono(14.sp),
                )
            }
            left == 0 -> Text("A prova é hoje. Boa sorte!", style = Type.mono(14.sp))
            else -> {
                Text("A prova já passou: o agendamento normal voltou.", style = Type.mono(14.sp))
                Key("Tirar a prova", onRemove, variant = KeyVariant.LIT_OUTLINE)
            }
        }
    }
}

@Composable
private fun CardRow(n: Int, c: Card, note: Note?, now: Long, fsrs: Boolean, unknown: Int, onClick: () -> Unit) {
    val lcd = LocalLcd.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(lcd.bg)
            .border(2.dp, lcd.panel, shape)
            .clickable(onClickLabel = "Editar ficha", onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            buildString {
                append("#${pad(n, 3)} · ${stateLabel(c, now)}")
                when {
                    note?.type == NoteType.CLOZE -> append(" · LACUNA ${c.ord}")
                    note?.type == NoteType.OCCLUSION -> append(" · OCLUSÃO ${c.ord}")
                    note != null && c.ord == 1 -> append(" · INVERTIDA")
                }
                if (fsrs) recallChance(c.srs, now)?.let { append(" · LEMBRA ${Math.round(it * 100)}%") }
                if (isLeech(c.lapses)) append(" · ERRADA ${c.lapses}×")
                // "Esqueci" (errou depois de saber) e "nunca soube" (abriu com "Não sei") pedem remédios diferentes.
                if (unknown > 0) append(" · NÃO SABIA ${unknown}×")
                if (c.explanation.isNotBlank()) append(" · + POR QUÊ")
                if (c.tags.isNotEmpty()) append(" · " + c.tags.joinToString(" · "))
            }.up(),
            style = Type.mono(11.sp, 0.14.em),
            color = lcd.muted,
        )
        // Fórmulas desenhadas pelo KaTeX também na lista (sem fórmula, o MathText é um Text comum).
        val front = remember(c.front) { mathPreview(labelMedia(c.front), 220) }
        val back = remember(c.back) { mathPreview(labelMedia(c.back), 140) }
        MathText(listOf(front to false), Type.lcd(24.sp))
        MathText(listOf("> $back" to false), Type.mono(14.sp))
    }
}

/** O que o editor devolve ao salvar. */
data class NoteDraft(
    val type: NoteType,
    val front: String,
    val back: String,
    val explanation: String,
    val tags: List<String>,
    val reverse: Boolean,
    /** Regiões da oclusão de imagem ([Occlusion] em JSON); vazio nos outros tipos. */
    val masks: String = "",
)

/**
 * Editor de fichas e notas. Uma ficha nova pode ser "frente e verso" (com a opção de criar também a invertida) ou
 * "lacunas" (cada trecho escondido vira uma ficha) ou "oclusão" (regiões escondidas numa imagem, cada grupo vira uma
 * ficha). Ao editar uma ficha que veio de uma nota, edita a nota inteira.
 * [noteCards]: quantas fichas a nota tem hoje (para o aviso de exclusão).
 */
@Composable
private fun NoteEditor(card: Card?, note: Note?, noteCards: Int, onSave: (NoteDraft) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    var type by remember { mutableStateOf(note?.type ?: NoteType.BASIC) }
    var front by remember { mutableStateOf(note?.takeIf { it.type == NoteType.BASIC }?.front ?: card?.front ?: "") }
    var clozeText by remember { mutableStateOf(TextFieldValue(note?.takeIf { it.type == NoteType.CLOZE }?.front ?: "")) }
    var occImage by remember { mutableStateOf(note?.takeIf { it.type == NoteType.OCCLUSION }?.front ?: "") }
    var occlusion by remember { mutableStateOf(Occlusion.parse(note?.masks ?: "")) }
    var pickOccImage by remember { mutableStateOf(false) }
    var back by remember { mutableStateOf(note?.back ?: card?.back ?: "") }
    var reverse by remember { mutableStateOf(note?.reverse ?: false) }
    var explanation by remember { mutableStateOf(note?.explanation ?: card?.explanation ?: "") }
    var tags by remember { mutableStateOf((note?.tags ?: card?.tags)?.joinToString(" ") ?: "") }
    var confirm by remember { mutableStateOf(false) }
    var addImage by remember { mutableStateOf(false) }
    var addDiagram by remember { mutableStateOf(false) }
    val holes = remember(clozeText.text) { clozeNumbers(normalizeCloze(clozeText.text)).size }
    val valid = when (type) {
        NoteType.BASIC -> front.isNotBlank() && back.isNotBlank()
        NoteType.CLOZE -> holes > 0
        NoteType.OCCLUSION -> firstImage(occImage) != null && occlusion.masks.isNotEmpty()
    }
    val save = {
        if (valid) {
            onSave(
                NoteDraft(
                    type = type,
                    front = when (type) {
                        NoteType.CLOZE -> clozeText.text
                        NoteType.OCCLUSION -> occImage
                        NoteType.BASIC -> front
                    }.trim(),
                    back = back.trim(),
                    explanation = explanation.trim(),
                    tags = tags.trim().split(Regex("\\s+")).filter { it.isNotEmpty() },
                    reverse = reverse,
                    masks = if (type == NoteType.OCCLUSION) occlusion.toJson() else "",
                ),
            )
            onClose()
        }
    }
    LcdDialog(onClose) {
        DialogTitle(
            when {
                note?.type == NoteType.CLOZE -> "Editar lacunas"
                note?.type == NoteType.OCCLUSION -> "Editar oclusão"
                card != null -> "Editar ficha"
                else -> "Nova ficha"
            },
        )
        // O tipo só se escolhe ao criar: trocar o tipo de uma nota existente apagaria as fichas dela.
        if (card == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Frente e verso", type == NoteType.BASIC, { type = NoteType.BASIC }, Modifier.weight(1f))
                Choice("Lacunas", type == NoteType.CLOZE, { type = NoteType.CLOZE }, Modifier.weight(1f))
                Choice("Oclusão", type == NoteType.OCCLUSION, { type = NoteType.OCCLUSION }, Modifier.weight(1f))
            }
        }
        if (type == NoteType.BASIC) {
            LcdField("Frente", front, { front = it }, singleLine = false, minLines = 3, autoFocus = card == null)
            LcdField("Verso", back, { back = it }, singleLine = false, minLines = 4)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("+ Invertida (verso → frente)", reverse) { reverse = !reverse }
                Hint(
                    if (reverse) "Cria também a ficha que pergunta o verso e responde a frente, com agendamento próprio."
                    else "Ligue para estudar também o caminho contrário (por exemplo, português → inglês).",
                )
            }
        } else if (type == NoteType.CLOZE) {
            LcdValueField("Texto", clozeText, { clozeText = it }, autoFocus = card == null)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Key("[...] Esconder trecho", {
                    val (text, cursor) = wrapCloze(clozeText.text, clozeText.selection.min, clozeText.selection.max)
                    clozeText = TextFieldValue(text, TextRange(cursor))
                }, Modifier.weight(1f), KeyVariant.OUTLINE)
                Text(if (holes == 1) "1 ficha" else "$holes fichas", style = Type.mono(13.sp, 0.08.em), color = LocalLcd.current.muted)
            }
            Hint("Selecione um trecho e toque em Esconder, ou escreva {{assim}}. Cada lacuna vira uma ficha; {{c1::...}} em dois lugares vira uma ficha só.")
            LcdField("Extra (opcional)", back, { back = it }, singleLine = false, minLines = 2, style = Type.mono(16.sp))
        } else {
            OcclusionEditor(occImage, occlusion, { occlusion = it }, onPickImage = { pickOccImage = true })
            LcdField("Extra (opcional)", back, { back = it }, singleLine = false, minLines = 2, style = Type.mono(16.sp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LcdField("Explicação / por quê (opcional)", explanation, { explanation = it }, singleLine = false, minLines = 2, style = Type.mono(16.sp))
            Hint("Raciocínio, fonte ou exemplo. Aparece depois da resposta.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("▣ Imagem", { addImage = true }, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key("◇ Diagrama", { addDiagram = true }, Modifier.weight(1f), KeyVariant.OUTLINE)
        }
        Preview(
            when (type) {
                NoteType.CLOZE -> listOf(clozeRender(normalizeCloze(clozeText.text), 0, reveal = true), listOf(back to false))
                NoteType.OCCLUSION -> listOf(listOf(back to false))
                NoteType.BASIC -> listOf(listOf(front to false), listOf(back to false))
            },
            explanation,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LcdField("Tags", tags, { tags = it }, style = Type.mono(17.sp, 0.04.em), capitalization = KeyboardCapitalization.None)
            Hint("Separe as tags por espaço.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (card != null) Key("Excluir", { confirm = true }, variant = KeyVariant.OUTLINE)
            Key("Cancelar", onClose, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key("Salvar ▮", save, Modifier.weight(1f), enabled = valid)
        }
    }
    val fields = when (type) {
        NoteType.CLOZE -> listOf("Texto", "Extra", "Explicação")
        NoteType.OCCLUSION -> listOf("Extra", "Explicação") // a imagem da oclusão se escolhe no editor dela
        NoteType.BASIC -> listOf("Frente", "Verso", "Explicação")
    }
    val firstField = if (type == NoteType.OCCLUSION) 1 else 0
    fun insert(field: Int, md: String) {
        when {
            field == 2 -> explanation = appendBlock(explanation, md)
            field == 1 -> back = appendBlock(back, md)
            type == NoteType.CLOZE -> {
                // No texto das lacunas, a imagem ou o diagrama entra onde está o cursor (pode ficar dentro de uma lacuna).
                val t = clozeText.text
                val at = clozeText.selection.max.coerceIn(0, t.length)
                val before = t.substring(0, at).let { if (it.isEmpty() || it.endsWith("\n")) it else it + "\n" }
                val after = t.substring(at).let { if (it.isEmpty() || it.startsWith("\n")) it else "\n" + it }
                clozeText = TextFieldValue(before + md + after, TextRange(before.length + md.length))
            }
            else -> front = appendBlock(front, md)
        }
    }
    if (addImage) ImageDialog(fields, onInsert = { f, md -> insert(f + firstField, md) }, onClose = { addImage = false })
    if (addDiagram) DiagramDialog(fields, onInsert = { f, md -> insert(f + firstField, md) }, onClose = { addDiagram = false })
    if (pickOccImage) ImageDialog(listOf("Imagem"), onInsert = { _, md -> occImage = md }, onClose = { pickOccImage = false })
    if (confirm) {
        ConfirmDialog(
            if (note != null) "Excluir nota" else "Excluir ficha",
            if (note != null && noteCards > 1) "Excluir esta nota e as $noteCards fichas dela? Não dá para desfazer."
            else "Excluir esta ficha? Não dá para desfazer.",
            "Excluir",
            onConfirm = { onDelete(); onClose() }, onDismiss = { confirm = false },
        )
    }
}

/** Escolha de um assunto (tag) e do tipo de sessão: as de hoje, só as erradas hoje ou revisão rápida. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomStudyDialog(tags: List<String>, onStart: (StudyMode, String?) -> Unit, onClose: () -> Unit) {
    var tag by remember { mutableStateOf<String?>(null) }
    LcdDialog(onClose) {
        DialogTitle("Estudo personalizado")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("Assunto")
            if (tags.isEmpty()) {
                Hint("Este deck não tem tags: a sessão usa todas as fichas.")
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Todas", tag == null) { tag = null }
                    for (t in tags) Chip(t, tag == t) { tag = t }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Key("▶ Fichas de hoje", { onStart(StudyMode.DUE, tag) }, Modifier.fillMaxWidth())
            Hint("As revisões e as novas de hoje, como no estudo normal, só do assunto escolhido.")
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Key("▶ Só as que errei hoje", { onStart(StudyMode.MISSED, tag) }, Modifier.fillMaxWidth())
            Hint("Repassa as fichas que você errou hoje.")
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Key("▶ Revisão rápida", { onStart(StudyMode.CRAM, tag) }, Modifier.fillMaxWidth())
            Hint("Passa por todas as fichas do assunto, por exemplo antes de uma prova.")
        }
        Hint("\"Só as que errei\" e \"Revisão rápida\" são treino: as respostas não mudam o agendamento nem entram no histórico.")
        Key("Cancelar", onClose, Modifier.fillMaxWidth(), KeyVariant.OUTLINE)
    }
}

@Composable
private fun DeckMenu(
    deck: Deck,
    groups: List<Group>,
    onRename: (String) -> Unit,
    onMove: (Long?) -> Unit,
    onTypeAnswer: (Boolean) -> Unit,
    onExamDate: (Long?) -> Unit,
    onImport: (Uri) -> Unit,
    onExport: (Uri, Boolean) -> Unit,
    exportsZip: suspend () -> Boolean,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    var name by remember { mutableStateOf(deck.name) }
    var confirm by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { onImport(uri); onClose() } }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri -> if (uri != null) onExport(uri, false) }
    val createZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> if (uri != null) onExport(uri, true) }
    val scope = rememberCoroutineScope()
    val rename = { if (name.isNotBlank()) { onRename(name); onClose() } }

    LcdDialog(onClose) {
        DialogTitle("Opções do deck")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LcdField("Nome", name, { name = it }, Modifier.weight(1f), style = Type.lcd(22.sp), onDone = rename)
                Key("Salvar", rename)
            }
        }
        GroupSelect("Grupo", groups, deck.groupId, onMove)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("No estudo")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Só virar", !deck.typeAnswer, { onTypeAnswer(false) }, Modifier.weight(1f))
                Choice("Digitar", deck.typeAnswer, { onTypeAnswer(true) }, Modifier.weight(1f))
            }
            Hint("Digitar: você escreve a resposta antes de ver o verso, e o app mostra as diferenças (sem contar maiúsculas e acentos).")
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("Prova")
            val context = LocalContext.current
            val pick = {
                val start = java.time.LocalDate.now().plusDays(if (deck.examDate == null) 7 else 0).let { d ->
                    deck.examDate?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate() } ?: d
                }
                DatePickerDialog(context, { _, y, m, d ->
                    onExamDate(java.time.LocalDate.of(y, m + 1, d).atTime(9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
                }, start.year, start.monthValue - 1, start.dayOfMonth).apply {
                    datePicker.minDate = System.currentTimeMillis() + DAY_MS // a partir de amanhã
                }.show()
            }
            if (deck.examDate == null) {
                Key("Marcar data da prova", pick, Modifier.fillMaxWidth(), KeyVariant.OUTLINE)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(examLabel(deck.examDate), style = Type.lcd(24.sp), modifier = Modifier.weight(1f))
                    Key("Mudar", pick, variant = KeyVariant.OUTLINE)
                    Key("Tirar", { onExamDate(null) }, variant = KeyVariant.OUTLINE)
                }
            }
            Hint("Até a prova, os intervalos ficam mais curtos para tudo ser revisto antes dela, e as novas são distribuídas pelos dias que faltam.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("Importar", { pick.launch(TXT_TYPES) }, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key("Exportar", {
                scope.launch { if (exportsZip()) createZip.launch("${slug(deck.name)}.zip") else create.launch("${slug(deck.name)}.txt") }
            }, Modifier.weight(1f), KeyVariant.OUTLINE)
        }
        Hint("Formato .txt do Anki. Com imagens, o deck vai num .zip com elas.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("Excluir deck", { confirm = true }, variant = KeyVariant.OUTLINE)
            Key("Fechar", onClose, Modifier.weight(1f))
        }
    }
    if (confirm) {
        ConfirmDialog(
            "Excluir deck", "Excluir o deck \"${deck.name}\" e todas as suas fichas? Não dá para desfazer.", "Excluir",
            onConfirm = { onDelete(); onClose() }, onDismiss = { confirm = false },
        )
    }
}

/**
 * Prévia enquanto se escreve: só aparece quando algum campo tem fórmula (`\( … \)` ou `\[ … \]`) ou imagem, e mostra
 * os campos como vão aparecer no estudo (no cloze, com as lacunas preenchidas).
 */
@Composable
private fun Preview(fields: List<List<Pair<String, Boolean>>>, explanation: String) {
    val all = fields + listOf(listOf(explanation to false))
    val shown = all.filter { f -> f.joinToString("") { it.first }.isNotBlank() }
    if (shown.none { f -> f.joinToString("") { it.first }.let { hasMath(it) || hasMedia(it) } }) return
    val lcd = LocalLcd.current
    Column(
        Modifier
            .fillMaxWidth()
            .background(lcd.panel, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides lcd.pt) {
            Text("PRÉVIA", style = Type.mono(11.sp, 0.16.em), color = lcd.pm)
            for (f in shown) RichText(f, Type.lcd(22.sp).copy(lineHeight = 24.sp), imageHeight = 140.dp)
        }
    }
}
