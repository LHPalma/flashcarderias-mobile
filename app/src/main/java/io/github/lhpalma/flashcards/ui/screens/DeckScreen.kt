package io.github.lhpalma.flashcards.ui.screens

import android.net.Uri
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.clock
import io.github.lhpalma.flashcards.core.CardState
import io.github.lhpalma.flashcards.core.ParsedCard
import io.github.lhpalma.flashcards.core.endOfDay
import io.github.lhpalma.flashcards.core.formatDue
import io.github.lhpalma.flashcards.core.LEECH_LAPSES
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
import io.github.lhpalma.flashcards.ui.components.LcdIcons
import io.github.lhpalma.flashcards.ui.components.OutlineBox
import io.github.lhpalma.flashcards.ui.components.Page
import io.github.lhpalma.flashcards.ui.components.up
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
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
)

class DeckViewModel(private val app: FlashcardsApp, private val deckId: Long) : ViewModel() {
    private val repo = app.repo
    val status = MutableStateFlow("")

    val ui = combine(
        repo.observeDeck(deckId),
        repo.observeGroups(),
        repo.observeCardsOfDeck(deckId),
        repo.observeCounts(clock(20_000)).map { it[deckId] ?: DeckCounts.EMPTY },
    ) { deck, groups, cards, counts -> DeckUi(true, deck, groups, cards, counts) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeckUi())

    fun saveCard(card: Card?, front: String, back: String, tags: List<String>, explanation: String) =
        viewModelScope.launch { repo.saveCard(deckId, card, front, back, tags, explanation) }

    fun deleteCard(id: Long) = viewModelScope.launch { repo.deleteCard(id) }
    fun rename(name: String) = viewModelScope.launch { repo.renameDeck(deckId, name) }
    fun move(groupId: Long?) = viewModelScope.launch { repo.moveDeck(deckId, groupId) }
    fun setTypeAnswer(on: Boolean) = viewModelScope.launch { repo.setTypeAnswer(deckId, on) }

    fun importTxt(uri: Uri) = viewModelScope.launch {
        val name = app.files.displayName(uri)
        val parsed = runCatching { parseAnki(app.files.readText(uri)) }.getOrNull()
        if (parsed == null || parsed.cards.isEmpty()) {
            status.value = "Não encontrei fichas em $name."
            return@launch
        }
        val n = repo.addCards(deckId, parsed.cards)
        val skipped = parsed.cards.size - n
        status.value = "$n fichas novas de $name${if (skipped > 0) " ($skipped já existiam)" else ""}."
    }

    /** Exporta no formato do Anki, com o caminho de grupos ("Livros::Meu Livro"). */
    fun exportTxt(uri: Uri) = viewModelScope.launch {
        val s = ui.value
        val deck = s.deck ?: return@launch
        val path = groupPath(s.groups, deck.groupId) + deck.name
        status.value = try {
            app.files.writeText(uri, toAnki(path.joinToString("::"), repo.cardsOfDeck(deckId).sortedBy { it.id }.map { ParsedCard(it.front, it.back, it.tags, it.explanation) }))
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
fun DeckScreen(deckId: Long, onBack: () -> Unit, study: (String) -> Unit) {
    val vm = appViewModel(key = "deck-$deckId") { DeckViewModel(it, deckId) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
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
            if (all.isNotEmpty()) {
                item(key = "custom") {
                    Key("Estudo personalizado", { customStudy = true }, Modifier.fillMaxWidth(), KeyVariant.OUTLINE)
                }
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
                    CardRow(n, c, now) { editing = c; editorOpen = true }
                }
            }
            item(key = "end") { Spacer(Modifier.height(8.dp)) }
        }
    }

    if (editorOpen) {
        CardEditor(
            card = editing,
            onSave = { f, b, t, e -> vm.saveCard(editing, f, b, t, e) },
            onDelete = { editing?.let { vm.deleteCard(it.id) } },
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
            onImport = vm::importTxt,
            onExport = vm::exportTxt,
            onDelete = { vm.deleteDeck(onBack) },
            onClose = { menu = false },
        )
    }
}

@Composable
private fun CardRow(n: Int, c: Card, now: Long, onClick: () -> Unit) {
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
                if (isLeech(c.lapses)) append(" · ERRADA ${c.lapses}×")
                if (c.explanation.isNotBlank()) append(" · + POR QUÊ")
                if (c.tags.isNotEmpty()) append(" · " + c.tags.joinToString(" · "))
            }.up(),
            style = Type.mono(11.sp, 0.14.em),
            color = lcd.muted,
        )
        Text(c.front.up(), style = Type.lcd(24.sp))
        Text("> ${c.back}", style = Type.mono(14.sp), maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CardEditor(card: Card?, onSave: (String, String, List<String>, String) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    var front by remember { mutableStateOf(card?.front ?: "") }
    var back by remember { mutableStateOf(card?.back ?: "") }
    var explanation by remember { mutableStateOf(card?.explanation ?: "") }
    var tags by remember { mutableStateOf(card?.tags?.joinToString(" ") ?: "") }
    var confirm by remember { mutableStateOf(false) }
    val valid = front.isNotBlank() && back.isNotBlank()
    val save = {
        if (valid) {
            onSave(front.trim(), back.trim(), tags.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }, explanation.trim())
            onClose()
        }
    }
    LcdDialog(onClose) {
        DialogTitle(if (card != null) "Editar ficha" else "Nova ficha")
        LcdField("Frente", front, { front = it }, singleLine = false, minLines = 3, autoFocus = card == null)
        LcdField("Verso", back, { back = it }, singleLine = false, minLines = 4)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LcdField("Explicação / por quê (opcional)", explanation, { explanation = it }, singleLine = false, minLines = 2, style = Type.mono(16.sp))
            Hint("Raciocínio, fonte ou exemplo. Aparece depois da resposta.")
        }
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
    if (confirm) {
        ConfirmDialog(
            "Excluir ficha", "Excluir esta ficha? Não dá para desfazer.", "Excluir",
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
    onImport: (Uri) -> Unit,
    onExport: (Uri) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    var name by remember { mutableStateOf(deck.name) }
    var confirm by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { onImport(uri); onClose() } }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri -> if (uri != null) onExport(uri) }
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("Importar .txt", { pick.launch(TXT_TYPES) }, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key("Exportar .txt", { create.launch("${slug(deck.name)}.txt") }, Modifier.weight(1f), KeyVariant.OUTLINE)
        }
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
