package io.github.lhpalma.flashcards

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import io.github.lhpalma.flashcards.data.AppDatabase
import io.github.lhpalma.flashcards.data.BackupArchive
import io.github.lhpalma.flashcards.data.MediaStore
import io.github.lhpalma.flashcards.data.mediaRefs
import io.github.lhpalma.flashcards.data.Repository
import io.github.lhpalma.flashcards.data.ThemeId
import io.github.lhpalma.flashcards.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

class FlashcardsApp : Application() {
    val db: AppDatabase by lazy { AppDatabase.open(this) }
    val repo: Repository by lazy { Repository(db) }
    val prefs: AppPrefs by lazy { AppPrefs(this) }
    val files: Files by lazy { Files(this) }
    val secrets: Secrets by lazy { Secrets(this) }
    val media: MediaStore by lazy { MediaStore(this) }
    val backups: Backups by lazy { Backups(this) }
    /** Gerador de fichas com IA. É `var` para os testes trocarem por um que fala com um servidor falso. */
    var generator: io.github.lhpalma.flashcards.ai.CardGenerator = io.github.lhpalma.flashcards.ai.CardGenerator()

    /** "Explicar com IA" no modo aprender. Também é `var` para os testes. */
    var explainer: io.github.lhpalma.flashcards.ai.Explainer = io.github.lhpalma.flashcards.ai.Explainer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // Garante que o lembrete diário continua agendado (por exemplo, depois de restaurar um backup com ele ligado).
        scope.launch {
            val s = repo.settings()
            if (s.reminderEnabled) runCatching { ReminderScheduler.apply(this@FlashcardsApp, s, replace = false) }
        }
        // Apaga as imagens que nenhuma ficha usa mais (ficha excluída, imagem trocada).
        scope.launch(Dispatchers.IO) { runCatching { media.cleanup(repo.usedMedia()) } }
    }
}

/** Preferências deste aparelho que não entram no backup. */
class AppPrefs(context: Context) {
    private val sp = context.getSharedPreferences("fc", Context.MODE_PRIVATE)

    private val _collapsed = MutableStateFlow(
        sp.getStringSet(KEY_COLLAPSED, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
    )

    /** Quais grupos estão fechados na tela inicial. Por padrão, tudo aberto. */
    val collapsed: StateFlow<Set<Long>> = _collapsed.asStateFlow()

    fun toggleCollapsed(id: Long) {
        val next = _collapsed.value.toMutableSet().apply { if (!remove(id)) add(id) }
        _collapsed.value = next
        sp.edit().putStringSet(KEY_COLLAPSED, next.map { it.toString() }.toSet()).apply()
    }

    /**
     * Cópia do tema escolhido, para a primeira tela já abrir com a cor certa (o tema "de verdade" fica nas
     * configurações, no banco, e entra no backup).
     */
    var theme: ThemeId
        get() = runCatching { ThemeId.valueOf(sp.getString(KEY_THEME, null) ?: "") }.getOrDefault(ThemeId.AMBER)
        set(value) = sp.edit().putString(KEY_THEME, value.name).apply()

    /** Progresso dos treinos (revisão rápida, erradas de hoje), para continuar de onde parou. */
    fun practiceProgress(key: String): String? = sp.getString("$KEY_PRACTICE$key", null)

    fun setPracticeProgress(key: String, value: String?) = sp.edit().apply {
        if (value == null) remove("$KEY_PRACTICE$key") else putString("$KEY_PRACTICE$key", value)
    }.apply()

    private companion object {
        const val KEY_PRACTICE = "practice/"
        const val KEY_COLLAPSED = "collapsed"
        const val KEY_THEME = "theme"
    }
}

/**
 * Chave da API da Anthropic, para gerar fichas com IA. Fica num arquivo próprio, que não entra no backup em JSON
 * nem no backup automático do Android: só neste aparelho.
 */
class Secrets(context: Context) {
    private val sp = context.getSharedPreferences("fc_secret", Context.MODE_PRIVATE)
    private val _apiKey = MutableStateFlow(sp.getString(KEY, null)?.takeIf { it.isNotBlank() })
    val apiKey: StateFlow<String?> = _apiKey.asStateFlow()

    fun setApiKey(key: String?) {
        val clean = key?.trim()?.takeIf { it.isNotEmpty() }
        sp.edit().apply { if (clean == null) remove(KEY) else putString(KEY, clean) }.apply()
        _apiKey.value = clean
    }

    private companion object {
        const val KEY = "anthropic_api_key"
    }
}

/** Leitura e escrita de arquivos escolhidos pelo usuário (seletor de arquivos do Android). */
class Files(private val context: Context) {
    suspend fun readText(uri: Uri): String = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw IllegalStateException("Não consegui abrir o arquivo.")
    }

    suspend fun readBytes(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Não consegui abrir o arquivo.")
    }

    suspend fun writeText(uri: Uri, text: String) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            ?: throw IllegalStateException("Não consegui salvar o arquivo.")
    }

    fun open(uri: Uri): java.io.InputStream =
        context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Não consegui abrir o arquivo.")

    /** Abre o arquivo para gravar do zero. */
    fun openWrite(uri: Uri): java.io.OutputStream =
        context.contentResolver.openOutputStream(uri, "wt") ?: throw IllegalStateException("Não consegui salvar o arquivo.")

    /** Os primeiros [n] bytes do arquivo (menos, se ele for menor). */
    fun head(uri: Uri, n: Int): ByteArray = open(uri).use { input ->
        val buf = ByteArray(n)
        var got = 0
        while (got < n) {
            val r = input.read(buf, got, n - got)
            if (r < 0) break
            got += r
        }
        buf.copyOf(got)
    }

    fun displayName(uri: Uri): String =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "arquivo"

    /** Tamanho do banco de dados no aparelho (com o diário de escrita). */
    fun databaseBytes(): Long {
        val main = context.getDatabasePath(AppDatabase.NAME)
        return listOf(main, java.io.File(main.path + "-wal"), java.io.File(main.path + "-shm")).sumOf { if (it.exists()) it.length() else 0L }
    }
}

/**
 * Backup completo em arquivo. Sem imagens nas fichas, é o JSON de sempre (abre também no app web); com imagens, um
 * `.zip` com o JSON e as imagens.
 */
class Backups(private val app: FlashcardsApp) {
    /** Alguma ficha tem imagem guardada? Então o backup vai em `.zip`. */
    suspend fun needsZip(): Boolean = withContext(Dispatchers.IO) { app.repo.usedMedia().any { app.media.file(it) != null } }

    suspend fun save(uri: Uri, zip: Boolean) {
        val backup = app.repo.exportBackup()
        val json = app.repo.encodeBackup(backup)
        if (!zip) return app.files.writeText(uri, json)
        withContext(Dispatchers.IO) {
            val media = backup.mediaRefs().sorted().mapNotNull { app.media.file(it) }
            app.files.openWrite(uri).use { BackupArchive.write(it, json, media) }
        }
    }

    /** Lê o backup (JSON ou `.zip`), guarda as imagens dele e substitui os dados atuais. */
    suspend fun restore(uri: Uri) = withContext(Dispatchers.IO) {
        val head = app.files.head(uri, 4)
        if (!BackupArchive.isZip(head)) return@withContext app.repo.importBackup(app.repo.decodeBackup(app.files.readText(uri)))
        val backup = app.repo.decodeBackup(app.files.open(uri).use { BackupArchive.readJson(it) })
        app.files.open(uri).use { input -> BackupArchive.forEachMedia(input) { name, bytes -> app.media.write(name, bytes) } }
        app.repo.importBackup(backup)
    }
}

/** Texto de um deck para importar: um `.txt` do Anki ou um `.zip` com o `.txt` e as imagens (que ficam guardadas). */
suspend fun FlashcardsApp.readDeckText(uri: Uri): String = withContext(Dispatchers.IO) {
    if (!BackupArchive.isZip(files.head(uri, 4))) return@withContext files.readText(uri)
    files.open(uri).use { input -> io.github.lhpalma.flashcards.data.DeckArchive.read(input) { bytes -> media.add(bytes) } }
}

/** Grava o deck exportado: o `.txt` ou, com [zip], um `.zip` com ele e as imagens que ele cita. */
suspend fun FlashcardsApp.writeDeck(uri: Uri, txtName: String, text: String, zip: Boolean) = withContext(Dispatchers.IO) {
    if (!zip) return@withContext files.writeText(uri, text)
    val refs = Regex("""<img\b[^>]*\bsrc="([^"]+)"""").findAll(text).map { it.groupValues[1] }.toSortedSet()
    files.openWrite(uri).use { io.github.lhpalma.flashcards.data.DeckArchive.write(it, txtName, text, refs.mapNotNull { r -> media.file(r) }) }
}

/** Hora atual, emitida a cada [periodMs]. Serve para refazer contagens que dependem do relógio. */
fun clock(periodMs: Long): Flow<Long> = flow {
    while (true) {
        emit(System.currentTimeMillis())
        delay(periodMs)
    }
}
