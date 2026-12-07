package io.github.lhpalma.flashcards.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import io.github.lhpalma.flashcards.core.CardState
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaStoreTest {
    private lateinit var store: MediaStore

    @Before fun setUp() {
        val dir = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "media-test-${System.nanoTime()}")
        store = MediaStore(dir)
    }

    private fun image(w: Int, h: Int, format: Bitmap.CompressFormat, color: Int = Color.RED): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return ByteArrayOutputStream().also { b.compress(format, 90, it) }.toByteArray()
    }

    @Test fun shrinksBigPhotosAndKeepsTheFormat() {
        val photo = store.add(image(3200, 1000, Bitmap.CompressFormat.JPEG))!!
        assertTrue(photo, photo.endsWith(".jpg"))
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(store.file(photo)!!.path, it) }
        assertEquals(MediaStore.MAX_SIDE, size.outWidth)
        assertEquals(500, size.outHeight)

        // Captura de tela em PNG continua PNG (letras finas borram no JPEG), e pequena continua do mesmo tamanho.
        val shot = store.add(image(300, 200, Bitmap.CompressFormat.PNG))!!
        assertTrue(shot, shot.endsWith(".png"))
        assertEquals(300, MediaStore.decode(store.file(shot)!!, 2000)!!.width)
    }

    @Test fun sameImageIsStoredOnce() {
        val bytes = image(100, 100, Bitmap.CompressFormat.PNG, Color.BLUE)
        val a = store.add(bytes)
        assertEquals(a, store.add(bytes))
        assertEquals(1, store.all().size)
    }

    @Test fun rejectsWhatIsNotAnImage() {
        assertNull(store.add("isto não é imagem".toByteArray()))
        assertFalse(store.write("../fora.png", byteArrayOf(1, 2, 3)))
        assertNull(store.file("../fora.png"))
    }

    @Test fun cleanupDeletesOnlyOldUnusedImages() {
        val used = store.add(image(10, 10, Bitmap.CompressFormat.PNG, Color.RED))!!
        val old = store.add(image(10, 10, Bitmap.CompressFormat.PNG, Color.GREEN))!!
        val fresh = store.add(image(10, 10, Bitmap.CompressFormat.PNG, Color.BLUE))!!
        val now = System.currentTimeMillis()
        store.file(used)!!.setLastModified(now - 3 * 86_400_000L)
        store.file(old)!!.setLastModified(now - 3 * 86_400_000L)
        // A recém-inserida no editor ainda não está em ficha nenhuma, mas não pode sumir.
        assertEquals(1, store.cleanup(setOf(used), now))
        assertNotNull(store.file(used))
        assertNull(store.file(old))
        assertNotNull(store.file(fresh))
    }

    @Test fun backupZipRoundTrip() {
        val a = store.add(image(20, 10, Bitmap.CompressFormat.PNG, Color.RED))!!
        val b = store.add(image(20, 10, Bitmap.CompressFormat.JPEG, Color.GREEN))!!
        val json = """{"version":2,"exportedAt":1,"decks":[],"cards":[]}"""
        val zip = ByteArrayOutputStream().also { BackupArchive.write(it, json, listOf(store.file(a)!!, store.file(b)!!)) }.toByteArray()
        assertTrue(BackupArchive.isZip(zip.copyOf(4)))
        assertFalse(BackupArchive.isZip(json.toByteArray()))
        assertEquals(json, BackupArchive.readJson(zip.inputStream()))

        val restored = MediaStore(File(store.dir.parentFile, store.dir.name + "-restaurado"))
        BackupArchive.forEachMedia(zip.inputStream()) { name, bytes -> restored.write(name, bytes) }
        assertEquals(setOf(a, b), restored.all().map { it.name }.toSet())
        assertTrue(store.file(a)!!.readBytes().contentEquals(restored.file(a)!!.readBytes()))
    }

    @Test fun zipIgnoresPathsOutsideTheMediaFolder() {
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                for (name in listOf("backup.json", "media/../fora.png", "outra/x.png", "media/ok.png")) {
                    z.putNextEntry(ZipEntry(name)); z.write(byteArrayOf(1)); z.closeEntry()
                }
            }
        }.toByteArray()
        val names = mutableListOf<String>()
        BackupArchive.forEachMedia(zip.inputStream()) { name, _ -> names += name }
        assertEquals(listOf("ok.png"), names)
    }

    @Test fun zipWithoutJsonIsInvalid() {
        val zip = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { z -> z.putNextEntry(ZipEntry("media/a.png")); z.closeEntry() } }.toByteArray()
        assertTrue(runCatching { BackupArchive.readJson(zip.inputStream()) }.exceptionOrNull() is InvalidBackupException)
    }

    @Test fun backupListsTheImagesOfCardsAndNotes() {
        fun card(front: String, back: String) = Card(deckId = 1, front = front, back = back, createdAt = 0, state = CardState.NEW, ease = 2.5, interval = 0, reps = 0, lapses = 0, due = 0)
        val backup = Backup(
            version = 2, exportedAt = 0, decks = emptyList(),
            cards = listOf(card("![a](a.png)", "sem"), card("x", "![](b.jpg)")),
            notes = listOf(Note(deckId = 1, type = io.github.lhpalma.flashcards.core.NoteType.CLOZE, front = "{{c1::![c](c.png)}}", createdAt = 0, explanation = "![a](a.png)")),
        )
        assertEquals(setOf("a.png", "b.jpg", "c.png"), backup.mediaRefs())
    }

    @Test fun deckZipRoundTrip() {
        val k4 = store.add(image(30, 20, Bitmap.CompressFormat.PNG, Color.RED))!!
        val txt = io.github.lhpalma.flashcards.core.toAnki(
            "Grafos", listOf(io.github.lhpalma.flashcards.core.ParsedCard("Quantas arestas?\n![K4]($k4)", "6", emptyList())),
        )
        val zip = ByteArrayOutputStream().also { DeckArchive.write(it, "grafos.txt", txt, listOf(store.file(k4)!!)) }.toByteArray()
        val other = MediaStore(File(store.dir.parentFile, store.dir.name + "-outro"))
        val back = io.github.lhpalma.flashcards.core.parseAnki(DeckArchive.read(zip.inputStream()) { other.add(it) })
        assertEquals("Quantas arestas?\n![K4]($k4)", back.cards.single().front)
        assertNotNull(other.file(k4))
    }

    @Test fun handMadeDeckZipWithFoldersAndOtherNames() {
        val photo = image(40, 40, Bitmap.CompressFormat.JPEG, Color.GREEN)
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("meu deck/fichas.txt"))
                z.write("#html:true\nQue cor?<br><img src=\"Foto Verde.jpg\">\tverde\n".toByteArray())
                z.putNextEntry(ZipEntry("meu deck/imagens/Foto Verde.jpg")); z.write(photo)
                z.putNextEntry(ZipEntry("__MACOSX/meu deck/._Foto Verde.jpg")); z.write(byteArrayOf(0, 0))
                z.putNextEntry(ZipEntry("meu deck/quebrada.png")); z.write("não é imagem".toByteArray())
                z.closeEntry()
            }
        }.toByteArray()
        val card = io.github.lhpalma.flashcards.core.parseAnki(DeckArchive.read(zip.inputStream()) { store.add(it) }).cards.single()
        val name = io.github.lhpalma.flashcards.core.imageRefs(card.front).single()
        assertTrue(name, name.endsWith(".jpg"))
        assertNotNull(store.file(name))
        assertEquals(1, store.all().size)
    }

    @Test fun editRotatesAndCropsACopy() {
        // 400×200: metade esquerda vermelha, direita azul.
        val b = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        for (x in 200 until 400) for (y in 0 until 200) b.setPixel(x, y, Color.BLUE)
        val name = store.add(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())!!
        // Girar 90° no horário: fica 200×400, com o azul embaixo. Recortar a metade de baixo: 200×200 azul.
        val edited = store.edit(name, 1, io.github.lhpalma.flashcards.core.Crop(0f, 0.5f, 1f, 1f))!!
        assertTrue(edited, edited.endsWith(".png"))
        assertTrue(store.file(name) != null) // a original fica
        val out = BitmapFactory.decodeFile(store.file(edited)!!.path)
        assertEquals(200, out.width)
        assertEquals(200, out.height)
        assertEquals(Color.BLUE, out.getPixel(100, 100))
        assertNull(store.edit("nao-existe.png", 0, io.github.lhpalma.flashcards.core.Crop()))
        // Foto continua JPEG.
        val photo = store.add(image(300, 300, Bitmap.CompressFormat.JPEG))!!
        assertTrue(store.edit(photo, 3, io.github.lhpalma.flashcards.core.Crop(0f, 0f, 0.5f, 0.5f))!!.endsWith(".jpg"))
    }
}
