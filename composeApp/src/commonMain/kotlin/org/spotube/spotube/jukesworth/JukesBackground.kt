/*
 * Jukesworth additions (personal fork of Spotube by Kingkor Roy Tirtho and Spotube Contributors).
 * Licensed under the GNU AGPL v3 or later, like the rest of the app. Made with AI help.
 */
package org.spotube.spotube.jukesworth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.spotube.millennium.theme.MillenniumTheme

/** Jukesworth's custom picture background: one image, or a folder it can cycle through. */
object JukesBackground {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _image = MutableStateFlow<ImageBitmap?>(null)
    val image: StateFlow<ImageBitmap?> = _image.asStateFlow()
    private val _currentFile = MutableStateFlow<String?>(null)
    val currentFile: StateFlow<String?> = _currentFile.asStateFlow()
    private var index = -1
    private var resolvedFor: String? = null

    fun isFolder(path: String?): Boolean = path != null && Jukes.platform?.isDirectory(path) == true

    /** Picks (and decodes) the picture to show. [advance] moves to the next picture of a folder. */
    fun refresh(advance: Boolean = false) {
        val platform = Jukes.platform ?: return
        val cfg = JukesConfigStore.current
        val path = cfg.backgroundPath
        if (!cfg.backgroundEnabled || path == null) {
            _image.value = null; _currentFile.value = null; resolvedFor = null
            return
        }
        if (!advance && resolvedFor == path && _image.value != null) return
        scope.launch {
            val file = if (platform.isDirectory(path)) {
                val images = platform.listImages(path)
                if (images.isEmpty()) null else {
                    index = when {
                        cfg.shuffle && images.size > 1 -> {
                            var next: Int
                            do { next = images.indices.random() } while (next == index)
                            next
                        }
                        else -> (index + 1).mod(images.size)
                    }
                    images[index]
                }
            } else if (platform.exists(path)) path else null
            val bitmap = file?.let { runCatching { platform.loadImage(it, 2560) }.getOrNull() }
            resolvedFor = path
            _currentFile.value = file
            _image.value = bitmap
        }
    }
}

/** Draws the custom background (picture, blur and dim) under the whole app. */
@Composable
fun JukesBackgroundLayer(content: @Composable () -> Unit) {
    val cfg by JukesConfigStore.config.collectAsState()
    val image by JukesBackground.image.collectAsState()
    LaunchedEffect(Unit) {
        JukesConfigStore.ensureLoaded()
        JukesBackground.refresh()
    }
    LaunchedEffect(cfg.backgroundEnabled, cfg.backgroundPath) { JukesBackground.refresh() }
    LaunchedEffect(cfg.backgroundEnabled, cfg.backgroundPath, cfg.cycleMinutes) {
        if (cfg.backgroundEnabled && cfg.cycleMinutes > 0 && JukesBackground.isFolder(cfg.backgroundPath)) {
            while (true) {
                delay(cfg.cycleMinutes * 60_000L)
                JukesBackground.refresh(advance = true)
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        val bmp = image
        if (cfg.backgroundEnabled && bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().let { if (cfg.blur > 0.5f) it.blur(cfg.blur.dp) else it })
            Box(Modifier.fillMaxSize().background(MillenniumTheme.colors.background.copy(alpha = cfg.dim.coerceIn(0f, 1f))))
        }
        content()
    }
}

/** True while a custom background is showing, so the app's own backgrounds turn see-through. */
@Composable
fun jukesBackgroundActive(): Boolean {
    val cfg by JukesConfigStore.config.collectAsState()
    val image by JukesBackground.image.collectAsState()
    return cfg.backgroundEnabled && image != null
}
