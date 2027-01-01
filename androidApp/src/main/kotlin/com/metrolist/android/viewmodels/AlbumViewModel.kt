package com.metrolist.android.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metrolist.shared.api.YouTubeRepository
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.state.AlbumLikeState
import com.metrolist.shared.state.AlbumLikeToggleAlreadyInProgressException
import com.metrolist.shared.state.GlobalYouTubeRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.metrolist.shared.viewmodels.AlbumViewModel as SharedAlbumViewModel

class AlbumViewModel(
    val albumId: String? = null,
    private val database: MusicDatabase,
    repository: YouTubeRepository = GlobalYouTubeRepository.instance,
) : ViewModel() {
    val shared = SharedAlbumViewModel(albumId, viewModelScope, repository)
    private val _isFavorite = MutableStateFlow(false)
    val isFavorite = _isFavorite.asStateFlow()
    private var favoriteJob: Job? = null

    init {
        albumId?.let(::refreshFavorite)
    }

    fun loadAlbum(albumId: String) {
        shared.loadAlbum(albumId)
        refreshFavorite(albumId)
    }

    fun toggleFavorite(
        album: AlbumItem,
        songs: List<SongItem>,
    ) {
        if (savingFavorite) return
        savingFavorite = true
        val cursor =
            shared.albumPage.value
                ?.takeIf { it.album.id == album.id }
                ?.playlistPage
                ?.takeIf { it.hasMore }
        AlbumLikeState.toggleAlbumLike(album, songs) { result ->
            savingFavorite = false
            result
                .onSuccess { liked ->
                    if (shared.selectedAlbumId.value == album.id) _isFavorite.value = liked

                }.onFailure {
                    if (it !is AlbumLikeToggleAlreadyInProgressException) _favoriteFailed.value = true
                }
        }
    }

    private var savingFavorite = false
    private val _favoriteFailed = MutableStateFlow(false)
    val favoriteFailed = _favoriteFailed.asStateFlow()

    fun consumeFavoriteFailure() {
        _favoriteFailed.value = false
    }

    private fun refreshFavorite(albumId: String) {
        favoriteJob?.cancel()
        favoriteJob =
            viewModelScope.launch(Dispatchers.IO) {
                database.dao().album(albumId).collect { album ->
                    _isFavorite.value = album?.album?.bookmarkedAt != null
                }
            }
    }
}

