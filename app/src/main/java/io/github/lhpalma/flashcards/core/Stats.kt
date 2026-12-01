// Estatísticas de estudo: dias ativos, sequência, mapa de calor e distribuição por estágio.
package io.github.lhpalma.flashcards.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class DayStat(val n: Int, val ok: Int) // revisões no dia; revisões com nota Bom ou Fácil

/** Uma revisão, reduzida ao que as estatísticas usam. */
data class GradeAt(val ts: Long, val grade: Grade)

private fun localDate(ts: Long): LocalDate = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate()

fun dayKey(ts: Long): String = localDate(ts).toString() // "2026-11-18"

fun dayKey(date: LocalDate): String = date.toString()

fun tally(logs: Iterable<GradeAt>): Map<String, DayStat> {
    val map = HashMap<String, DayStat>()
    for (l in logs) {
        val k = dayKey(l.ts)
        val s = map[k] ?: DayStat(0, 0)
        map[k] = DayStat(s.n + 1, s.ok + if (l.grade >= 3) 1 else 0)
    }
    return map
}

/** Dias seguidos até hoje. Se hoje ainda não tem revisão, a sequência de ontem continua valendo. */
fun currentStreak(map: Map<String, DayStat>, now: Long): Int {
    var d = localDate(now)
    if (dayKey(d) !in map) d = d.minusDays(1)
    var n = 0
    while (dayKey(d) in map) {
        n++
        d = d.minusDays(1)
    }
    return n
}

fun bestStreak(map: Map<String, DayStat>): Int {
    var best = 0
    var run = 0
    var prev: Long? = null
    for (k in map.keys.sorted()) {
        val day = LocalDate.parse(k).toEpochDay()
        run = if (prev != null && day - prev == 1L) run + 1 else 1
        prev = day
        if (run > best) best = run
    }
    return best
}

fun heatLevel(n: Int): Int = when {
    n <= 0 -> 0
    n <= 4 -> 1
    n <= 14 -> 2
    n <= 29 -> 3
    else -> 4
}

data class HeatCell(val key: String, val date: LocalDate, val n: Int, val ok: Int, val level: Int, val future: Boolean)

/** Colunas de 7 dias (domingo a sábado), da semana mais antiga até a de hoje. */
fun buildHeatmap(map: Map<String, DayStat>, now: Long, weeks: Int = 22): List<List<HeatCell>> {
    val today = localDate(now)
    val sundayOffset = today.dayOfWeek.value % 7 // domingo = 0
    val start = today.minusDays((sundayOffset + (weeks - 1) * 7).toLong())
    return (0 until weeks).map { w ->
        (0 until 7).map { d ->
            val date = start.plusDays((w * 7 + d).toLong())
            val key = dayKey(date)
            val s = map[key] ?: DayStat(0, 0)
            HeatCell(key, date, s.n, s.ok, heatLevel(s.n), date.isAfter(today))
        }
    }
}

val MONTHS = listOf("JAN", "FEV", "MAR", "ABR", "MAI", "JUN", "JUL", "AGO", "SET", "OUT", "NOV", "DEZ")
val WEEKDAYS = listOf("DOM", "SEG", "TER", "QUA", "QUI", "SEX", "SÁB")

/** Dia da semana com domingo = 0, como em [WEEKDAYS]. */
fun LocalDate.weekdayIndex(): Int = dayOfWeek.value % 7

data class Bucket(val label: String, val count: Int)

/** Distribuição das fichas por estágio, para o histograma do deck. */
fun stageBuckets(cards: Iterable<Pair<CardState, Int>>): List<Bucket> {
    val counts = IntArray(6)
    for ((state, interval) in cards) {
        val i = when {
            state == CardState.NEW -> 0
            state == CardState.LEARNING -> 1
            interval <= 1 -> 2
            interval <= 7 -> 3
            interval <= 30 -> 4
            else -> 5
        }
        counts[i]++
    }
    return listOf("NOVA", "APR", "1 D", "7 D", "30 D", "30 D+").mapIndexed { i, label -> Bucket(label, counts[i]) }
}
