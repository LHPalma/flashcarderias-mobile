package io.github.lhpalma.flashcards.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.lhpalma.flashcards.core.groupOptions
import io.github.lhpalma.flashcards.data.Group
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import io.github.lhpalma.flashcards.ui.theme.Type

/** Janela no estilo do app: fundo da página, borda escura grossa, cantos arredondados. */
@Composable
fun LcdDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val lcd = LocalLcd.current
    val shape = RoundedCornerShape(20.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .padding(12.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(lcd.bg)
                .border(3.dp, lcd.panel, shape),
        ) {
            CompositionLocalProvider(LocalContentColor provides lcd.ink) {
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
fun DialogTitle(text: String) {
    Text(text.up(), style = Type.head(26.sp).copy(lineHeight = 26.sp, letterSpacing = 0.em), modifier = Modifier.semantics { heading() })
}

/** Pergunta de confirmação (substitui o `window.confirm` do app web). */
@Composable
fun ConfirmDialog(title: String, message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    LcdDialog(onDismiss) {
        DialogTitle(title)
        Text(message, style = Type.mono(15.sp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("Cancelar", onDismiss, Modifier.weight(1f), KeyVariant.OUTLINE)
            Key(confirmLabel, { onConfirm(); onDismiss() }, Modifier.weight(1f))
        }
    }
}

/** Campo de texto escuro, com letra de LCD. */
@Composable
fun LcdField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = Type.lcd(26.sp),
    singleLine: Boolean = true,
    minLines: Int = 1,
    placeholder: String? = null,
    autoFocus: Boolean = false,
    showLabel: Boolean = true,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    secret: Boolean = false, // esconde o texto (chave da API)
    onDone: (() -> Unit)? = null,
) {
    val lcd = LocalLcd.current
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showLabel) FieldLabel(label)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            textStyle = style.copy(color = lcd.pt),
            cursorBrush = SolidColor(lcd.pt),
            keyboardOptions = KeyboardOptions(
                capitalization = capitalization,
                imeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .semantics { contentDescription = label },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(lcd.panel)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && placeholder != null) Text(placeholder, style = style, color = lcd.pm)
                    inner()
                }
            },
        )
    }
}

/** Como [LcdField], mas com a seleção do texto à vista (o editor de lacunas esconde o trecho selecionado). */
@Composable
fun LcdValueField(
    label: String,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = Type.mono(17.sp),
    minLines: Int = 4,
    autoFocus: Boolean = false,
) {
    val lcd = LocalLcd.current
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(label)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            minLines = minLines,
            textStyle = style.copy(color = lcd.pt),
            cursorBrush = SolidColor(lcd.pt),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(lcd.panel)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) { inner() }
            },
        )
    }
}

/** Seletor de grupo. Mostra o caminho completo ("Livros / Psicologia") de cada opção. */
@Composable
fun GroupSelect(
    label: String,
    groups: List<Group>,
    value: Long?,
    onChange: (Long?) -> Unit,
    exclude: Set<Long> = emptySet(),
    noneLabel: String = "(sem grupo)",
) {
    val lcd = LocalLcd.current
    var open by remember { mutableStateOf(false) }
    val options = remember(groups, exclude) { groupOptions(groups, exclude) }
    val current = options.find { it.id == value }?.label ?: noneLabel
    val style = Type.lcd(22.sp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(label)
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(lcd.panel)
                    .clickable(role = Role.DropdownList, onClickLabel = label) { open = true }
                    .semantics { contentDescription = label; stateDescription = current }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(current, style = style, color = lcd.pt, modifier = Modifier.weight(1f))
                Text("▾", style = style, color = lcd.pt)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = lcd.panel) {
                DropdownMenuItem(text = { Text(noneLabel, style = style, color = lcd.pt) }, onClick = { open = false; onChange(null) })
                for (o in options) {
                    DropdownMenuItem(text = { Text(o.label, style = style, color = lcd.pt) }, onClick = { open = false; onChange(o.id) })
                }
            }
        }
    }
}
