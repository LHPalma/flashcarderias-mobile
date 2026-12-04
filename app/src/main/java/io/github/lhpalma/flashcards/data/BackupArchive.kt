package io.github.lhpalma.flashcards.data

import io.github.lhpalma.flashcards.core.imageRefs
import io.github.lhpalma.flashcards.core.isMediaName
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup com imagens: um `.zip` com o mesmo JSON de sempre ([JSON_NAME]) e a pasta [MEDIA_DIR]. Sem imagens, o backup
 * continua sendo só o JSON, que o app web também abre.
 */
object BackupArchive {
    const val JSON_NAME = "backup.json"
    const val MEDIA_DIR = "media/"

    /** Limite por arquivo dentro do zip, contra arquivos malformados que "explodem" ao descompactar. */
    private const val MAX_ENTRY = 64L * 1024 * 1024

    /** Os primeiros bytes são de um zip? */
    fun isZip(head: ByteArray): Boolean =
        head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() && head[2] == 3.toByte() && head[3] == 4.toByte()

    fun write(out: OutputStream, json: String, media: List<File>) {
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_NAME))
            zip.write(json.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for (f in media.distinctBy { it.name }) {
                // As imagens já estão comprimidas: guardar sem compressão é mais rápido e quase não muda o tamanho.
                val bytes = f.readBytes()
                val entry = ZipEntry(MEDIA_DIR + f.name).apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    compressedSize = bytes.size.toLong()
                    crc = java.util.zip.CRC32().apply { update(bytes) }.value
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    /** O JSON de dentro do zip. Erro se não houver. */
    fun readJson(input: InputStream): String {
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (!e.isDirectory && e.name == JSON_NAME) return String(readLimited(zip), Charsets.UTF_8)
            }
        }
        throw InvalidBackupException()
    }

    /** Cada imagem de dentro do zip. Só nomes simples de imagem, sem caminho: o resto é ignorado. */
    fun forEachMedia(input: InputStream, f: (name: String, bytes: ByteArray) -> Unit) {
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name.removePrefix(MEDIA_DIR)
                if (!e.isDirectory && e.name.startsWith(MEDIA_DIR) && isMediaName(name)) f(name, readLimited(zip))
            }
        }
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_ENTRY) throw InvalidBackupException()
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

/** Imagens usadas pelas fichas e notas do backup. */
fun Backup.mediaRefs(): Set<String> =
    (cards.flatMap { listOf(it.front, it.back, it.explanation) } + notes.flatMap { listOf(it.front, it.back, it.explanation) })
        .flatMapTo(mutableSetOf()) { imageRefs(it) }
