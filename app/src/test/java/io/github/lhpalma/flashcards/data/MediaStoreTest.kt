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
}
