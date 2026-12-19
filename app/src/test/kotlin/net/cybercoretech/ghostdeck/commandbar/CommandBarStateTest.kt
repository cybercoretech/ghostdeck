package net.cybercoretech.ghostdeck.commandbar

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.cybercoretech.ghostdeck.search.ResultKind
import net.cybercoretech.ghostdeck.search.SearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CommandBarStateTest {
    private fun result(title: String) = SearchResult(title, title, null, ResultKind.APP, null, null, 1.0, emptyList())

    @Test fun latestQueryWinsOverASlowerEarlierOne() = runTest(StandardTestDispatcher()) {
        val forS = CompletableDeferred<List<SearchResult>>()
        val forSi = CompletableDeferred<List<SearchResult>>()
        val state = CommandBarState({ q -> if (q == "s") forS.await() else forSi.await() }, this)
        state.onQuery("s")
        advanceUntilIdle()
        state.onQuery("si")
        advanceUntilIdle()
        forSi.complete(listOf(result("Signal")))
        forS.complete(listOf(result("Spotify"), result("Signal")))
        advanceUntilIdle()
        assertEquals(listOf("Signal"), state.results.map { it.title })
    }

    @Test fun selectionClampsAndResetsOnNewText() = runTest(StandardTestDispatcher()) {
        val state = CommandBarState({ listOf(result("A"), result("B")) }, this)
        state.onQuery("a")
        advanceUntilIdle()
        state.move(5)
        assertEquals(1, state.selected)
        state.move(-9)
        assertEquals(0, state.selected)
        state.move(1)
        state.onQuery("ab")
        assertEquals(0, state.selected)
    }

    @Test fun acceptHintAppendsTheSuffix() = runTest(StandardTestDispatcher()) {
        val state = CommandBarState({ emptyList() }, TestScope(testScheduler))
        state.onQuery("tim")
        assertEquals("er ", state.hint)
        state.acceptHint()
        assertEquals("timer ", state.query)
        assertNull(state.hint)
    }
}
