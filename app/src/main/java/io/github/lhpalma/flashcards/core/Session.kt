// Qual ficha mostrar agora numa sessão de estudo. Lógica pura, sem interface nem banco.
package io.github.lhpalma.flashcards.core

import kotlin.math.ceil
import kotlin.math.max

sealed interface Next {
    /** Há uma ficha para mostrar. */
    data class Card(val id: Long) : Next

    /** Só restam fichas cujo prazo ainda não chegou. */
    data class Wait(val nextDue: Long, val waiting: Int) : Next

    /** A fila acabou. */
    data object Done : Next
}

/**
 * Fichas novas e de revisão estão sempre disponíveis. Uma ficha em aprendizado (por exemplo, depois de
 * "Errei", que mostra 1 min) só volta quando o prazo do botão passar. Se só sobraram fichas assim, devolve
 * [Next.Wait] em vez de mostrá-las na hora, para os prazos que aparecem nos botões serem verdadeiros.
 * Com [ahead], o usuário escolheu adiantar: mostra a que vence primeiro.
 */
fun pickNext(queue: List<Long>, cards: Map<Long, Scheduled>, now: Long, ahead: Boolean = false): Next {
    val live = queue.filter { it in cards }
    if (live.isEmpty()) return Next.Done

    val ready = live.firstOrNull { id ->
        val c = cards.getValue(id)
        c.state != CardState.LEARNING || c.due <= now
    }
    if (ready != null) return Next.Card(ready)

    val byDue = live.sortedBy { cards.getValue(it).due }
    if (ahead) return Next.Card(byDue.first())
    return Next.Wait(cards.getValue(byDue.first()).due, live.size)
}

/** Aviso da tela inicial: fichas que você errou e ainda esperam o prazo para voltar. */
fun waitingText(waiting: Int, nextDue: Long, now: Long): String {
    val whenText = formatDue(nextDue, now)
    return if (waiting == 1) "1 ficha volta em $whenText" else "$waiting fichas em espera · a próxima volta em $whenText"
}

/** Minutos e segundos para a contagem regressiva ("00:42"). */
fun formatCountdown(ms: Long): Pair<Int, Int> {
    val total = max(0, ceil(ms / 1000.0).toInt())
    return (total / 60) to (total % 60)
}

/**
 * O contador e a barra do topo do estudo. [pos] é a ficha da vez entre as [all] do dia; [lit] são os segmentos
 * (de 10) das fichas concluídas e [seenLit] os das já vistas pelo menos uma vez, concluídas ou não.
 */
data class StudyProgress(val pos: Int, val all: Int, val lit: Int, val seenLit: Int)

/**
 * Progresso do estudo. Uma ficha só é concluída quando sai da sessão, e uma ficha nova costuma voltar algumas vezes
 * (em aprendizado) antes disso: contando só as concluídas, o contador ficava parado enquanto a pessoa respondia.
 * Por isso a posição conta as fichas já vistas ([seen], nesta sessão), e a ficha da vez só soma uma se for inédita
 * ([currentSeen] falso). [doneBefore]: fichas feitas hoje antes desta sessão, que contam como vistas e concluídas.
 */
fun studyProgress(doneBefore: Int, finished: Int, seen: Int, total: Int, currentSeen: Boolean): StudyProgress {
    val all = maxOf(1, doneBefore + total)
    val done = doneBefore + finished
    val viewed = maxOf(done, doneBefore + seen)
    fun segs(k: Int) = Math.round(k * 10f / all).coerceIn(0, 10)
    return StudyProgress(
        pos = minOf(viewed + if (currentSeen) 0 else 1, all).coerceAtLeast(1),
        all = all,
        lit = segs(done),
        seenLit = segs(viewed),
    )
}
