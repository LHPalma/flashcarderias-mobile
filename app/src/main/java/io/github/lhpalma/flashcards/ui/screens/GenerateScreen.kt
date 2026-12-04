package io.github.lhpalma.flashcards.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.ai.CardGenerator
import io.github.lhpalma.flashcards.core.AI_MAX_CARDS
import io.github.lhpalma.flashcards.core.AI_MIN_CARDS
import io.github.lhpalma.flashcards.core.ParsedCard
import io.github.lhpalma.flashcards.core.clozeNumbers
import io.github.lhpalma.flashcards.core.ClozePart
import io.github.lhpalma.flashcards.core.parseCloze
import io.github.lhpalma.flashcards.core.hasCloze
import io.github.lhpalma.flashcards.ui.components.Choice
import io.github.lhpalma.flashcards.ui.components.EmptyText
import io.github.lhpalma.flashcards.ui.components.Hint
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import io.github.lhpalma.flashcards.ui.components.Label
import io.github.lhpalma.flashcards.ui.components.LcdField
import io.github.lhpalma.flashcards.ui.components.OutlineBox
import io.github.lhpalma.flashcards.ui.components.Page
import io.github.lhpalma.flashcards.ui.components.Panel
import io.github.lhpalma.flashcards.ui.components.Seg
import io.github.lhpalma.flashcards.ui.components.up
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import io.github.lhpalma.flashcards.ui.theme.Type
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Limite de tamanho do PDF (a API aceita até 32 MB por pedido, já contando a codificação em base64). */
private const val MAX_PDF_BYTES = 20L * 1024 * 1024

data class Suggestion(val card: ParsedCard, val keep: Boolean = true)

data class GenerateUi(
    val deckName: String = "",
    val source: Source = Source.TEXT,
    val text: String = "",
    val pdfName: String? = null,
    val pdf: ByteArray? = null,
    val count: Int = 15,
    val loading: Boolean = false,
    val error: String = "",
    val suggestions: List<Suggestion> = emptyList(),
) {
    enum class Source { TEXT, PDF }

    val ready: Boolean get() = !loading && (if (source == Source.PDF) pdf != null else text.isNotBlank())
    val kept: List<ParsedCard> get() = suggestions.filter { it.keep }.map { it.card }
}

class GenerateViewModel(private val app: FlashcardsApp, private val deckId: Long) : ViewModel() {
    val ui = MutableStateFlow(GenerateUi())
    val apiKey = app.secrets.apiKey

    init {
        viewModelScope.launch { ui.update { it.copy(deckName = app.db.dao().deck(deckId)?.name ?: "Deck") } }
    }

    fun setSource(s: GenerateUi.Source) = ui.update { it.copy(source = s, error = "") }
    fun setText(t: String) = ui.update { it.copy(text = t, error = "") }
    fun setCount(n: Int) = ui.update { it.copy(count = n.coerceIn(AI_MIN_CARDS, AI_MAX_CARDS)) }
    fun toggle(i: Int) = ui.update { s -> s.copy(suggestions = s.suggestions.mapIndexed { j, x -> if (j == i) x.copy(keep = !x.keep) else x }) }

    fun pickPdf(uri: Uri) = viewModelScope.launch {
        val name = app.files.displayName(uri)
        val bytes = runCatching { app.files.readBytes(uri) }.getOrNull()
        ui.update {
            when {
                bytes == null -> it.copy(error = "Não consegui ler $name.")
                bytes.size > MAX_PDF_BYTES -> it.copy(error = "O PDF tem mais de 20 MB. Use um arquivo menor ou cole só o trecho que interessa.")
                else -> it.copy(pdf = bytes, pdfName = name, error = "")
            }
        }
    }

    fun generate() {
        val key = apiKey.value ?: return
        val s = ui.value
        if (!s.ready) return
        ui.update { it.copy(loading = true, error = "", suggestions = emptyList()) }
        viewModelScope.launch {
            val out = app.generator.generate(
                apiKey = key,
                text = if (s.source == GenerateUi.Source.TEXT) s.text else null,
                pdf = if (s.source == GenerateUi.Source.PDF) s.pdf else null,
                count = s.count,
            )
            ui.update {
                when (out) {
                    is CardGenerator.Outcome.Cards -> it.copy(loading = false, suggestions = out.cards.map { c -> Suggestion(c) })
                    is CardGenerator.Outcome.Failed -> it.copy(loading = false, error = out.message)
                }
            }
        }
    }

    /** Salva as sugestões marcadas no deck e avisa quantas fichas entraram (na thread principal). */
    fun save(onDone: (Int) -> Unit) = viewModelScope.launch { onDone(app.repo.addCards(deckId, ui.value.kept)) }
}

@Composable
fun GenerateScreen(deckId: Long, onBack: () -> Unit, openSettings: () -> Unit, onSaved: (Int) -> Unit) {
    val vm = appViewModel(key = "generate-$deckId") { GenerateViewModel(it, deckId) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val apiKey by vm.apiKey.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.pickPdf(uri) }
    val lcd = LocalLcd.current

    if (apiKey == null) {
        Page(title = "Gerar com IA", small = true, eyebrow = ui.deckName, onBack = onBack, bottom = { Key("Ir para os Ajustes", openSettings, variant = KeyVariant.BAR) }) {
            OutlineBox(gap = 10.dp) {
                Label("Falta a chave da API")
                Text(
                    "Para gerar fichas, o app usa o Claude, da Anthropic, com a sua chave da API. Crie uma em console.anthropic.com " +
                        "e informe em Ajustes → Gerar fichas com IA. O uso é cobrado na sua conta da Anthropic.",
                    style = Type.mono(14.sp),
                )
            }
        }
        return
    }

    val kept = ui.kept.size
    Page(
        title = "Gerar com IA",
        small = true,
        eyebrow = ui.deckName,
        onBack = onBack,
        bottom = {
            when {
                ui.suggestions.isNotEmpty() -> Key(
                    if (kept == 1) "Salvar 1 ficha" else "Salvar $kept fichas",
                    { vm.save(onSaved) },
                    variant = KeyVariant.BAR,
                    enabled = kept > 0,
                )
                else -> Key(if (ui.loading) "Gerando…" else "▶ Gerar fichas", vm::generate, variant = KeyVariant.BAR, enabled = ui.ready)
            }
        },
    ) {
        if (ui.suggestions.isEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Colar texto", ui.source == GenerateUi.Source.TEXT, { vm.setSource(GenerateUi.Source.TEXT) }, Modifier.weight(1f))
                Choice("PDF", ui.source == GenerateUi.Source.PDF, { vm.setSource(GenerateUi.Source.PDF) }, Modifier.weight(1f))
            }
            if (ui.source == GenerateUi.Source.TEXT) {
                LcdField(
                    "Material", ui.text, vm::setText, singleLine = false, minLines = 8, style = Type.mono(15.sp),
                    placeholder = "Cole aqui um trecho de livro, uma aula, um resumo…", capitalization = KeyboardCapitalization.Sentences,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Key(ui.pdfName?.let { "PDF: $it" } ?: "Escolher PDF", { pick.launch(arrayOf("application/pdf")) }, Modifier.fillMaxWidth(), KeyVariant.OUTLINE)
                    Hint("Até 20 MB e 600 páginas. O modelo lê o texto e as imagens do PDF.")
                }
            }
            Panel(gap = 10.dp) {
                Label("Até quantas fichas", onPanel = true, heading = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Key("−5", { vm.setCount(ui.count - 5) }, variant = KeyVariant.LIT_OUTLINE, enabled = ui.count > AI_MIN_CARDS, contentDescription = "Menos fichas")
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Seg(ui.count, digits = 2, size = 50.sp, onPanel = true) }
                    Key("+5", { vm.setCount(ui.count + 5) }, variant = KeyVariant.LIT_OUTLINE, enabled = ui.count < AI_MAX_CARDS, contentDescription = "Mais fichas")
                }
            }
            if (ui.error.isNotEmpty()) Text(ui.error, style = Type.mono(14.sp), color = lcd.ink)
            if (ui.loading) EmptyText("Gerando fichas… pode levar um minuto")
            Hint(
                "O material vai para a API da Anthropic (Claude) só quando você toca em Gerar, e o uso é cobrado na sua conta. " +
                    "Você revisa cada ficha antes de salvar.",
            )
        } else {
            Hint("Toque numa sugestão para descartar ou manter. Só as marcadas entram no deck.")
            ui.suggestions.forEachIndexed { i, s -> SuggestionRow(s) { vm.toggle(i) } }
            if (ui.error.isNotEmpty()) Text(ui.error, style = Type.mono(14.sp))
        }
    }
}

@Composable
private fun SuggestionRow(s: Suggestion, onToggle: () -> Unit) {
    val lcd = LocalLcd.current
    val shape = RoundedCornerShape(10.dp)
    val c = s.card
    val cloze = hasCloze(c.front)
    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (s.keep) 1f else 0.45f)
            .clip(shape)
            .background(lcd.bg)
            .border(2.dp, lcd.panel, shape)
            .clickable(role = Role.Checkbox, onClickLabel = if (s.keep) "Descartar" else "Manter", onClick = onToggle)
            .semantics { selected = s.keep }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            buildString {
                append(if (s.keep) "■ MANTER" else "□ DESCARTADA")
                append(if (cloze) " · LACUNAS (${clozeNumbers(c.front).size})" else " · FRENTE E VERSO")
                if (c.tags.isNotEmpty()) append(" · " + c.tags.joinToString(" · "))
            }.up(),
            style = Type.mono(11.sp, 0.14.em),
            color = lcd.muted,
        )
        if (cloze) {
            // Os trechos que viram lacuna aparecem destacados (invertidos), como no estudo.
            val text = buildAnnotatedString {
                for (p in parseCloze(c.front)) when (p) {
                    is ClozePart.Plain -> append(p.text)
                    is ClozePart.Hole -> withStyle(SpanStyle(background = lcd.panel, color = lcd.bg)) { append(p.answer) }
                }
            }
            Text(text, style = Type.mono(15.sp))
        } else {
            Text(c.front.up(), style = Type.lcd(22.sp))
            Text("> ${c.back}", style = Type.mono(14.sp))
        }
        if (c.explanation.isNotBlank()) Text("POR QUÊ: ${c.explanation}", style = Type.mono(12.sp), color = lcd.muted)
    }
}
