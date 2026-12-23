package io.github.hazymorning.amsel.playback

internal object Catalogless : Catalog {
    override suspend fun recent(limit: Int) = emptyList<BrowseNode>()

    override suspend fun inProgress(limit: Int) = emptyList<BrowseNode>()

    override suspend fun holds(tab: String) = false

    override suspend fun library(tab: String, offset: Int, limit: Int) = emptyList<BrowseNode>()

    override suspend fun children(parentUri: String, offset: Int, limit: Int) = emptyList<BrowseNode>()

    override suspend fun search(query: String, focus: String?): String? = null
}
