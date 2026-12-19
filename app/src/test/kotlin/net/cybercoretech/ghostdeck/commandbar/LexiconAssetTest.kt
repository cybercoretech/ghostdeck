package net.cybercoretech.ghostdeck.commandbar

import java.io.File
import net.cybercoretech.ghostdeck.model.GhostdeckJson
import net.cybercoretech.ghostdeck.model.Lexicon
import org.junit.Assert.assertTrue
import org.junit.Test

class LexiconAssetTest {
    @Test fun everyCapabilityIsProbedAndThereAreEnoughWords() {
        val lexicon = GhostdeckJson.decodeFromString(Lexicon.serializer(), File("src/main/assets/lexicon/en.json").readText())
        val unknown = lexicon.entries.map { it.capability }.toSet() - CapabilityProbe.CAPABILITIES
        assertTrue("not probed: $unknown", unknown.isEmpty())
        val words = lexicon.entries.flatMap { it.words }
        assertTrue("only ${words.size} words", words.size >= 250)
        assertTrue(words.filter { it.isBlank() || it != it.lowercase() }.toString(), words.all { it.isNotBlank() && it == it.lowercase() })
    }
}
