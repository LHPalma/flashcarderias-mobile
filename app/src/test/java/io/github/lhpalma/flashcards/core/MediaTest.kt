package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTest {
    @Test fun textWithoutImagesIsOneBlock() {
        val parts = listOf("só texto, com \\(x^2\\)" to false)
        assertEquals(listOf(Block.Text(parts)), blocks(parts))
        assertFalse(hasImage("![sem arquivo]()"))
    }

    @Test fun splitsTextAndImagesAndDropsTheLineBreaksAroundThem() {
        val text = "Quantas arestas?\n![grafo K4](abc123.png)\nConte com calma."
        assertEquals(
            listOf(
                Block.Text(listOf("Quantas arestas?" to false)),
                Block.Image("abc123.png", "grafo K4", marked = false),
                Block.Text(listOf("Conte com calma." to false)),
            ),
            blocks(listOf(text to false)),
        )
        assertEquals(listOf(Block.Image("a.jpg", "", false)), blocks(listOf("![](a.jpg)" to false)))
    }

    @Test fun imageInsideAHighlightIsMarked() {
        // A resposta de uma lacuna é uma imagem: ela sai destacada, e o texto mantém os seus destaques.
        val parts = listOf("O osso " to false, "maior" to true, " é:\n" to false, "![fêmur](f.jpg)" to true)
        assertEquals(
            listOf(
                Block.Text(listOf("O osso " to false, "maior" to true, " é:" to false)),
                Block.Image("f.jpg", "fêmur", marked = true),
            ),
            blocks(parts),
        )
    }

    @Test fun onlyPlainFileNamesCount() {
        for (bad in listOf("../segredo.jpg", "pasta/a.png", "/data/a.png", "a.exe", ".escondido.png", "http://x.com/a.png")) {
            assertFalse(bad, hasImage("![x]($bad)"))
            assertFalse(bad, isMediaName(bad))
        }
        assertTrue(isMediaName("3f9a_foto-1.JPEG"))
    }

    @Test fun refsLabelsAndStrip() {
        val text = "Veja ![mapa](m.webp) e ![](n.gif).\n\n\n![mapa](m.webp)"
        assertEquals(setOf("m.webp", "n.gif"), imageRefs(text))
        assertEquals("Veja [imagem: mapa] e [imagem].\n\n\n[imagem: mapa]", labelImages(text))
        assertEquals("Veja  e .", stripImages(text))
    }

    @Test fun markdownCleansTheDescription() {
        assertEquals("![grafo K4 em destaque](a.png)", imageMarkdown("a.png", "grafo [K4] em\ndestaque"))
        assertEquals(listOf(Block.Image("a.png", "grafo K4 em destaque", false)), blocks(listOf(imageMarkdown("a.png", "grafo [K4] em\ndestaque") to false)))
    }
}
