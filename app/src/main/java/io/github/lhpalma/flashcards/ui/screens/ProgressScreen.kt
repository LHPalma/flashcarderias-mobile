package io.github.lhpalma.flashcards.ui.screens

import io.github.lhpalma.flashcards.core.labelImages
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
import io.github.lhpalma.flashcards.core.DAY_MS
import io.github.lhpalma.flashcards.core.forecast
import io.github.lhpalma.flashcards.core.formatSeconds
import io.github.lhpalma.flashcards.core.timeStats
import io.github.lhpalma.flashcards.core.misses
import io.github.lhpalma.flashcards.core.DayStat
import io.github.lhpalma.flashcards.core.MIN_RETENTION_SAMPLE
import io.github.lhpalma.flashcards.core.Retention
import io.github.lhpalma.flashcards.core.retentionBy
import io.github.lhpalma.flashcards.core.startOfDay
import io.github.lhpalma.flashcards.core.HeatCell
import io.github.lhpalma.flashcards.core.MONTHS
import io.github.lhpalma.flashcards.core.WEEKDAYS
import io.github.lhpalma.flashcards.core.bestStreak
import io.github.lhpalma.flashcards.core.buildHeatmap
import io.github.lhpalma.flashcards.core.currentStreak
import io.github.lhpalma.flashcards.core.dayKey
import io.github.lhpalma.flashcards.core.tally
import io.github.lhpalma.flashcards.core.weekdayIndex
import io.github.lhpalma.flashcards.ui.components.Hint
import io.github.lhpalma.flashcards.ui.components.Label
import io.github.lhpalma.flashcards.ui.components.OutlineBox
import io.github.lhpalma.flashcards.ui.components.Page
import io.github.lhpalma.flashcards.ui.components.Panel
import io.github.lhpalma.flashcards.ui.components.Seg
import io.github.lhpalma.flashcards.ui.components.SegBar
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import io.github.lhpalma.flashcards.ui.theme.Type
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class ProgressUi(
    val loaded: Boolean = false,
    val map: Map<String, DayStat> = emptyMap(),
    val cols: List<List<HeatCell>> = emptyList(),
    val todayKey: String = "",
    val streak: Int = 0,
    val best: Int = 0,
    val activeDays: Int = 0,
    val total: Int = 0,
    val ok: Int = 0,
    val bestDay: Int = 0,
    val mastered: Int = 0,
    val goal: Int = 20,
)

/** Estatísticas para aprofundar: retenção por deck e por tag. */
data class Insights(
    val loaded: Boolean = false,
    val byDeck: List<Pair<String, Retention>> = emptyList(), // todos os decks com revisões, do mais fraco ao mais forte
    val byTag: List<Pair<String, Retention>> = emptyList(), // tags com amostra suficiente, da mais fraca à mais forte
    val forecast: List<Int> = emptyList(), // revisões previstas por dia, de hoje a 29 dias à frente
    val avgMs: Int? = null, // tempo médio por resposta (nulo = ainda sem respostas medidas)
    val slowest: List<Pair<String, Int>> = emptyList(), // frente da ficha → tempo médio
    val todo: Int = 0, // fichas para hoje
    val forgot: Int = 0, // erros de quem já sabia (30 dias)
    val neverKnew: Int = 0, // "Não sei" (30 dias)
    val topNeverKnew: List<Pair<String, Int>> = emptyList(), // frente da ficha → vezes que abriu com "Não sei"
)

class ProgressViewModel(app: FlashcardsApp) : ViewModel() {
    private val repo = app.repo

    @OptIn(ExperimentalCoroutinesApi::class)
    val insights = combine(
        // Últimos 30 dias, contando hoje: a janela anda quando o dia vira.
        clock(60_000).map { startOfDay(it) - 29 * DAY_MS }.distinctUntilChanged().flatMapLatest { repo.observeAnswersSince(it) },
        repo.observeDecks(),
        repo.observeCardInfo(),
        repo.observeCounts(clock(60_000)),
    ) { answers, decks, cards, counts ->
        val fronts = cards.associate { it.id to labelImages(it.front) }
        val time = timeStats(answers)
        val miss = misses(answers)
        val names = decks.associate { it.id.toString() to it.name }
        val tags = cards.associate { it.id to it.tags }
        Insights(
            loaded = true,
            byDeck = retentionBy(answers) { listOf(it.deckId.toString()) }
                .mapNotNull { (id, r) -> names[id]?.let { it to r } }
                .sortedBy { it.second.pct },
            byTag = retentionBy(answers) { tags[it.cardId].orEmpty() }
                .filter { it.value.total >= MIN_RETENTION_SAMPLE }
                .toList()
                .sortedBy { it.second.pct },
            forecast = forecast(
                cards.filter { it.state == CardState.REVIEW || it.state == CardState.LEARNING }.map { it.due },
                System.currentTimeMillis(),
            ).toList(),
            avgMs = time?.avgMs,
            slowest = time?.slowest.orEmpty().mapNotNull { (id, ms) -> fronts[id]?.let { it to ms } },
            todo = counts.values.sumOf { it.todo },
            forgot = miss.forgot,
            neverKnew = miss.neverKnew,
            topNeverKnew = miss.topNeverKnew.mapNotNull { (id, n) -> fronts[id]?.let { it to n } },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Insights())
    // A conta muda quando há revisão nova ou quando o dia vira.
    private val today = clock(60_000).map { dayKey(it) }.distinctUntilChanged()

    val ui = combine(repo.observeGrades(), repo.observeMastered(), repo.observeSettings(), today) { logs, mastered, settings, todayKey ->
        val now = System.currentTimeMillis()
        val map = tally(logs)
        val days = map.values
        ProgressUi(
            loaded = true,
            map = map,
            cols = buildHeatmap(map, now),
            todayKey = todayKey,
            streak = currentStreak(map, now),
            best = bestStreak(map),
            activeDays = days.size,
            total = days.sumOf { it.n },
            ok = days.sumOf { it.ok },
            bestDay = days.maxOfOrNull { it.n } ?: 0,
            mastered = mastered,
            goal = maxOf(1, settings.dailyGoal),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProgressUi())
}

@Composable
fun ProgressScreen(onBack: () -> Unit) {
    val vm = appViewModel { ProgressViewModel(it) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val insights by vm.insights.collectAsStateWithLifecycle()
    val lcd = LocalLcd.current
    var picked by rememberSaveable { mutableStateOf<String?>(null) }

    val flat = remember(ui.cols) { ui.cols.flatten() }
    val sel = flat.find { it.key == (picked ?: ui.todayKey) } ?: flat.find { it.key == ui.todayKey }
    val doneToday = ui.map[ui.todayKey]?.n ?: 0
    val goalLit = Math.round(minOf(1f, doneToday.toFloat() / ui.goal) * 10)
    val accuracy = if (ui.total > 0) Math.round(ui.ok * 100f / ui.total) else 0

    Page(title = "Progresso", eyebrow = "FLASHCARDS // LOG", onBack = onBack) {
        Panel {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Label("Sequência", onPanel = true)
                    Seg(ui.streak, size = 72.sp, onPanel = true)
                    Label("Dias seguidos", onPanel = true)
                }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Label("Meta de hoje · $doneToday/${ui.goal}", onPanel = true)
                        SegBar(
                            goalLit, lcd.pt, lcd.pt.copy(alpha = 0.2f), height = 12.dp,
                            modifier = Modifier.semantics { contentDescription = "$doneToday de ${ui.goal} revisões hoje" },
                        )
                    }
                    Row {
                        Label("Recorde", onPanel = true, modifier = Modifier.weight(1f))
                        Label("${ui.best} D", color = lcd.pt)
                    }
                }
            }
        }

        Panel {
            Row(verticalAlignment = Alignment.Bottom) {
                Label("Últimas 22 semanas", onPanel = true, heading = true, modifier = Modifier.weight(1f))
                Text("${pad(ui.activeDays, 3)} DIAS ATIVOS", style = Type.mono(12.sp, 0.08.em))
            }
            if (ui.cols.isNotEmpty()) Heatmap(ui.cols, ui.todayKey, sel?.key) { picked = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("Toque num dia", onPanel = true, modifier = Modifier.weight(1f))
                Row(Modifier.clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Label("menos", onPanel = true)
                    for (l in 0..4) Box(Modifier.size(10.dp).background(levelColor(l)))
                    Label("mais", onPanel = true)
                }
            }
            HorizontalDivider(thickness = 2.dp, color = lcd.pt.copy(alpha = 0.25f))
            if (sel != null) {
                val d = sel.date
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.SpaceBetween) {
                    val style = Type.mono(14.sp, 0.06.em)
                    Text("${WEEKDAYS[d.weekdayIndex()]} ${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}", style = style)
                    Text("${sel.n} FICHAS", style = style)
                    Text(if (sel.n > 0) "${Math.round(sel.ok * 100f / sel.n)}% ACERTO" else "SEM ESTUDO", style = style)
                }
            }
        }

        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatBox("Taxa de acerto", accuracy, 3, "por cento", Modifier.weight(1f))
            StatBox("Revisões", ui.total, 4, "no total", Modifier.weight(1f))
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatBox("Melhor dia", ui.bestDay, 3, "fichas em um dia", Modifier.weight(1f))
            StatBox("Dominadas", ui.mastered, 3, "intervalo de 21 d ou mais", Modifier.weight(1f))
        }

        if (insights.loaded) {
            ForecastPanel(insights.forecast)
            RetentionPanel(insights)
            MissesPanel(insights)
            TimePanel(insights)
        }
    }
}

/**
 * Intensidade de cada dia. O nível 0 ("sem estudo") é quase apagado de propósito; do nível 1 em diante, cada
 * quadrado tem bom contraste contra o painel, para quem enxerga pouco ainda distinguir os dias estudados.
 */
@Composable
private fun levelColor(level: Int) = LocalLcd.current.pt.copy(alpha = listOf(0.12f, 0.45f, 0.62f, 0.8f, 1f)[level])

@Composable
private fun Heatmap(cols: List<List<HeatCell>>, todayKey: String, selected: String?, onPick: (String) -> Unit) {
    val lcd = LocalLcd.current
    val gap = 3.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // O quadrado encolhe em telas estreitas (22 colunas + rótulos dos dias + espaços).
        val cell = ((maxWidth - 30.dp - gap * (cols.size - 1)) / cols.size).coerceIn(8.dp, 14.dp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Meses, só na primeira coluna de cada mês.
            Row(Modifier.padding(start = 30.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(gap)) {
                var last = -1
                for (col in cols) {
                    val m = col[0].date.monthValue - 1
                    Box(Modifier.width(cell)) {
                        if (m != last) {
                            Text(MONTHS[m], style = Type.mono(10.sp, 0.04.em), color = lcd.pm, softWrap = false, modifier = Modifier.wrapContentWidth(unbounded = true, align = Alignment.Start))
                        }
                    }
                    last = m
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.width(24.dp).clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(gap)) {
                    WEEKDAYS.forEachIndexed { i, w ->
                        Box(Modifier.height(cell), contentAlignment = Alignment.CenterStart) {
                            if (i % 2 == 1) Text(w, style = Type.mono(9.sp).copy(lineHeight = 9.sp), color = lcd.pm, softWrap = false)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (col in cols) {
                        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                            for (c in col) {
                                val isSel = c.key == selected
                                Box(
                                    Modifier
                                        .size(cell)
                                        .then(if (c.future) Modifier else Modifier.background(levelColor(c.level)))
                                        .then(if (isSel || c.key == todayKey) Modifier.border(if (isSel) 2.dp else 1.dp, lcd.pt) else Modifier)
                                        .then(
                                            if (c.future) Modifier.clearAndSetSemantics { }
                                            else Modifier
                                                .clickable { onPick(c.key) }
                                                .semantics {
                                                    contentDescription = "${c.date.dayOfMonth} de ${MONTHS[c.date.monthValue - 1]}: ${c.n} fichas"
                                                    this.selected = isSel
                                                },
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Barras de revisões previstas por dia, nos próximos 30 dias. Tocar numa barra mostra o dia. */
@Composable
private fun ForecastPanel(days: List<Int>) {
    if (days.isEmpty()) return
    val lcd = LocalLcd.current
    var picked by rememberSaveable { mutableStateOf(0) }
    val today = java.time.LocalDate.now()
    fun label(i: Int): String {
        val d = today.plusDays(i.toLong())
        return if (i == 0) "HOJE" else "${WEEKDAYS[d.weekdayIndex()]} ${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}"
    }
    val max = maxOf(1, days.max())
    val peak = days.indices.maxBy { days[it] }
    Panel(gap = 12.dp) {
        Row(verticalAlignment = Alignment.Bottom) {
            Label("Próximos 30 dias", onPanel = true, heading = true, modifier = Modifier.weight(1f))
            Text(if (days.sum() == 1) "1 REVISÃO" else "${days.sum()} REVISÕES", style = Type.mono(12.sp, 0.08.em))
        }
        Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            days.forEachIndexed { i, n ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { picked = i }
                        .semantics { contentDescription = "${label(i)}: $n revisões"; selected = i == picked },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val h = if (n == 0) 0.04f else (n.toFloat() / max).coerceAtLeast(0.08f)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(h)
                            .background(if (i == picked) lcd.pt else lcd.pt.copy(alpha = if (n == 0) 0.15f else 0.55f)),
                    )
                }
            }
        }
        Row(Modifier.clearAndSetSemantics { }) {
            Text("HOJE", style = Type.mono(10.sp, 0.04.em), color = lcd.pm, modifier = Modifier.weight(1f))
            Text("+15 D", style = Type.mono(10.sp, 0.04.em), color = lcd.pm, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            Text("+29 D", style = Type.mono(10.sp, 0.04.em), color = lcd.pm, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
        HorizontalDivider(thickness = 2.dp, color = lcd.pt.copy(alpha = 0.25f))
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(label(picked), style = Type.mono(14.sp, 0.06.em), modifier = Modifier.weight(1f))
            Text(if (days[picked] == 1) "1 REVISÃO" else "${days[picked]} REVISÕES", style = Type.mono(14.sp, 0.06.em))
        }
        if (days[peak] > 0) Label("Pico: ${days[peak]} em ${label(peak).lowercase()}", onPanel = true)
    }
}

/**
 * Retenção real dos últimos 30 dias: de cada deck e das tags com amostra suficiente, da mais fraca para a mais
 * forte, para mostrar onde vale reforçar.
 */
@Composable
private fun RetentionPanel(insights: Insights) {
    Panel(gap = 12.dp) {
        Label("Retenção · últimos 30 dias", onPanel = true, heading = true)
        if (insights.byDeck.isEmpty()) {
            Text("Ainda não há revisões de fichas já aprendidas neste período.", style = Type.mono(14.sp), color = LocalLcd.current.pm)
        } else {
            Text("Quantas fichas já aprendidas você lembrou na primeira tentativa do dia.", style = Type.mono(13.sp), color = LocalLcd.current.pm)
            Label("Por deck", onPanel = true)
            for ((name, r) in insights.byDeck) RetentionRow(name, r)
            if (insights.byTag.isNotEmpty()) {
                Label("Por tag · as mais fracas primeiro", onPanel = true)
                for ((tag, r) in insights.byTag.take(8)) RetentionRow("#$tag", r)
            }
        }
    }
}

/**
 * Erros dos últimos 30 dias, separados: "esqueci" (sabia e não lembrou: revisar mais vezes) e "não sabia" (abriu com
 * "Não sei": precisa entender, não só repetir). Lista as fichas com mais "Não sei", que pedem uma boa explicação.
 */
@Composable
private fun MissesPanel(insights: Insights) {
    val lcd = LocalLcd.current
    Panel(gap = 12.dp) {
        Label("Erros · últimos 30 dias", onPanel = true, heading = true)
        if (insights.forgot + insights.neverKnew == 0) {
            Text("Nenhum erro de ficha já aprendida e nenhum \"não sei\" neste período.", style = Type.mono(14.sp), color = lcd.pm)
            return@Panel
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Seg(insights.forgot, digits = 0, size = 40.sp, onPanel = true)
                Label("Esqueci · sabia e não lembrou", onPanel = true)
            }
            Column(Modifier.weight(1f)) {
                Seg(insights.neverKnew, digits = 0, size = 40.sp, onPanel = true)
                Label("Não sabia · tocou em não sei", onPanel = true)
            }
        }
        if (insights.topNeverKnew.isNotEmpty()) {
            Label("Mais \"não sei\" · vale escrever uma explicação", onPanel = true)
            for ((front, n) in insights.topNeverKnew) {
                Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Bottom) {
                    Text(front, style = Type.mono(14.sp, 0.04.em), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${n}×", style = Type.mono(13.sp, 0.06.em), color = lcd.pm)
                }
            }
        }
    }
}

/** Tempo de resposta dos últimos 30 dias: média, duração estimada da sessão de hoje e as fichas mais lentas. */
@Composable
private fun TimePanel(insights: Insights) {
    val lcd = LocalLcd.current
    Panel(gap = 12.dp) {
        Label("Tempo de resposta · últimos 30 dias", onPanel = true, heading = true)
        val avg = insights.avgMs
        if (avg == null) {
            Text("O tempo de cada resposta passa a ser medido a partir desta versão. Estude um pouco e volte aqui.", style = Type.mono(14.sp), color = lcd.pm)
            return@Panel
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column {
                Seg(formatSeconds(avg).removeSuffix(" s"), digits = 0, size = 46.sp, onPanel = true)
                Label("segundos por ficha", onPanel = true)
            }
            if (insights.todo > 0) {
                val minutes = maxOf(1, Math.round(insights.todo * avg / 60_000f))
                Column(Modifier.weight(1f)) {
                    Text("~$minutes MIN", style = Type.lcd(32.sp).copy(lineHeight = 32.sp))
                    Label("para as ${insights.todo} fichas de hoje", onPanel = true)
                }
            }
        }
        if (insights.slowest.isNotEmpty()) {
            Label("As mais lentas · lembra, mas com esforço", onPanel = true)
            for ((front, ms) in insights.slowest) {
                Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Bottom) {
                    Text(front, style = Type.mono(14.sp, 0.04.em), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(formatSeconds(ms).uppercase(), style = Type.mono(13.sp, 0.06.em), color = lcd.pm)
                }
            }
        }
    }
}

@Composable
private fun RetentionRow(name: String, r: Retention) {
    val lcd = LocalLcd.current
    Column(
        Modifier.semantics(mergeDescendants = true) { contentDescription = "$name: ${r.pct}% em ${r.total} revisões" },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(name.uppercase(), style = Type.mono(14.sp, 0.06.em), modifier = Modifier.weight(1f))
            Text("${r.pct}% · ${r.total}", style = Type.mono(13.sp, 0.06.em), color = lcd.pm)
        }
        SegBar(Math.round(r.pct / 10f), lcd.pt, lcd.pt.copy(alpha = 0.2f), height = 8.dp)
    }
}

@Composable
private fun StatBox(label: String, value: Int, digits: Int, hint: String, modifier: Modifier) {
    OutlineBox(modifier.fillMaxHeight()) {
        Label(label)
        Seg(value, digits = digits, size = 46.sp)
        Hint(hint)
    }
}
