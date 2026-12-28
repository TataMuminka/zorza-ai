package pl.tatamuminka.zorza.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopGuardTest {

    @Test
    fun normalProseIsNotFlagged() {
        val text = "Pierwsze zdanie odpowiedzi. Drugie zdanie z inną treścią i liczbami 123. " +
            "Trzecie zdanie zamyka akapit. Lista: - jeden, - dwa, - trzy. Koniec odpowiedzi."
        assertFalse(LoopGuard.checkTail(text))
        assertFalse(LoopGuard.checkTail(""))
        assertFalse(LoopGuard.checkTail("krótko"))
    }

    @Test
    fun repeatedSentenceIsFlagged() {
        val sentence = "Wydaje mi się, że to jest poprawna odpowiedź. "
        assertTrue(LoopGuard.checkTail("Wstęp. " + sentence.repeat(5)))
    }

    @Test
    fun repeatedWordAndParagraphAreFlagged() {
        assertTrue(LoopGuard.checkTail("Początek. " + "nie ".repeat(12)))
        val paragraph = "Model powtarza cały akapit w kółko z tymi samymi słowami i przykładami. "
        assertTrue(LoopGuard.checkTail(paragraph.repeat(4)))
        assertTrue(LoopGuard.checkTail("x".repeat(60)))
        assertTrue(LoopGuard.checkTail("(powtarzam ten sam wiersz)\n".repeat(6)))
    }

    @Test
    fun markdownListWithRepeatedPrefixIsNotFlagged() {
        val list = (1..20).joinToString("\n") { "- Punkt numer $it z opisem" }
        assertFalse(LoopGuard.checkTail(list))
    }

    @Test
    fun combineTailUsesOnlyTheEnd() {
        val raw = "a".repeat(5000)
        val tail = LoopGuard.combineTail(raw, "b".repeat(10))
        assertTrue(tail.length <= 1610)
        assertTrue(tail.endsWith("bbbbbbbbbb"))
    }
}
