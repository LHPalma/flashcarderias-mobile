package io.github.lhpalma.flashcards.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.lhpalma.flashcards.core.NewOrder
import io.github.lhpalma.flashcards.core.Algorithm
import io.github.lhpalma.flashcards.core.CardState
import io.github.lhpalma.flashcards.core.SchedulerConfig
import io.github.lhpalma.flashcards.core.LearningMode
import io.github.lhpalma.flashcards.core.NoteType
import io.github.lhpalma.flashcards.core.Scheduled
import io.github.lhpalma.flashcards.core.Srs
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// As classes abaixo são, ao mesmo tempo, tabelas do Room e o formato do backup em JSON.
// Os nomes dos campos são os mesmos do app web, então um backup feito lá abre aqui e vice-versa.

@Serializable
@Entity(tableName = "decks", indices = [Index("groupId")])
data class Deck(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val groupId: Long? = null, // sem grupo = fica solto na tela inicial
    /** No estudo, digitar a resposta antes de virar a ficha. */
    @ColumnInfo(defaultValue = "0")
    val typeAnswer: Boolean = false,
    /** Data da prova (modo prova): até lá, tudo é revisto antes dela. Nula = sem prova. */
    val examDate: Long? = null,
)

/** Grupo de decks. Pode ficar dentro de outro grupo ([parentId]). */
@Serializable
@Entity(tableName = "deck_groups")
data class Group(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val parentId: Long? = null,
    val createdAt: Long,
)

@Serializable
@Entity(
    tableName = "cards",
    indices = [Index("deckId"), Index("due"), Index(value = ["deckId", "state"]), Index("noteId")],
)
data class Card(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deckId: Long,
    val front: String,
    val back: String,
    /** Raciocínio, fonte ou exemplo, mostrado no verso depois da resposta. Opcional. */
    @ColumnInfo(defaultValue = "")
    val explanation: String = "",
    val tags: List<String> = emptyList(),
    val createdAt: Long,
    override val state: CardState,
    val ease: Double,
    val interval: Int,
    val reps: Int,
    val lapses: Int,
    override val due: Long,
    val step: Int = 0,
    /** Nota que gerou a ficha (lacunas, invertida). Nula = ficha avulsa, editada direto. */
    val noteId: Long? = null,
    /** Qual ficha da nota: 0 = frente → verso, 1 = invertida; no cloze, o número da lacuna. */
    @ColumnInfo(defaultValue = "0")
    val ord: Int = 0,
    /** FSRS: estabilidade em dias (0 = ainda sem memória do FSRS). */
    @ColumnInfo(defaultValue = "0")
    val stability: Double = 0.0,
    /** FSRS: dificuldade de 1 a 10. */
    @ColumnInfo(defaultValue = "0")
    val difficulty: Double = 0.0,
    /** Quando foi a última resposta (0 = nunca). */
    @ColumnInfo(defaultValue = "0")
    val lastReview: Long = 0,
) : Scheduled {
    val srs: Srs get() = Srs(state, ease, interval, reps, lapses, due, step, stability, difficulty, lastReview)

    fun withSrs(s: Srs): Card = copy(
        state = s.state, ease = s.ease, interval = s.interval, reps = s.reps, lapses = s.lapses, due = s.due, step = s.step,
        stability = s.stability, difficulty = s.difficulty, lastReview = s.lastReview,
    )

    companion object {
        fun create(deckId: Long, front: String, back: String, tags: List<String>, srs: Srs, now: Long, explanation: String = ""): Card =
            Card(
                deckId = deckId, front = front, back = back, explanation = explanation, tags = tags, createdAt = now,
                state = srs.state, ease = srs.ease, interval = srs.interval, reps = srs.reps,
                lapses = srs.lapses, due = srs.due, step = srs.step,
            )
    }
}

/**
 * Nota: o "original" de onde saem uma ou mais fichas. No básico, [front] e [back] são a frente e o verso
 * (com [reverse], também a ficha invertida). No cloze, [front] é o texto com as lacunas e [back] um extra opcional,
 * mostrado no verso. As fichas guardam a frente e o verso já prontos, então o app web consegue estudá-las.
 */
@Serializable
@Entity(tableName = "notes", indices = [Index("deckId")])
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deckId: Long,
    val type: NoteType,
    val front: String,
    val back: String = "",
    val explanation: String = "",
    val tags: List<String> = emptyList(),
    val reverse: Boolean = false,
    val createdAt: Long,
    /** Regiões escondidas da oclusão de imagem ([io.github.lhpalma.flashcards.core.Occlusion], em JSON); vazio nos outros tipos. */
    @ColumnInfo(defaultValue = "") val masks: String = "",
)

@Serializable
@Entity(tableName = "reviews", indices = [Index("deckId"), Index("ts"), Index("cardId")])
data class ReviewLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardId: Long,
    val deckId: Long,
    val ts: Long,
    val grade: Int,
    val wasNew: Boolean,
    /** Quanto tempo levou para responder (até 60 s; 0 = não medido, como nas revisões antigas). */
    @ColumnInfo(defaultValue = "0")
    val durationMs: Int = 0,
    /** "Acertei, mas chutei": a nota é a que foi escolhida, mas o agendamento usou Difícil. */
    @ColumnInfo(defaultValue = "0")
    val guessed: Boolean = false,
    /** "Não sei": a ficha foi aberta no modo aprender, sem tentativa de lembrar. A nota é 1 (Errei). */
    @ColumnInfo(defaultValue = "0")
    val unknown: Boolean = false,
)

/**
 * Demonstração em passagens ([io.github.lhpalma.flashcards.core.parseProof]). Fica no deck, mas fora da fila de fichas.
 * [position] e [missed] são a tentativa em andamento (para continuar de onde parou); [doneAt] e [lastMissed], o
 * resultado da última vez que foi até o fim.
 */
@Serializable
@Entity(tableName = "proofs", indices = [Index("deckId")])
data class Proof(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deckId: Long,
    val source: String,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
    @ColumnInfo(defaultValue = "") val missed: String = "",
    val doneAt: Long? = null,
    @ColumnInfo(defaultValue = "") val lastMissed: String = "",
    /** Quantas vezes foi até o fim (também muda a ordem das alternativas). */
    @ColumnInfo(defaultValue = "0") val runs: Int = 0,
    /** Dias entre as revisões da demonstração inteira; 0 = nunca terminada. */
    @ColumnInfo(defaultValue = "0") val interval: Int = 0,
    /** Começo do dia da próxima revisão; nulo = nunca terminada. */
    val due: Long? = null,
)

/** Chave/valor (configurações, estado do backup), com o valor em JSON. */
@Entity(tableName = "meta")
data class MetaRow(@PrimaryKey val key: String, val value: String)

@Serializable
enum class ThemeId {
    @SerialName("amber") AMBER,
    @SerialName("sage") SAGE,
    @SerialName("blue") BLUE,
    @SerialName("wine") WINE,
}

@Serializable
data class Settings(
    val newPerDay: Int = 10, // fichas novas por dia, por deck
    val dailyGoal: Int = 20, // meta de revisões por dia
    val theme: ThemeId = ThemeId.AMBER,
    val learningMode: LearningMode = LearningMode.FAST, // como uma ficha nova aprende
    val reminderEnabled: Boolean = false, // lembrete diário
    val reminderHour: Int = 20,
    val reminderMinute: Int = 0,
    /** Fichas da mesma nota (invertida, lacunas): só uma por dia. */
    val burySiblings: Boolean = true,
    /** Algoritmo de repetição: o clássico do app ou o FSRS. */
    val algorithm: Algorithm = Algorithm.CLASSIC,
    /** FSRS: chance de lembrar que cada revisão mira (0,70 a 0,97). */
    val retention: Double = 0.9,
    /** Fichas novas embaralhadas ou na ordem do deck. */
    val newOrder: NewOrder = NewOrder.RANDOM,
) {
    val scheduler: SchedulerConfig get() = SchedulerConfig(learningMode, algorithm, retention)
}

@Serializable
data class BackupState(
    val lastAt: Long? = null, // quando foi o último backup
    val snoozeUntil: Long? = null, // "Depois": não avisar antes disso
)

/** Arquivo de backup. Versão 2 = com grupos de decks; backups da versão 1 continuam sendo aceitos. */
@Serializable
data class Backup(
    val version: Int,
    val exportedAt: Long,
    val groups: List<Group>? = null,
    val decks: List<Deck>,
    val cards: List<Card>,
    val reviews: List<ReviewLog> = emptyList(),
    val settings: Settings = Settings(),
    /** Notas (lacunas, invertidas). O app web ignora este campo e estuda as fichas normalmente. */
    val notes: List<Note> = emptyList(),
    /** Demonstrações em passagens. O app web ignora este campo. */
    val proofs: List<Proof> = emptyList(),
)
