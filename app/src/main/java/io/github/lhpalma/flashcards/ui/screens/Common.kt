package io.github.lhpalma.flashcards.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.unit.dp
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.core.Reminder
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import io.github.lhpalma.flashcards.ui.components.Label
import io.github.lhpalma.flashcards.ui.components.OutlineBox
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import io.github.lhpalma.flashcards.ui.theme.Type
import kotlinx.coroutines.launch
import java.time.LocalDate

/** ViewModel com acesso ao app (repositório, preferências, arquivos). */
@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, crossinline create: (FlashcardsApp) -> VM): VM =
    viewModel(key = key) { create(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as FlashcardsApp) }

const val TXT_TYPES_HINT = "text/*"
val TXT_TYPES = arrayOf("text/plain", "text/*", "text/tab-separated-values", "text/csv", "application/zip", "application/octet-stream")
val JSON_TYPES = arrayOf("application/json", "application/zip", "text/*", "application/octet-stream")

/** Nome do arquivo de backup do dia, igual ao do app web. Com imagens, `.zip`. */
fun backupFileName(zip: Boolean = false): String = "flashcards-backup-${LocalDate.now()}.${if (zip) "zip" else "json"}"

fun pad(n: Int, len: Int) = n.toString().padStart(len, '0')

/**
 * Seletor "salvar como" do Android para o backup: em JSON ou, se alguma ficha tiver imagem, em `.zip`. Devolve a
 * função que abre o seletor. [write] recebe o endereço escolhido e se é zip, e grava o arquivo.
 */
@Composable
fun rememberBackupSaver(write: suspend (android.net.Uri, Boolean) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val app = LocalContext.current.applicationContext as FlashcardsApp
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { write(uri, false) }
    }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch { write(uri, true) }
    }
    return {
        scope.launch {
            val withMedia = app.backups.needsZip()
            (if (withMedia) zip else json).launch(backupFileName(withMedia))
        }
    }
}

/** Lembrete discreto de backup na tela inicial. Só aparece quando existe estudo a proteger. */
@Composable
fun BackupBanner(reminder: Reminder, onBackup: () -> Unit, onLater: () -> Unit) {
    if (reminder !is Reminder.Show) return
    OutlineBox(gap = 10.dp) {
        Label("Backup")
        Text(
            (if (reminder.never) "Você estuda há ${reminder.days} dias e ainda não fez backup."
            else "Seu último backup foi há ${reminder.days} dias, e você estudou desde então.") +
                " Se o aparelho for perdido ou o app desinstalado, o progresso se perde.",
            style = Type.mono(14.sp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("Fazer backup", onBackup, Modifier.weight(1f))
            Key("Depois", onLater, Modifier.weight(1f), KeyVariant.OUTLINE)
        }
    }
}
