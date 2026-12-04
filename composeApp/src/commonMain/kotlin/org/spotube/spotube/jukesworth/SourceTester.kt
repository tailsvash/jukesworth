/*
 * Jukesworth additions (personal fork of Spotube by Kingkor Roy Tirtho and Spotube Contributors).
 * Licensed under the GNU AGPL v3 or later, like the rest of the app. Made with AI help.
 */
package org.spotube.spotube.jukesworth

import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.spotube.plugin_interfaces.plugin_apis.audio.StreamProtocol
import org.spotube.spotube.core.network.HttpClientFactory
import kotlin.time.Clock

/** What the little status light shows for a track. */
enum class TesterState { Idle, Checking, Verified, Backup, YtDlp, Failed }

data class TesterEntry(val time: String, val track: String, val message: String, val ok: Boolean) {
    override fun toString() = "$time [${if (ok) "OK" else "FAIL"}] $track :: $message"
}

/**
 * Jukesworth's source tester. Before a stream is handed to the player it is opened the same way
 * the player will open it and a real chunk of audio is read. A broken stream doesn't make the
 * player skip the song: the next match (and then the other engine) is tried instead.
 */
object SourceTester : KoinComponent {
    private val httpClientFactory: HttpClientFactory by inject()

    private val _states = MutableStateFlow<Map<String, TesterState>>(emptyMap())
    /** Tester state per track id. */
    val states: StateFlow<Map<String, TesterState>> = _states.asStateFlow()

    private val _entries = MutableStateFlow<List<TesterEntry>>(emptyList())
    val entries: StateFlow<List<TesterEntry>> = _entries.asStateFlow()

    private val _notice = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Last problem message per track id (shown in the status light's tooltip). */
    val notices: StateFlow<Map<String, String>> = _notice.asStateFlow()

    val logFilePath: String? get() = Jukes.platform?.let { "${it.stateDir}/source_tester.log" }

    fun setState(trackId: String, state: TesterState) {
        _states.value = (_states.value + (trackId to state)).let {
            // keep the map small
            if (it.size > 500) it.entries.drop(it.size - 500).associate { e -> e.key to e.value } else it
        }
    }

    fun log(trackId: String?, track: String, message: String, ok: Boolean = false) {
        val e = TesterEntry(Clock.System.now().toString(), track, message, ok)
        _entries.value = (listOf(e) + _entries.value).take(300)
        if (!ok && trackId != null) _notice.value = _notice.value + (trackId to message)
        val p = logFilePath ?: return
        runCatching { Jukes.platform?.appendText(p, "$e\n") }
    }

    fun clearLog() {
        _entries.value = emptyList()
        val p = logFilePath ?: return
        runCatching { Jukes.platform?.writeText(p, "") }
    }

    fun readLogFile(): String = runCatching {
        logFilePath?.let { Jukes.platform?.readText(it) }
    }.getOrNull().orEmpty()

    /**
     * Opens [url] like the player does (open-ended Range request) and reads [minBytes] of it.
     * Returns null when the stream is good, otherwise a short reason.
     */
    suspend fun verify(url: String, protocol: StreamProtocol, minBytes: Int = 262_144): String? {
        if (url.isBlank()) return "no stream URL"
        return try {
            withTimeout(25_000) {
                httpClientFactory.default.prepareGet(url) {
                    header(HttpHeaders.Range, "bytes=0-")
                    header(HttpHeaders.UserAgent, "VLC/3.0.21 LibVLC/3.0.21")
                }.execute { response ->
                    val code = response.status.value
                    if (code >= 400) return@execute "HTTP $code from stream"
                    // Manifests (DASH/HLS) are small text files: a good status is enough.
                    if (protocol != StreamProtocol.PROGRESSIVE) return@execute null
                    val total = response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L
                    val need = if (total in 1 until minBytes) total.toInt() else minBytes
                    val channel = response.bodyAsChannel()
                    val buffer = ByteArray(16_384)
                    var got = 0
                    while (got < need) {
                        val n = channel.readAvailable(buffer, 0, buffer.size)
                        if (n < 0) break
                        got += n
                    }
                    if (got < need) "stream ended early ($got bytes)" else null
                }
            }
        } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
            "stream check timed out"
        } catch (t: kotlin.coroutines.cancellation.CancellationException) {
            throw t
        } catch (t: Throwable) {
            "stream check failed: ${t.message?.lineSequence()?.firstOrNull() ?: t::class.simpleName}"
        }
    }
}
