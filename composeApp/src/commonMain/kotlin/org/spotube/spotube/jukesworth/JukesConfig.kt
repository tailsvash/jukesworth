/*
 * Jukesworth additions (personal fork of Spotube by Kingkor Roy Tirtho and Spotube Contributors).
 * Licensed under the GNU AGPL v3 or later, like the rest of the app. Made with AI help.
 */
package org.spotube.spotube.jukesworth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class JukesConfig(
    /** Custom picture background on/off. */
    val backgroundEnabled: Boolean = false,
    /** An image file or a folder of images. */
    val backgroundPath: String? = null,
    /** 0 = picture fully visible, 1 = app fully opaque. */
    val dim: Float = 0.55f,
    val blur: Float = 6f,
    /** Folder only: switch to the next picture every N minutes (0 = off). */
    val cycleMinutes: Int = 0,
    val shuffle: Boolean = true,
    /** Check each stream before playing and fall back to the next match when it's broken. */
    val sourceTester: Boolean = true,
    /** Desktop: resolve YouTube audio through yt-dlp first (the built-in extractor is the backup). */
    val preferYtDlp: Boolean = true,
)

object JukesConfigStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private val _config = MutableStateFlow(JukesConfig())
    val config: StateFlow<JukesConfig> = _config.asStateFlow()
    private var loaded = false

    private val path: String? get() = Jukes.platform?.let { "${it.stateDir}/jukesworth.json" }

    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val p = path ?: return
        val text = runCatching { Jukes.platform?.readText(p) }.getOrNull() ?: return
        runCatching { json.decodeFromString<JukesConfig>(text) }.onSuccess { _config.value = it }
    }

    val current: JukesConfig get() { ensureLoaded(); return _config.value }

    fun update(transform: JukesConfig.() -> JukesConfig) {
        ensureLoaded()
        val next = _config.value.transform()
        _config.value = next
        val p = path ?: return
        runCatching { Jukes.platform?.writeText(p, json.encodeToString(JukesConfig.serializer(), next)) }
    }
}
