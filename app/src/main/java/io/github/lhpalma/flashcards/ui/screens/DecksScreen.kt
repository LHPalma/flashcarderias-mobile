package io.github.lhpalma.flashcards.ui.screens

import io.github.lhpalma.flashcards.readDeckText
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.clock
import io.github.lhpalma.flashcards.core.GroupNode
import io.github.lhpalma.flashcards.core.Reminder
import io.github.lhpalma.flashcards.core.backupReminder
import io.github.lhpalma.flashcards.core.buildTree
import io.github.lhpalma.flashcards.core.descendantIds
import io.github.lhpalma.flashcards.core.groupPath
import io.github.lhpalma.flashcards.core.parseAnki
import io.github.lhpalma.flashcards.core.subtreeDeckIds
import io.github.lhpalma.flashcards.core.waitingText
import io.github.lhpalma.flashcards.data.Deck
import io.github.lhpalma.flashcards.data.DeckCounts
import io.github.lhpalma.flashcards.data.Group
import io.github.lhpalma.flashcards.ui.components.ConfirmDialog
import io.github.lhpalma.flashcards.ui.components.DialogTitle
import io.github.lhpalma.flashcards.ui.components.EmptyText
import io.github.lhpalma.flashcards.ui.components.GroupSelect
import io.github.lhpalma.flashcards.ui.components.Hint
import io.github.lhpalma.flashcards.ui.components.IconKey
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import io.github.lhpalma.flashcards.ui.components.Label
import io.github.lhpalma.flashcards.ui.components.LcdDialog
import io.github.lhpalma.flashcards.ui.components.LcdField
import io.github.lhpalma.flashcards.ui.components.LcdIcons
import io.github.lhpalma.flashcards.ui.components.Page
import io.github.lhpalma.flashcards.ui.components.Panel
import io.github.lhpalma.flashcards.ui.components.Seg
import io.github.lhpalma.flashcards.ui.components.up
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import io.github.lhpalma.flashcards.ui.theme.Type
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DecksUi(
    val loaded: Boolean = false,
    val groups: List<Group> = emptyList(),
    val decks: List<Deck> = emptyList(),
    val counts: Map<Long, DeckCounts> = emptyMap(),
    val reminder: Reminder = Reminder.Hidden,
)

class DecksViewModel(private val app: FlashcardsApp) : ViewModel() {
    private val repo = app.repo
    val status = MutableStateFlow("")
    val collapsed = app.prefs.collapsed

    private val reminder = combine(repo.observeBackupState(), repo.observeReviewCount(), clock(60_000)) { state, _, now ->
        backupReminder(state, repo.backupFacts(state), now)
    }

    val ui = combine(
        repo.observeGroups(),
        repo.observeDecks(),
        repo.observeCounts(clock(20_000)), // fichas em aprendizado vencem com o tempo: recontar de vez em quando
        reminder,
    ) { groups, decks, counts, reminder -> DecksUi(true, groups, decks, counts, reminder) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DecksUi())

    fun toggle(id: Long) = app.prefs.toggleCollapsed(id)

    fun createDeck(name: String, groupId: Long?) = viewModelScope.launch { repo.createDeck(name, groupId) }

    fun createGroup(name: String, parentId: Long?) = viewModelScope.launch { repo.createGroup(name, parentId) }

    /** Salva nome e lugar do grupo. Devolve a mensagem de erro, ou null se deu certo. */
    suspend fun saveGroup(group: Group, name: String, parentId: Long?): String? = try {
        repo.renameGroup(group.id, name)
        if (parentId != group.parentId) repo.moveGroup(group.id, parentId)
        null
    } catch (e: Exception) {
        e.message ?: "Não consegui salvar."
    }

    fun deleteGroup(id: Long) = viewModelScope.launch { repo.deleteGroup(id) }

    fun importFile(uri: Uri) = viewModelScope.launch {
        val name = app.files.displayName(uri)
        val parsed = try {
            parseAnki(app.readDeckText(uri))
        } catch (e: Exception) {
            status.value = "Não consegui ler $name."
            return@launch
        }
        if (parsed.cards.isEmpty()) {
            status.value = "Não encontrei fichas em $name. Use um .txt do Anki com campos separados por tab (ou um .zip com ele e as imagens)."
            return@launch
        }
        // "Livros::Psicologia::Meu Livro" vira o grupo Livros, dentro dele Psicologia, e o deck Meu Livro.
        val path = parsed.deckPath ?: listOf(name.replace(Regex("\\.\\w+$"), ""))
        val groupPath = path.dropLast(1)
        status.value = "Importando ${parsed.cards.size} fichas…"
        status.value = try {
            val r = repo.importDeck(path, parsed.cards)
            "Deck criado${if (groupPath.isNotEmpty()) " em ${groupPath.joinToString(" / ")}" else ""} com ${r.added} fichas."
        } catch (e: Exception) {
            "Não consegui importar o arquivo. Nada foi criado."
        }
    }

    suspend fun writeBackup(uri: Uri, zip: Boolean) {
        try {
            app.backups.save(uri, zip)
            repo.markBackup()
            status.value = "Backup salvo."
        } catch (e: Exception) {
            status.value = "Não consegui salvar o backup."
        }
    }

    fun snooze() = viewModelScope.launch { repo.snoozeBackup() }
}

private sealed interface DecksDialog {
    data class NewDeck(val groupId: Long?) : DecksDialog
    data class NewGroup(val parentId: Long?) : DecksDialog
    data class EditGroup(val group: Group) : DecksDialog
}

@Composable
fun DecksScreen(openDeck: (Long) -> Unit, study: (String) -> Unit, openProgress: () -> Unit, openSettings: () -> Unit) {
    val vm = appViewModel { DecksViewModel(it) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val collapsed by vm.collapsed.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<DecksDialog?>(null) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importFile(uri) }
    val saveBackup = rememberBackupSaver(vm::writeBackup)

    val tree = remember(ui.groups, ui.decks) { buildTree(ui.groups, ui.decks) }
    val todayTotal = ui.decks.sumOf { ui.counts[it.id]?.todo ?: 0 }
    // Fichas que você errou e ainda esperam o prazo, somando todos os decks.
    val waiting = ui.decks.mapNotNull { ui.counts[it.id] }.filter { it.waiting > 0 && it.nextDue != null }
    val waitingTotal = waiting.sumOf { it.waiting }
    val nextDue = waiting.minOfOrNull { it.nextDue!! }

    Page(
        title = "Meus decks",
        eyebrow = "FLASHCARDS // MEM-01",
        status = status,
        actions = {
            IconKey(LcdIcons.Grid, "Progresso", openProgress)
            IconKey(LcdIcons.Sliders, "Configurações", openSettings)
        },
        bottom = when {
            todayTotal > 0 -> {
                { Key("▶ Estudar tudo · ${pad(todayTotal, 3)} hoje", { study("all") }, variant = KeyVariant.BAR) }
            }
            waitingTotal > 0 && nextDue != null -> {
                {
                    Text(
                        "■ ${waitingText(waitingTotal, nextDue, System.currentTimeMillis())}".up(),
                        style = Type.mono(13.sp, 0.08.em),
                        color = LocalLcd.current.muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            else -> null
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("[+] Deck", { dialog = DecksDialog.NewDeck(null) }, Modifier.weight(1f), compact = true)
            Key("[+] Grupo", { dialog = DecksDialog.NewGroup(null) }, Modifier.weight(1f), compact = true)
            Key("Importar", { pickFile.launch(TXT_TYPES) }, Modifier.weight(1f), KeyVariant.OUTLINE, compact = true, contentDescription = "Importar do Anki")
        }

        BackupBanner(ui.reminder, onBackup = saveBackup, onLater = vm::snooze)

        if (ui.loaded && ui.groups.isEmpty() && ui.decks.isEmpty()) {
            EmptyText("Nenhum deck ainda. Crie um deck ou um grupo, ou importe do Anki.")
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (n in tree.roots) {
                GroupBlock(n, ui.counts, collapsed, vm::toggle, onOptions = { dialog = DecksDialog.EditGroup(it) }, openDeck, study)
            }
            for (d in tree.looseDecks) DeckPanel(d, ui.counts[d.id], openDeck, study)
        }
    }

    when (val d = dialog) {
        is DecksDialog.NewDeck -> NewDeckDialog(d.groupId, ui.groups, onCreate = vm::createDeck, onClose = { dialog = null })
        is DecksDialog.NewGroup -> NewGroupDialog(d.parentId, ui.groups, onCreate = vm::createGroup, onClose = { dialog = null })
        is DecksDialog.EditGroup -> EditGroupDialog(
            group = d.group,
            groups = ui.groups,
            onSave = { name, parent -> vm.saveGroup(d.group, name, parent) },
            onDelete = { vm.deleteGroup(d.group.id) },
            onNewSub = { dialog = DecksDialog.NewGroup(d.group.id) },
            onNewDeck = { dialog = DecksDialog.NewDeck(d.group.id) },
            onClose = { dialog = null },
        )
        null -> Unit
    }
}

/** Um grupo: caixa de contorno que guarda subgrupos e decks. Pode ser fechada. */
@Composable
private fun GroupBlock(
    node: GroupNode,
    counts: Map<Long, DeckCounts>,
    collapsed: Set<Long>,
    onToggle: (Long) -> Unit,
    onOptions: (Group) -> Unit,
    openDeck: (Long) -> Unit,
    study: (String) -> Unit,
) {
    val lcd = LocalLcd.current
    val group = node.group
    val open = group.id !in collapsed
    val ids = subtreeDeckIds(node)
    val due = ids.sumOf { counts[it]?.todo ?: 0 }
    val waiting = ids.sumOf { counts[it]?.waiting ?: 0 }
    val empty = node.children.isEmpty() && node.decks.isEmpty()
    val shape = RoundedCornerShape(12.dp)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(lcd.bg)
            .border(2.dp, lcd.panel, shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button, onClickLabel = if (open) "Fechar grupo" else "Abrir grupo") { onToggle(group.id) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(if (open) "▾" else "▸", style = Type.mono(15.sp), modifier = Modifier.width(12.dp))
                Column {
                    Text(group.name.up(), style = Type.mono(17.sp, 0.06.em))
                    Text(
                        buildString {
                            append("${ids.size} ${if (ids.size == 1) "deck" else "decks"}")
                            if (due > 0) append(" · ${pad(due, 3)} hoje")
                            if (waiting > 0) append(" · $waiting em espera")
                        }.up(),
                        style = Type.mono(12.sp, 0.08.em),
                        color = lcd.muted,
                    )
                }
            }
            IconKey(LcdIcons.More, "Opções do grupo ${group.name}", { onOptions(group) }, outline = true)
        }

        if (open) {
            for (c in node.children) GroupBlock(c, counts, collapsed, onToggle, onOptions, openDeck, study)
            for (d in node.decks) DeckPanel(d, counts[d.id], openDeck, study)
            if (empty) Hint("Grupo vazio. Use ⋯ para criar um deck ou um subgrupo aqui.")
            if (due > 0) Key("▶ Estudar grupo · ${pad(due, 3)}", { study("g${group.id}") }, Modifier.fillMaxWidth())
        }
    }
}

/** Painel escuro de um deck, com as contagens do dia. */
@Composable
private fun DeckPanel(deck: Deck, counts: DeckCounts?, openDeck: (Long) -> Unit, study: (String) -> Unit) {
    val lcd = LocalLcd.current
    val c = counts ?: DeckCounts.EMPTY
    val wait = if (c.waiting > 0 && c.nextDue != null) waitingText(c.waiting, c.nextDue, System.currentTimeMillis()) else ""
    Panel {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                deck.name.up(),
                style = Type.mono(17.sp, 0.06.em),
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button) { openDeck(deck.id) }
                    .semantics { contentDescription = "Abrir deck ${deck.name}" },
            )
            Text("${pad(c.total, 3)} FICHAS", style = Type.mono(12.sp), color = lcd.pm)
        }
        if (c.todo > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                Column { Label("Novos", onPanel = true); Seg(c.fresh, onPanel = true) }
                Column { Label("Aprendendo", onPanel = true); Seg(c.learning, onPanel = true) }
                Column { Label("Revisar", onPanel = true); Seg(c.review, onPanel = true) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Key("▶ Estudar", { study(deck.id.toString()) }, variant = KeyVariant.LIT)
                Key("Fichas", { openDeck(deck.id) }, variant = KeyVariant.LIT_OUTLINE)
            }
            if (wait.isNotEmpty()) Label(wait, onPanel = true)
        } else {
            Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Seg(0, digits = 3, onPanel = true)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label(wait.ifEmpty { if (c.total == 0) "Deck vazio" else "Em dia hoje ■" }, onPanel = true)
                    Key("Fichas", { openDeck(deck.id) }, variant = KeyVariant.LIT_OUTLINE)
                }
            }
        }
    }
}

/* ---------- janelas ---------- */

@Composable
private fun NewDeckDialog(groupId: Long?, groups: List<Group>, onCreate: (String, Long?) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var group by remember { mutableStateOf(groupId) }
    val submit = { onCreate(name, group); onClose() }
    LcdDialog(onClose) {
        DialogTitle("Novo deck")
        LcdField("Nome", name, { name = it }, placeholder = "Inglês, Anatomia…", autoFocus = true, onDone = submit)
        GroupSelect("Grupo", groups, group, { group = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("Cancelar", onClose, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key("Criar ▮", submit, Modifier.weight(1f))
        }
    }
}

@Composable
private fun NewGroupDialog(parentId: Long?, groups: List<Group>, onCreate: (String, Long?) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var parent by remember { mutableStateOf(parentId) }
    val submit = { onCreate(name, parent); onClose() }
    LcdDialog(onClose) {
        DialogTitle("Novo grupo")
        LcdField("Nome", name, { name = it }, placeholder = "Livros, Faculdade…", autoFocus = true, onDone = submit)
        GroupSelect("Dentro de", groups, parent, { parent = it }, noneLabel = "(nenhum, fica na raiz)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("Cancelar", onClose, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key("Criar ▮", submit, Modifier.weight(1f))
        }
    }
}

/** Renomear, mover ou apagar um grupo; atalhos para criar subgrupo e deck dentro dele. */
@Composable
private fun EditGroupDialog(
    group: Group,
    groups: List<Group>,
    onSave: suspend (String, Long?) -> String?,
    onDelete: () -> Unit,
    onNewSub: () -> Unit,
    onNewDeck: () -> Unit,
    onClose: () -> Unit,
) {
    var name by remember { mutableStateOf(group.name) }
    var parent by remember { mutableStateOf(group.parentId) }
    var error by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val save: () -> Unit = {
        scope.launch {
            val err = onSave(name, parent)
            if (err == null) onClose() else error = err
        }
    }

    LcdDialog(onClose) {
        DialogTitle("Opções do grupo")
        LcdField("Nome", name, { name = it }, onDone = save)
        GroupSelect("Dentro de", groups, parent, { parent = it }, exclude = descendantIds(groups, group.id), noneLabel = "(nenhum, fica na raiz)")
        if (error.isNotEmpty()) Text(error, style = Type.mono(13.sp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("[+] Subgrupo", onNewSub, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key("[+] Deck aqui", onNewDeck, Modifier.weight(1f), KeyVariant.OUTLINE)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("Excluir", { confirm = true }, variant = KeyVariant.OUTLINE, contentDescription = "Excluir grupo")
            Key("Cancelar", onClose, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key("Salvar ▮", save, Modifier.weight(1f), enabled = name.isNotBlank())
        }
    }

    if (confirm) {
        val up = groupPath(groups, group.parentId).joinToString(" / ")
        ConfirmDialog(
            title = "Excluir grupo",
            message = "Excluir o grupo \"${group.name}\"?\n\nOs decks e subgrupos dentro dele NÃO são apagados: " +
                if (up.isNotEmpty()) "sobem para \"$up\"." else "ficam soltos na tela inicial.",
            confirmLabel = "Excluir",
            onConfirm = { onDelete(); onClose() },
            onDismiss = { confirm = false },
        )
    }
}
