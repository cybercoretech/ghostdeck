package net.cybercoretech.ghostdeck.search

/** Ranks the active deck's boosted apps higher (parent §7.1 `searchBoost`), with a Why this? line naming the deck. */
class DeckBoostScorer : ResultScorer {
    override fun factor(result: SearchResult, ctx: SearchContext): Reason? {
        val key = result.app?.key ?: return null
        if (result.kind != ResultKind.APP || key !in ctx.boosted) return null
        return Reason("deck", "Boosted in ${ctx.activeDeckName} deck", BOOST)
    }

    private companion object {
        const val BOOST = 1.5
    }
}
