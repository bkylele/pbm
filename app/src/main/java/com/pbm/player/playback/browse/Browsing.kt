package com.pbm.player.playback.browse

import android.content.Context
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.FavoritesStore
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.SharedLibrary

/** Keeps the [BrowseTree] of the current library and favorites. */
internal class Browsing(private val context: Context, val library: SharedLibrary, val favorites: FavoritesStore) {
    private class Built(val library: MusicLibrary, val favorites: FavoriteSongs, val tree: BrowseTree)

    @Volatile private var latest: Built? = null

    suspend fun tree(): BrowseTree {
        val library = library.current()
        val favorites = favorites.current()
        latest?.takeIf { it.library === library && it.favorites === favorites }?.let { return it.tree }
        return BrowseTree(context, library, favorites).also { latest = Built(library, favorites, it) }
    }
}
