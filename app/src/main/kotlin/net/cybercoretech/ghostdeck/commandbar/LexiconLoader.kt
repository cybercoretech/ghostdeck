package net.cybercoretech.ghostdeck.commandbar

import android.content.Context
import android.util.Log
import net.cybercoretech.ghostdeck.model.GhostdeckJson
import net.cybercoretech.ghostdeck.model.Lexicon

/** Reads the bundled `assets/lexicon/en.json`; a broken asset means no lexicon, never a crash. */
object LexiconLoader {
    fun load(context: Context): Lexicon = try {
        context.assets.open("lexicon/en.json").bufferedReader().use { GhostdeckJson.decodeFromString(Lexicon.serializer(), it.readText()) }
    } catch (e: Exception) {
        Log.w("Ghostdeck", "lexicon unreadable", e)
        Lexicon()
    }
}
