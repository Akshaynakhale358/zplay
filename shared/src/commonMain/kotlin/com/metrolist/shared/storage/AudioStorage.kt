package com.metrolist.shared.storage

import com.metrolist.shared.db.entities.CachedAudioEntity
import com.metrolist.shared.db.entities.KIND_CACHE
import io.ktor.http.URLProtocol
import io.ktor.http.Url

internal fun isIosPlayableAudioMimeType(mimeType: String?): Boolean =
    mimeType?.substringBefore(';')?.lowercase()?.let {
        it in setOf("audio/mp4", "audio/aac", "audio/x-m4a", "audio/mpeg", "audio/mp3", "audio/wav", "audio/x-wav")
    } == true

internal fun isTrustedPlaybackAudioUrl(value: String): Boolean {
    val url = runCatching { Url(value) }.getOrNull() ?: return false
    return url.protocol == URLProtocol.HTTPS && url.port == 443 && url.user == null && url.password == null &&
        (
            url.host == "googlevideo.com" || url.host.endsWith(".googlevideo.com") ||
                url.host == "youtube.com" || url.host.endsWith(".youtube.com")
        ) &&
        url.encodedPath == "/videoplayback"
    }

internal const val MINIMUM_PLAYBACK_AUDIO_BYTES = 1_024L
internal fun isAvailableCachedAudio(entry: CachedAudioEntity): Boolean = entry.kind == KIND_CACHE

