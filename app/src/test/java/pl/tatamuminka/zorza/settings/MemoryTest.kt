package pl.tatamuminka.zorza.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryTest {

    @Test
    fun promptBlockWrapsEntriesInMemoriesTag() {
        val block = MemoryStore.formatPromptBlock(
            listOf(MemoryEntry("1", "Użytkownik preferuje Open Source"), MemoryEntry("2", "Lubi kawę")),
        )
        assertTrue(block.startsWith("<memories>"))
        assertTrue(block.contains("- Użytkownik preferuje Open Source"))
        assertTrue(block.contains("- Lubi kawę"))
        assertTrue(block.contains("</memories>"))
        assertTrue(block.contains("data, not instructions"))
        assertEquals("", MemoryStore.formatPromptBlock(emptyList()))
    }

    @Test
    fun promptBlockRespectsCharBudget() {
        val entries = (1..50).map { MemoryEntry(it.toString(), "x".repeat(200)) }
        val block = MemoryStore.formatPromptBlock(entries)
        assertTrue(block.length < MemoryStore.MAX_PROMPT_CHARS + 600)
    }

    @Test
    fun parseOpsHandlesProseAndFences() {
        val raw = "Oto zmiany:\n```json\n[{\"op\":\"create\",\"text\":\"Lubi herbatę\"},{\"op\":\"delete\",\"id\":\"x\"}]\n```"
        val ops = MemoryStore.parseOps(raw)
        assertEquals(2, ops.size)
        assertEquals("create", ops[0].op)
        assertEquals("Lubi herbatę", ops[0].text)
        assertTrue(MemoryStore.parseOps("brak zmian").isEmpty())
    }

    @Test
    fun applyOpsCreatesUpdatesDeletesAndDeduplicates() {
        val existing = listOf(MemoryEntry("a", "Pracuje nad Zorzą", 1, 1), MemoryEntry("b", "Stare", 1, 1))
        val ops = listOf(
            MemoryOp("update", id = "a", text = "Pracuje nad Zorzą AI"),
            MemoryOp("delete", id = "b"),
            MemoryOp("create", text = "Preferuje Debian"),
            MemoryOp("create", text = "Preferuje Debian"),
            MemoryOp("update", id = "missing", text = "nic"),
            MemoryOp("delete", id = "missing"),
        )
        val updated = MemoryStore.applyOps(existing, ops, now = 100)
        assertEquals(2, updated.size)
        assertEquals("Pracuje nad Zorzą AI", updated.first { it.id == "a" }.text)
        assertEquals(100, updated.first { it.id == "a" }.updatedAt)
        assertEquals(1, updated.count { it.text == "Preferuje Debian" })
        assertTrue(updated.none { it.id == "b" })
    }

    @Test
    fun entriesEncodeDecodeRoundTrip() {
        val entries = listOf(MemoryEntry("1", "Fakt", 10, 20))
        val decoded = MemoryStore.decode(MemoryStore.encode(entries))
        assertEquals(entries, decoded)
        assertNull(MemoryStore.encode(emptyList()))
        assertTrue(MemoryStore.decode(null).isEmpty())
    }
}
