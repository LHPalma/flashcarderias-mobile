package io.github.lhpalma.flashcards.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import io.github.lhpalma.flashcards.core.imageMarkdown
import io.github.lhpalma.flashcards.data.MediaStore
import io.github.lhpalma.flashcards.ui.components.CardImage
import io.github.lhpalma.flashcards.ui.components.Chip
import io.github.lhpalma.flashcards.ui.components.DialogTitle
import io.github.lhpalma.flashcards.ui.components.FieldLabel
import io.github.lhpalma.flashcards.ui.components.Hint
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import io.github.lhpalma.flashcards.ui.components.LcdDialog
import io.github.lhpalma.flashcards.ui.components.LcdField
import io.github.lhpalma.flashcards.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Inserir imagem numa ficha: da galeria, da câmera ou da área de transferência, com recorte e giro opcionais
 * ([ImageCropper]). A imagem é guardada (comprimida) na pasta do app e o campo escolhido em [fields] recebe
 * `![descrição](arquivo)`. [onInsert] recebe o índice do campo e esse texto.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageDialog(fields: List<String>, onInsert: (field: Int, markdown: String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var file by rememberSaveable { mutableStateOf<String?>(null) }
    var alt by rememberSaveable { mutableStateOf("") }
    var field by rememberSaveable { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }

    fun take(uri: Uri?) {
        if (uri == null) return
        busy = true
        error = null
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
                    MediaStore(context).add(bytes)
                }.getOrNull()
            }
            busy = false
            if (name == null) error = "Não consegui abrir essa imagem." else file = name
        }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { take(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) take(cameraUri) }
    val clip = remember { clipboardImage(context) }

    LcdDialog(onClose) {
        val picked = file
        if (editing && picked != null) {
            DialogTitle("Recortar e girar")
            ImageCropper(picked, onDone = { file = it; editing = false }, onCancel = { editing = false })
        } else {
            DialogTitle("Inserir imagem")
            if (picked == null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Key("Escolher da galeria", {
                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, Modifier.fillMaxWidth(), enabled = !busy)
                    Key("Tirar foto", {
                        val uri = cameraTarget(context)
                        cameraUri = uri
                        runCatching { camera.launch(uri) }.onFailure { error = "Nenhum app de câmera disponível." }
                    }, Modifier.fillMaxWidth(), KeyVariant.OUTLINE, enabled = !busy)
                    if (clip != null) Key("Colar imagem copiada", { take(clip) }, Modifier.fillMaxWidth(), KeyVariant.OUTLINE, enabled = !busy)
                }
                Hint(if (busy) "Preparando a imagem…" else "A imagem fica guardada no app, reduzida e comprimida, e entra no backup.")
            } else {
                CardImage(picked, alt, null, maxHeight = 180.dp)
                Key("✂ Recortar / girar", { editing = true }, Modifier.fillMaxWidth(), KeyVariant.OUTLINE)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LcdField("Descrição (opcional)", alt, { alt = it }, style = Type.mono(17.sp))
                    Hint("O que a imagem mostra. É lida pelo leitor de tela e aparece na lista de fichas.")
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FieldLabel("Colocar em")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        fields.forEachIndexed { i, label -> Chip(label, field == i) { field = i } }
                    }
                }
            }
            error?.let { Hint(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (picked != null) Key("Trocar", { file = null }, variant = KeyVariant.OUTLINE)
                Key("Cancelar", onClose, Modifier.weight(1f), KeyVariant.OUTLINE)
                Key("Inserir ▮", { if (picked != null) { onInsert(field, imageMarkdown(picked, alt)); onClose() } }, Modifier.weight(1f), enabled = picked != null)
            }
        }
    }
}

/** Endereço temporário onde a câmera grava a foto (a pasta de cache, exposta pelo FileProvider do app). */
private fun cameraTarget(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() } // fotos de antes já foram guardadas na pasta de imagens
    val f = File(dir, "foto-${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.files", f)
}

/** A imagem copiada na área de transferência, se houver. */
private fun clipboardImage(context: Context): Uri? = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val desc = cm.primaryClipDescription ?: return null
    if (!desc.hasMimeType("image/*")) return null
    cm.primaryClip?.getItemAt(0)?.uri
}.getOrNull()

/** Coloca [markdown] no fim de [text], numa linha própria. */
fun appendBlock(text: String, markdown: String): String = when {
    text.isEmpty() -> markdown
    text.endsWith("\n") -> text + markdown
    else -> text + "\n" + markdown
}
