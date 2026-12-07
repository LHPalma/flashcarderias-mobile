package io.github.lhpalma.flashcards.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lhpalma.flashcards.core.DiagramKind
import io.github.lhpalma.flashcards.core.diagramMarkdown
import io.github.lhpalma.flashcards.core.diagramTemplates
import io.github.lhpalma.flashcards.ui.components.CardDiagram
import io.github.lhpalma.flashcards.ui.components.Chip
import io.github.lhpalma.flashcards.ui.components.Choice
import io.github.lhpalma.flashcards.ui.components.DialogTitle
import io.github.lhpalma.flashcards.ui.components.FieldLabel
import io.github.lhpalma.flashcards.ui.components.Hint
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import io.github.lhpalma.flashcards.ui.components.LcdDialog
import io.github.lhpalma.flashcards.ui.components.LcdField
import io.github.lhpalma.flashcards.ui.theme.Type
import kotlinx.coroutines.delay

/**
 * Inserir diagrama numa ficha: o tipo, um modelo para começar, o código e a prévia (desenhada no aparelho). O campo
 * escolhido em [fields] recebe o bloco de código; [onInsert] recebe o índice do campo e esse texto.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagramDialog(fields: List<String>, onInsert: (field: Int, markdown: String) -> Unit, onClose: () -> Unit) {
    var kind by rememberSaveable { mutableStateOf(DiagramKind.DOT) }
    var source by rememberSaveable { mutableStateOf(diagramTemplates(DiagramKind.DOT).first().second) }
    var field by rememberSaveable { mutableStateOf(0) }
    // A prévia espera a digitação parar, para não redesenhar a cada letra.
    var preview by rememberSaveable { mutableStateOf(source) }
    LaunchedEffect(source) {
        delay(700)
        preview = source
    }

    LcdDialog(onClose) {
        DialogTitle("Inserir diagrama")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("Tipo")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in DiagramKind.entries) Choice(k.label, kind == k, {
                    if (kind != k) {
                        kind = k
                        source = diagramTemplates(k).first().second
                        preview = source
                    }
                }, Modifier.weight(1f))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("Modelos")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((name, code) in diagramTemplates(kind)) Chip(name, source == code) {
                    source = code
                    preview = code
                }
            }
        }
        LcdField(
            "Código",
            source,
            { source = it },
            style = Type.mono(14.sp),
            singleLine = false,
            minLines = 6,
            capitalization = KeyboardCapitalization.None,
        )
        Hint(
            when (kind) {
                DiagramKind.DOT -> "Linguagem DOT do Graphviz: a -- b liga dois nós; a -> b é uma seta. Desenhado no aparelho, sem internet."
                DiagramKind.MERMAID -> "Mermaid: fluxogramas, sequência, estados, classes, mapas mentais e mais. A primeira linha diz o tipo. Desenhado no aparelho, sem internet."
                DiagramKind.SVG -> "SVG escrito à mão. Use currentColor para seguir a cor da ficha. Scripts e links são ignorados."
            },
        )
        if (preview.isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("Prévia")
            CardDiagram(kind, preview, null, maxHeight = 200.dp)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel("Colocar em")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fields.forEachIndexed { i, label -> Chip(label, field == i) { field = i } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("Cancelar", onClose, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key("Inserir ▮", { onInsert(field, diagramMarkdown(kind, source)); onClose() }, Modifier.weight(1f), enabled = source.isNotBlank())
        }
    }
}
