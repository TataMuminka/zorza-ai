package pl.tatamuminka.zorza.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.Deflater

class AttachmentsTest {

    @Test
    fun kindDetectionByExtensionAndMime() {
        assertEquals("pdf", Attachments.kindFor("raport.PDF", null))
        assertEquals("pdf", Attachments.kindFor("dokument", "application/pdf"))
        assertEquals("text", Attachments.kindFor("notatki.md", null))
        assertEquals("text", Attachments.kindFor("dane.json", "application/json"))
        assertEquals("text", Attachments.kindFor("plik", "text/plain"))
        assertEquals("image", Attachments.kindFor("zdjecie.png", "image/png"))
        assertEquals("image", Attachments.kindFor("foto.JPG", null))
        assertNull(Attachments.kindFor("wektor.svg", "image/svg+xml"))
        assertNull(Attachments.kindFor("film.mp4", "video/mp4"))
    }

    @Test
    fun pdfExtractorReadsUncompressedContent() {
        val content = "BT /F1 12 Tf (Hello) Tj T* (World) Tj ET"
        val pdf = "%PDF-1.4\n1 0 obj\n<< /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n%%EOF"
        val text = PdfTextExtractor.extract(pdf.toByteArray(StandardCharsets.ISO_8859_1))
        assertEquals("Hello\nWorld", text)
    }

    @Test
    fun pdfExtractorReadsFlateContentAndTjArray() {
        val content = "BT /F1 12 Tf [(Pol) -20 (ska)] TJ T* [(Tekst \\(w\\) nawiasach)] TJ ET"
        val compressed = deflate(content.toByteArray(StandardCharsets.ISO_8859_1))
        val out = ByteArrayOutputStream()
        out.write("%PDF-1.5\n".toByteArray())
        out.write("2 0 obj\n<< /Filter /FlateDecode /Length ${compressed.size} >>\nstream\n".toByteArray())
        out.write(compressed)
        out.write("\nendstream\nendobj\n".toByteArray())
        val text = PdfTextExtractor.extract(out.toByteArray())
        assertTrue(text.contains("Polska"))
        assertTrue(text.contains("Tekst (w) nawiasach"))
    }

    @Test
    fun pdfExtractorSkipsImages() {
        val image = "3 0 obj\n<< /Subtype /Image /Filter /DCTDecode >>\nstream\nbinarydata\nendstream\nendobj\n"
        val content = "BT (Widoczny) Tj ET"
        val pdf = "%PDF-1.4\n" + image + "4 0 obj\n<< /Length ${content.length} >>\nstream\n$content\nendstream\nendobj"
        val text = PdfTextExtractor.extract(pdf.toByteArray(StandardCharsets.ISO_8859_1))
        assertEquals("Widoczny", text)
    }

    @Test
    fun promptBlockMarksDataAndTruncates() {
        val long = "x".repeat(Attachments.PROMPT_CHARS_PER_ATTACHMENT + 500)
        val attachments = listOf(
            Attachment("1", "a.txt", kind = "text", text = long),
            Attachment("2", "b.pdf", kind = "pdf", text = "y".repeat(10_000)),
            Attachment("3", "c.txt", kind = "text", text = "z".repeat(10_000)),
        )
        val block = Attachments.buildPromptBlock(attachments)
        assertTrue(block.contains("DANE"))
        assertTrue(block.contains("=== Plik: a.txt (plik tekstowy) ==="))
        assertTrue(block.contains("=== Plik: b.pdf (PDF) ==="))
        assertTrue(block.contains("[treść skrócona"))
        val mixed = attachments + Attachment("4", "obraz.jpg", kind = "image", path = "/tmp/a.img")
        assertTrue(!Attachments.buildPromptBlock(mixed).contains("obraz.jpg"))
        val content = Attachments.combineUserContent("Pytanie", attachments)
        assertTrue(content.startsWith("Pytanie"))
        assertTrue(content.contains("a.txt"))
        assertEquals("Bez załączników", Attachments.combineUserContent("Bez załączników", emptyList()))
        val totalText = Attachments.buildPromptBlock(attachments).length
        assertTrue(totalText < Attachments.PROMPT_TOTAL_CHARS + 800)
    }

    @Test
    fun encodeDecodeRoundTripKeepsOnlyValidKinds() {
        val list = listOf(
            Attachment("1", "a.txt", kind = "text", text = "abc"),
            Attachment("2", "b.bin", kind = "binary", text = "nope"),
        )
        val decoded = Attachments.decode(Attachments.encode(list))
        assertEquals(1, decoded.size)
        assertEquals("a.txt", decoded[0].name)
        assertNull(Attachments.encode(emptyList()))
        assertTrue(Attachments.decode(null).isEmpty())
    }

    private fun deflate(data: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }
}
