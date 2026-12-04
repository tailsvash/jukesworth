/*
 * Jukesworth additions (personal fork of Spotube by Kingkor Roy Tirtho and Spotube Contributors).
 * Licensed under the GNU AGPL v3 or later, like the rest of the app. Made with AI help.
 */
package org.spotube.spotube.core.zipline.plugin_apis.jukesworth

import org.koin.core.component.KoinComponent
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioAPI
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioFormat
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioSource
import org.spotube.plugin_interfaces.plugin_apis.metadata.track.MetadataTrack
import org.spotube.spotube.core.di.injectLogger
import org.spotube.spotube.core.zipline.plugin_apis.newpipe_yt.RealNewPipeAudioAPI
import org.spotube.spotube.jukesworth.JukesConfigStore
import org.spotube.spotube.jukesworth.YtDlp

/**
 * Jukesworth's built-in YouTube audio source. Matches come from the built-in NewPipe search
 * (it ranks by ISRC, title and length), and yt-dlp turns the chosen video into a stream URL.
 * When yt-dlp is missing, turned off or fails, NewPipe is used for that step too, and when
 * NewPipe search fails, yt-dlp's own search is used.
 */
class RealYtDlpAudioAPI : AudioAPI, KoinComponent {
    private val logger by injectLogger<RealYtDlpAudioAPI>()
    private val newPipe = RealNewPipeAudioAPI()

    override val supportedQualities: List<AudioFormat> get() = newPipe.supportedQualities

    private val useYtDlp: Boolean get() = YtDlp.available && JukesConfigStore.current.preferYtDlp

    override suspend fun getStreamsByTrack(track: MetadataTrack): List<AudioSource> {
        val fromNewPipe = runCatching { newPipe.getStreamsByTrack(track) }
            .onFailure { logger.w(it) { "[Jukesworth] NewPipe search failed for '${track.title}'" } }
            .getOrDefault(emptyList())
        if (fromNewPipe.isNotEmpty()) {
            // Hand back plain matches so every stream goes through getStreamsOfAudioSource (yt-dlp).
            return if (useYtDlp) fromNewPipe.map { if (it is AudioSource.Streamed) it.toBasic() else it } else fromNewPipe
        }
        if (!YtDlp.available) return emptyList()
        logger.i { "[Jukesworth] using yt-dlp search for '${track.title}'" }
        return YtDlp.search(track)
    }

    override suspend fun getStreamsOfAudioSource(source: AudioSource.Basic): List<AudioSource.Streamed> {
        if (useYtDlp) {
            val viaYtDlp = runCatching { YtDlp.resolve(source) }
                .onFailure { logger.w(it) { "[Jukesworth] yt-dlp couldn't resolve ${source.id}; trying NewPipe" } }
                .getOrNull()
            if (viaYtDlp != null) return listOf(viaYtDlp)
        }
        return newPipe.getStreamsOfAudioSource(source)
    }
}
