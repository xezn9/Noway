package com.music.noidea.data.online

import android.util.Log
import com.music.noidea.domain.model.OnlineSearchType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * DEBUG-ONLY smoke test for the online fetch layer. It shows nothing on screen: it only
 * writes to Logcat so you can confirm fetching works before any UI exists.
 *
 * In Logcat, filter by the tag "OnlineFetchCheck".
 * It is started from ReviveApplication only when BuildConfig.DEBUG is true. Delete this file
 * (and the one call in ReviveApplication) once you build the real screens.
 */
object OnlineFetchCheck {
    private const val TAG = "OnlineFetchCheck"

    fun run(scope: CoroutineScope, repository: OnlineMusicRepository) {
        scope.launch {
            repository.search("Imagine Dragons", OnlineSearchType.SONGS)
                .onSuccess { page ->
                    val songs = page.songs
                    Log.d(TAG, "search OK: ${songs.size} songs, more pages = ${page.continuation != null}")
                    songs.take(5).forEach { Log.d(TAG, "  - ${it.title} | ${it.artistNames} | ${it.videoId}") }

                    val first = songs.firstOrNull() ?: return@onSuccess
                    repository.getStream(first.videoId)
                        .onSuccess { Log.d(TAG, "stream OK: ${it.mimeType}, ${it.bitrate / 1000} kbps, url length=${it.url.length}") }
                        .onFailure { Log.e(TAG, "stream FAILED: ${it.message}") }
                }
                .onFailure { Log.e(TAG, "search FAILED: ${it.message}", it) }

            repository.home()
                .onSuccess { home -> Log.d(TAG, "home OK: ${home.sections.size} sections") }
                .onFailure { Log.e(TAG, "home FAILED: ${it.message}") }
        }
    }
}
