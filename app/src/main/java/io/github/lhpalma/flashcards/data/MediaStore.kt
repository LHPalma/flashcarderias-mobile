package io.github.lhpalma.flashcards.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import io.github.lhpalma.flashcards.core.Crop
import io.github.lhpalma.flashcards.core.isMediaName
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Pasta das imagens das fichas, dentro do app. Cada imagem entra comprimida e com o nome tirado do próprio conteúdo
 * (a mesma imagem duas vezes vira um arquivo só); a ficha guarda só o nome.
 */
class MediaStore(val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "media"))

    /** O arquivo da imagem, ou nulo se o nome for inválido ou o arquivo não existir. */
    fun file(name: String): File? = if (isMediaName(name)) File(dir, name).takeIf { it.isFile } else null

    /**
     * Guarda a imagem [bytes] (JPEG, PNG, WebP...) e devolve o nome do arquivo. Gira conforme a orientação da câmera,
     * reduz o lado maior para até [maxSide] px e comprime: JPEG para fotos, PNG para capturas, desenhos e transparência.
     * Nulo se não for uma imagem.
     */
    fun add(bytes: ByteArray, maxSide: Int = MAX_SIDE): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val bitmap = scaled(rotated(decoded, orientation(bytes)), maxSide)
        // Capturas de tela e desenhos (PNG, GIF) continuam em PNG: no JPEG, letras e linhas finas borram.
        val png = bitmap.hasAlpha() || bounds.outMimeType == "image/png" || bounds.outMimeType == "image/gif"
        val out = ByteArrayOutputStream()
        bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, if (png) 100 else JPEG_QUALITY, out)
        return put(out.toByteArray(), if (png) "png" else "jpg")
    }

    /**
     * Guarda uma cópia da imagem [name] girada [quarterTurns] vezes 90° no sentido horário e recortada em [crop] (que
     * já é na imagem girada). Devolve o nome da cópia; a original fica, e some na limpeza se nenhuma ficha a usar.
     * Mantém o formato (PNG continua PNG). Nulo se a imagem não existir.
     */
    fun edit(name: String, quarterTurns: Int, crop: Crop): String? {
        val f = file(name) ?: return null
        val original = BitmapFactory.decodeFile(f.path) ?: return null
        val turns = Math.floorMod(quarterTurns, 4)
        val turned = if (turns == 0) original else
            Bitmap.createBitmap(original, 0, 0, original.width, original.height, Matrix().apply { postRotate(90f * turns) }, true)
        val (x, y, w, h) = crop.pixels(turned.width, turned.height).toList()
        val cut = if (crop.isFull) turned else Bitmap.createBitmap(turned, x, y, w, h)
        val png = name.endsWith(".png", ignoreCase = true) || name.endsWith(".gif", ignoreCase = true) || cut.hasAlpha()
        val out = ByteArrayOutputStream()
        cut.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, if (png) 100 else JPEG_QUALITY, out)
        return put(out.toByteArray(), if (png) "png" else "jpg")
    }

    /** Guarda os bytes como estão, com o nome tirado do conteúdo. */
    private fun put(bytes: ByteArray, ext: String): String {
        val name = sha(bytes).take(20) + "." + ext
        write(name, bytes)
        return name
    }

    /** Grava um arquivo com nome já conhecido (vindo de um backup). Ignora nomes inválidos. */
    fun write(name: String, bytes: ByteArray): Boolean {
        if (!isMediaName(name)) return false
        dir.mkdirs()
        val target = File(dir, name)
        if (target.isFile && target.length() == bytes.size.toLong()) return true
        val tmp = File(dir, "$name.tmp")
        tmp.writeBytes(bytes)
        return tmp.renameTo(target)
    }

    /** Todas as imagens guardadas. */
    fun all(): List<File> = dir.listFiles { f -> f.isFile && isMediaName(f.name) }?.toList().orEmpty()

    /**
     * Apaga as imagens que nenhuma ficha usa. Só as mais velhas que [graceMs]: uma imagem recém-inserida no editor
     * ainda não está salva em ficha nenhuma. Devolve quantas apagou.
     */
    fun cleanup(used: Set<String>, now: Long = System.currentTimeMillis(), graceMs: Long = DAY_MS): Int {
        var n = 0
        for (f in all()) if (f.name !in used && now - f.lastModified() > graceMs && f.delete()) n++
        dir.listFiles { f -> f.name.endsWith(".tmp") }?.forEach { it.delete() }
        return n
    }

    companion object {
        const val MAX_SIDE = 1600
        private const val JPEG_QUALITY = 85
        private const val DAY_MS = 24L * 60 * 60 * 1000

        private fun sha(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        private fun orientation(bytes: ByteArray): Int =
            runCatching { ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
                .getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        private fun rotated(b: Bitmap, orientation: Int): Bitmap {
            val m = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
                else -> return b
            }
            return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        }

        private fun scaled(b: Bitmap, maxSide: Int): Bitmap {
            val side = maxOf(b.width, b.height)
            if (side <= maxSide) return b
            val f = maxSide.toFloat() / side
            return Bitmap.createScaledBitmap(b, maxOf(1, (b.width * f).toInt()), maxOf(1, (b.height * f).toInt()), true)
        }

        /** Lê a imagem já reduzida para caber em [reqSide] px no lado maior (para mostrar sem gastar memória). */
        fun decode(file: File, reqSide: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= reqSide) sample *= 2
            return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
}
