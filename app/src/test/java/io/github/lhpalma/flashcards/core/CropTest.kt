package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CropTest {
    private fun near(expected: Crop, actual: Crop) {
        for ((e, a) in listOf(expected.left to actual.left, expected.top to actual.top, expected.right to actual.right, expected.bottom to actual.bottom)) {
            assertEquals("$expected != $actual", e, a, 1e-5f)
        }
    }

    @Test fun cornersResizeAndStayInsideTheImage() {
        val c = Crop()
        near(Crop(0.2f, 0.1f, 1f, 1f), c.drag(CropHandle.TOP_LEFT, 0.2f, 0.1f))
        near(Crop(0f, 0f, 0.5f, 0.75f), c.drag(CropHandle.BOTTOM_RIGHT, -0.5f, -0.25f))
        // Não passa da borda nem fica menor que o mínimo.
        near(Crop(0f, 0f, 1f, 1f), c.drag(CropHandle.TOP_RIGHT, 0.3f, -0.3f))
        near(Crop(0.92f, 0f, 1f, 1f), c.drag(CropHandle.BOTTOM_LEFT, 2f, 0f))
    }

    @Test fun movingKeepsTheSize() {
        val c = Crop(0.2f, 0.2f, 0.6f, 0.5f)
        near(Crop(0.3f, 0.1f, 0.7f, 0.4f), c.drag(CropHandle.MOVE, 0.1f, -0.1f))
        near(Crop(0.6f, 0f, 1f, 0.3f), c.drag(CropHandle.MOVE, 0.9f, -0.9f))
    }

    @Test fun findsWhatIsUnderTheFinger() {
        val c = Crop(0.2f, 0.2f, 0.8f, 0.8f)
        assertEquals(CropHandle.TOP_LEFT, c.handleAt(0.21f, 0.18f, 0.05f, 0.05f))
        assertEquals(CropHandle.BOTTOM_RIGHT, c.handleAt(0.83f, 0.8f, 0.05f, 0.05f))
        assertEquals(CropHandle.MOVE, c.handleAt(0.5f, 0.5f, 0.05f, 0.05f))
        assertNull(c.handleAt(0.05f, 0.5f, 0.05f, 0.05f))
    }

    @Test fun rotatingFollowsTheImage() {
        // Recorte no canto de cima à esquerda: depois de girar 90° no horário, fica no canto de cima à direita.
        val c = Crop(0f, 0f, 0.5f, 0.25f)
        near(Crop(0.75f, 0f, 1f, 0.5f), c.rotated())
        near(c, c.rotated().rotated().rotated().rotated())
        assertTrue(Crop().rotated().isFull)
    }

    @Test fun pixels() {
        assertArrayEquals(intArrayOf(100, 50, 200, 100), Crop(0.25f, 0.25f, 0.75f, 0.75f).pixels(400, 200))
        assertArrayEquals(intArrayOf(0, 0, 400, 200), Crop().pixels(400, 200))
        assertFalse(Crop(0f, 0f, 1f, 0.9f).isFull)
    }
}
