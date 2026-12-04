package io.github.lhpalma.flashcards.ui.screens

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.lhpalma.flashcards.BuildConfig
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.core.NewOrder
import io.github.lhpalma.flashcards.core.Algorithm
import io.github.lhpalma.flashcards.core.LearningMode
import io.github.lhpalma.flashcards.core.ago
import io.github.lhpalma.flashcards.core.clockText
import io.github.lhpalma.flashcards.reminder.ReminderScheduler
import io.github.lhpalma.flashcards.core.formatBytes
import io.github.lhpalma.flashcards.data.BackupState
import io.github.lhpalma.flashcards.data.Settings
import io.github.lhpalma.flashcards.ui.components.Choice
import io.github.lhpalma.flashcards.ui.components.ConfirmDialog
import io.github.lhpalma.flashcards.ui.components.Hint
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.LcdField
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import io.github.lhpalma.flashcards.ui.components.Label
import io.github.lhpalma.flashcards.ui.components.OutlineBox
import io.github.lhpalma.flashcards.ui.components.Page
import io.github.lhpalma.flashcards.ui.components.Panel
import io.github.lhpalma.flashcards.ui.components.Seg
import io.github.lhpalma.flashcards.ui.components.up
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import io.github.lhpalma.flashcards.ui.theme.THEMES
import io.github.lhpalma.flashcards.ui.theme.Type
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val app: FlashcardsApp) : ViewModel() {
    private val repo = app.repo
    val status = MutableStateFlow("")
    val settings = repo.observeSettings().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())
    val backup = repo.observeBackupState().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupState())
    val dbBytes = MutableStateFlow(app.files.databaseBytes())
    val apiKey = app.secrets.apiKey

    fun setApiKey(key: String?) {
        app.secrets.setApiKey(key)
        status.value = if (key.isNullOrBlank()) "Chave da API removida deste aparelho." else "Chave da API salva neste aparelho."
    }

    fun update(transform: (Settings) -> Settings) = viewModelScope.launch { repo.updateSettings(transform) }

    /** Liga ou desliga o FSRS. Ao ligar, calibra as fichas já estudadas a partir do histórico. */
    fun setAlgorithm(a: Algorithm) = viewModelScope.launch {
        repo.updateSettings { it.copy(algorithm = a) }
        if (a == Algorithm.FSRS) {
            val n = repo.calibrateFsrs()
            status.value = if (n > 0) "FSRS ligado: $n fichas calibradas pelo seu histórico." else "FSRS ligado."
        }
    }

    /** Muda o lembrete diário e refaz o agendamento da notificação. */
    fun setReminder(transform: (Settings) -> Settings) = viewModelScope.launch {
        repo.updateSettings(transform)
        ReminderScheduler.apply(app, repo.settings())
    }

    suspend fun writeBackup(uri: Uri) {
        status.value = try {
            app.files.writeText(uri, repo.encodeBackup(repo.exportBackup()))
            repo.markBackup()
            "Backup salvo."
        } catch (e: Exception) {
            "Não consegui salvar o backup."
        }
    }

    fun restore(uri: Uri) = viewModelScope.launch {
        status.value = try {
            val data = repo.decodeBackup(app.files.readText(uri))
            repo.importBackup(data)
            repo.markBackup() // os dados agora são iguais ao arquivo restaurado
            ReminderScheduler.apply(app, repo.settings()) // o backup traz os ajustes do lembrete
            dbBytes.value = app.files.databaseBytes()
            "Backup restaurado."
        } catch (e: Exception) {
            e.message ?: "Não consegui ler o arquivo."
        }
    }
}

private const val STEP_HINT = "As revisões do dia sempre aparecem, sem limite."

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val vm = appViewModel { SettingsViewModel(it) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val backup by vm.backup.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val dbBytes by vm.dbBytes.collectAsStateWithLifecycle()
    val lcd = LocalLcd.current
    var pendingRestore by remember { mutableStateOf<Uri?>(null) }
    val saveBackup = rememberBackupSaver(vm::writeBackup)
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) pendingRestore = uri }
    val context = LocalContext.current
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setReminder { it.copy(reminderEnabled = true) }
        else vm.status.value = "Sem permissão para notificar. Libere as notificações do app nos ajustes do Android."
    }
    val turnReminderOn: () -> Unit = {
        val needsAsk = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsAsk) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.setReminder { it.copy(reminderEnabled = true) }
    }

    Page(title = "Ajustes", eyebrow = "FLASHCARDS // SETUP", onBack = onBack, status = status) {
        OutlineBox(gap = 10.dp) {
            Label("Tema da tela", heading = true)
            for (pair in THEMES.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in pair) {
                        Choice(t.label, s.theme == t.id, { vm.update { it.copy(theme = t.id) } }, Modifier.weight(1f)) {
                            Row(Modifier.border(2.dp, lcd.panel)) {
                                Box(Modifier.width(14.dp).height(22.dp).background(t.lcd.bg))
                                Box(Modifier.width(14.dp).height(22.dp).background(t.lcd.panel))
                            }
                        }
                    }
                }
            }
            Hint("As teclas ERREI, DIFÍCIL, BOM e FÁCIL mantêm suas cores em todos os temas.")
        }

        OutlineBox(gap = 10.dp) {
            Label("Como a ficha nova aprende", heading = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Rápido", s.learningMode == LearningMode.FAST, { vm.update { it.copy(learningMode = LearningMode.FAST) } }, Modifier.weight(1f))
                Choice("Rigoroso", s.learningMode == LearningMode.STRICT, { vm.update { it.copy(learningMode = LearningMode.STRICT) } }, Modifier.weight(1f))
            }
            Hint(
                if (s.learningMode == LearningMode.STRICT) {
                    "Rigoroso: a ficha nova só vai para 1 dia depois de dois acertos. O primeiro Bom a traz de volta em 10 min, e o segundo confirma. Pede mais provas de que você lembrou, e repete mais."
                } else {
                    "Rápido: um Bom já manda a ficha nova para 1 dia. Sessões mais curtas, com menos repetição."
                },
            )
        }

        OutlineBox(gap = 10.dp) {
            Label("Algoritmo de repetição", heading = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Clássico", s.algorithm == Algorithm.CLASSIC, { vm.setAlgorithm(Algorithm.CLASSIC) }, Modifier.weight(1f))
                Choice("FSRS", s.algorithm == Algorithm.FSRS, { vm.setAlgorithm(Algorithm.FSRS) }, Modifier.weight(1f))
            }
            if (s.algorithm == Algorithm.FSRS) {
                val pct = Math.round(s.retention * 100).toInt()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Label("Meta de retenção")
                        Seg("$pct%", digits = 0, size = 46.sp)
                    }
                    Key("−", { vm.update { it.copy(retention = ((pct - 1).coerceAtLeast(70)) / 100.0) } }, variant = KeyVariant.OUTLINE, enabled = pct > 70, contentDescription = "Diminuir a meta de retenção")
                    Key("+", { vm.update { it.copy(retention = ((pct + 1).coerceAtMost(97)) / 100.0) } }, variant = KeyVariant.OUTLINE, enabled = pct < 97, contentDescription = "Aumentar a meta de retenção")
                }
                Hint("A chance de lembrar que cada revisão mira. Mais alta: revisões mais frequentes. Mais baixa: menos revisões, mais esquecimentos. 90% é um bom começo.")
            }
            Hint(
                if (s.algorithm == Algorithm.FSRS) "FSRS: o algoritmo do Anki moderno. Estima a chance de lembrar cada ficha pelo seu histórico e costuma pedir menos revisões para a mesma retenção. Dá para voltar ao clássico a qualquer hora."
                else "Clássico: o agendamento original do app, inspirado no SM-2. O FSRS costuma pedir menos revisões para a mesma retenção.",
            )
        }

        OutlineBox(gap = 10.dp) {
            Label("Ordem das fichas novas", heading = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Embaralhadas", s.newOrder == NewOrder.RANDOM, { vm.update { it.copy(newOrder = NewOrder.RANDOM) } }, Modifier.weight(1f))
                Choice("Ordem do deck", s.newOrder == NewOrder.ADDED, { vm.update { it.copy(newOrder = NewOrder.ADDED) } }, Modifier.weight(1f))
            }
            Hint(
                if (s.newOrder == NewOrder.ADDED) "Na ordem em que as fichas foram criadas ou importadas: bom para decks em ordem didática (definições antes dos teoremas). As revisões continuam embaralhadas."
                else "A ordem muda a cada dia (no mesmo dia, sair e entrar mantém a ordem). As revisões também vêm embaralhadas.",
            )
        }

        OutlineBox(gap = 10.dp) {
            Label("Fichas da mesma nota", heading = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Uma por dia", s.burySiblings, { vm.update { it.copy(burySiblings = true) } }, Modifier.weight(1f))
                Choice("Todas juntas", !s.burySiblings, { vm.update { it.copy(burySiblings = false) } }, Modifier.weight(1f))
            }
            Hint("A ficha invertida e as outras lacunas de um texto mostram a resposta da irmã. \"Uma por dia\" deixa as irmãs para outro dia, para você lembrar de verdade.")
        }

        Stepper("Novas fichas por dia / deck", s.newPerDay, 0, 100, 5) { v -> vm.update { it.copy(newPerDay = v) } }
        Stepper("Meta de revisões por dia", s.dailyGoal, 5, 200, 5) { v -> vm.update { it.copy(dailyGoal = v) } }
        Hint(STEP_HINT)

        OutlineBox(gap = 10.dp) {
            Label("Lembrete diário", heading = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Desligado", !s.reminderEnabled, { vm.setReminder { it.copy(reminderEnabled = false) } }, Modifier.weight(1f))
                Choice("Ligado", s.reminderEnabled, turnReminderOn, Modifier.weight(1f))
            }
            if (s.reminderEnabled) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Seg(clockText(s.reminderHour, s.reminderMinute), digits = 5, size = 50.sp, modifier = Modifier.weight(1f))
                    Key("Mudar horário", {
                        TimePickerDialog(context, { _, h, m -> vm.setReminder { it.copy(reminderHour = h, reminderMinute = m) } }, s.reminderHour, s.reminderMinute, true).show()
                    }, variant = KeyVariant.OUTLINE)
                }
                if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                    Hint("As notificações do app estão desligadas nos ajustes do Android: o lembrete não vai aparecer.")
                }
            }
            Hint("Avisa no horário escolhido quando há fichas para revisar. Se você já estudou tudo, não avisa.")
        }

        ApiKeyBox(vm)

        OutlineBox(gap = 10.dp) {
            Label("Seus dados", heading = true)
            Hint("Tudo fica salvo neste aparelho. Faça backup para levar a outro celular, ou para o app web, e para se proteger se o aparelho for perdido.")
            Row {
                Hint("Último backup: ")
                Text(ago(backup.lastAt, System.currentTimeMillis()).up(), style = Type.mono(13.sp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Key("Exportar", saveBackup, Modifier.weight(1f), KeyVariant.OUTLINE)
                Key("Restaurar", { pickBackup.launch(JSON_TYPES) }, Modifier.weight(1f), KeyVariant.OUTLINE)
            }
            Hint(
                "Os dados ficam no armazenamento interno do app: o Android não os apaga para liberar espaço. Só se perdem se você " +
                    "desinstalar o app ou limpar os dados dele. Se o backup do Android estiver ligado, ele também guarda uma cópia " +
                    "na sua conta Google. Em uso: ${formatBytes(dbBytes)}.",
            )
        }

        Hint("Flashcards ${BuildConfig.VERSION_NAME} · Android", Modifier.fillMaxWidth(), align = TextAlign.Center)
    }

    pendingRestore?.let { uri ->
        ConfirmDialog(
            title = "Restaurar backup",
            message = "Restaurar este backup substitui todos os decks e o progresso atuais. Continuar?",
            confirmLabel = "Restaurar",
            onConfirm = { vm.restore(uri) },
            onDismiss = { pendingRestore = null },
        )
    }
}

/** Chave da API da Anthropic, para gerar fichas com IA. Fica só neste aparelho. */
@Composable
private fun ApiKeyBox(vm: SettingsViewModel) {
    val key by vm.apiKey.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf("") }
    OutlineBox(gap = 10.dp) {
        Label("Gerar fichas com IA", heading = true)
        val saved = key
        if (saved != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CHAVE …${saved.takeLast(4)}", style = Type.lcd(24.sp), modifier = Modifier.weight(1f))
                Key("Remover", { vm.setApiKey(null) }, variant = KeyVariant.OUTLINE)
            }
        } else {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LcdField(
                    "Chave da API da Anthropic", draft, { draft = it }, Modifier.weight(1f), style = Type.mono(16.sp),
                    placeholder = "sk-ant-…", capitalization = KeyboardCapitalization.None, secret = true,
                    onDone = { if (draft.isNotBlank()) { vm.setApiKey(draft); draft = "" } },
                )
                Key("Salvar", { vm.setApiKey(draft); draft = "" }, enabled = draft.isNotBlank())
            }
        }
        Hint(
            "No deck, \"Gerar com IA\" cria fichas a partir de um texto ou PDF usando o Claude, da Anthropic. Crie a chave em " +
                "console.anthropic.com. O material só é enviado quando você pede, e o uso é cobrado na sua conta. A chave fica " +
                "só neste aparelho: não entra no backup.",
        )
    }
}

@Composable
private fun Stepper(label: String, value: Int, min: Int, max: Int, step: Int, onChange: (Int) -> Unit) {
    Panel(gap = 12.dp) {
        Label(label, onPanel = true, heading = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepKey("−", "Diminuir: $label", value > min) { onChange(maxOf(min, value - step)) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Seg(value, digits = 2, size = 72.sp, onPanel = true) }
            StepKey("+", "Aumentar: $label", value < max) { onChange(minOf(max, value + step)) }
        }
    }
}

@Composable
private fun StepKey(text: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    val lcd = LocalLcd.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .size(52.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .border(2.dp, lcd.pt, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.lcd(30.sp).copy(lineHeight = 30.sp), color = lcd.pt)
    }
}
