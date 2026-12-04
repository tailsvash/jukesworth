/*
 * Jukesworth additions (personal fork of Spotube by Kingkor Roy Tirtho and Spotube Contributors).
 * Licensed under the GNU AGPL v3 or later, like the rest of the app. Made with AI help.
 */
package org.spotube.spotube.jukesworth

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioSource
import org.spotube.plugin_interfaces.plugin_apis.audio.AudioStream
import org.spotube.plugin_interfaces.plugin_apis.audio.StreamProtocol
import org.spotube.plugin_interfaces.plugin_apis.metadata.common.Thumbnail
import org.spotube.plugin_interfaces.plugin_apis.metadata.track.MetadataTrack
import kotlin.math.abs
import kotlin.math.max

/** Thin wrapper around the yt-dlp program (desktop only). */
object YtDlp {
    private val json = Json { ignoreUnknownKeys = true }

    val path: String? get() = Jukes.platform?.ytDlpPath
    val available: Boolean get() = path != null

    private suspend fun run(args: List<String>, timeoutMs: Long): ProcessOutput {
        val exe = path ?: error("yt-dlp is not installed")
        val out = Jukes.platform?.run(listOf(exe) + args, timeoutMs)
            ?: error("yt-dlp didn't start or timed out after ${timeoutMs / 1000}s")
        if (out.exitCode != 0) {
            val reason = out.stderr.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() } ?: "exit ${out.exitCode}"
            error("yt-dlp: $reason")
        }
        return out
    }

    private fun JsonObject.str(key: String) = this[key]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
    private fun JsonObject.num(key: String) = this[key]?.let { runCatching { it.jsonPrimitive.doubleOrNull }.getOrNull() }

    private fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 }.toSet()

    /** Searches YouTube for [track] and returns the best matches, best first. */
    suspend fun search(track: MetadataTrack, count: Int = 5): List<AudioSource.Basic> {
        val artist = track.artists.firstOrNull()?.name.orEmpty()
        val query = listOf(artist, track.title).filter { it.isNotBlank() }.joinToString(" - ")
        val out = run(
            listOf("ytsearch$count:$query", "--dump-json", "--flat-playlist", "--no-warnings", "--ignore-config"),
            45_000)
        val wantWords = words("$artist ${track.title}")
        val wantSecs = track.durationMs / 1000.0
        return out.stdout.lineSequence().filter { it.isNotBlank() }.mapNotNull { line ->
            val j = runCatching { json.parseToJsonElement(line).jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = j.str("id") ?: return@mapNotNull null
            val title = j.str("title").orEmpty()
            val channel = j.str("channel") ?: j.str("uploader") ?: ""
            val secs = j.num("duration") ?: 0.0
            val have = words("$title $channel")
            val wordScore = if (wantWords.isEmpty()) 0.5 else wantWords.count { it in have }.toDouble() / wantWords.size
            val durScore = if (wantSecs <= 0 || secs <= 0) 0.5 else max(0.0, 1.0 - abs(secs - wantSecs) / max(20.0, wantSecs * 0.25))
            AudioSource.Basic(
                id = id,
                title = title,
                artist = channel,
                album = null,
                thumbnails = listOf(Thumbnail("https://i.ytimg.com/vi/$id/hqdefault.jpg", 480, 360)),
                externalUri = "https://www.youtube.com/watch?v=$id",
                confidence = (0.6 * wordScore + 0.4 * durScore).toFloat().coerceIn(0f, 1f))
        }.toList().sortedByDescending { it.confidence }
    }

    /** Asks yt-dlp for the audio-only streams of a YouTube video. */
    suspend fun resolve(source: AudioSource.Basic): AudioSource.Streamed {
        val out = run(
            listOf("-J", "--no-playlist", "--no-warnings", "--ignore-config", "https://www.youtube.com/watch?v=${source.id}"),
            60_000)
        val j = json.parseToJsonElement(out.stdout).jsonObject
        val formats = (j["formats"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val streams = formats.mapNotNull { f ->
            val url = f.str("url") ?: return@mapNotNull null
            val acodec = f.str("acodec") ?: return@mapNotNull null
            val vcodec = f.str("vcodec") ?: "none"
            if (acodec == "none" || vcodec != "none") return@mapNotNull null
            val proto = f.str("protocol").orEmpty()
            if (!proto.startsWith("http")) return@mapNotNull null // skip m3u8/dash fragments
            val ext = f.str("ext").orEmpty()
            AudioStream.Lossy(
                url = url,
                codec = if (acodec.startsWith("mp4a")) "aac" else acodec.substringBefore('.'),
                container = if (ext == "m4a") "mp4" else ext,
                protocol = StreamProtocol.PROGRESSIVE,
                bitrate = ((f.num("abr") ?: f.num("tbr") ?: 128.0) * 1000).toInt())
        }
        if (streams.isEmpty()) error("yt-dlp found no audio-only streams for ${source.id}")
        return AudioSource.Streamed(
            id = source.id,
            title = j.str("title") ?: source.title,
            artist = j.str("channel") ?: j.str("uploader") ?: source.artist,
            album = null,
            thumbnails = source.thumbnails,
            externalUri = "https://www.youtube.com/watch?v=${source.id}",
            confidence = source.confidence,
            streams = streams)
    }
}
