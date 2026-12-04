/*
 * Jukesworth additions (personal fork of Spotube by Kingkor Roy Tirtho and Spotube Contributors).
 * Licensed under the GNU AGPL v3 or later, like the rest of the app. Made with AI help.
 */
package org.spotube.spotube.jukesworth

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Desktop (JVM) side of Jukesworth: plain files, Skia image decoding and yt-dlp as a child process. */
class JvmJukesPlatform(dataDir: String) : JukesPlatform {
    private val isWindows = System.getProperty("os.name").lowercase().contains("win")

    override val stateDir: String = File(dataDir, "jukesworth").apply { mkdirs() }.absolutePath

    override fun readText(path: String): String? = File(path).takeIf { it.isFile }?.readText()
    override fun writeText(path: String, text: String) {
        File(path).apply { parentFile?.mkdirs() }.writeText(text)
    }
    override fun appendText(path: String, text: String) {
        File(path).apply { parentFile?.mkdirs() }.appendText(text)
    }
    override fun isDirectory(path: String) = File(path).isDirectory
    override fun exists(path: String) = File(path).exists()

    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
    override fun listImages(dir: String): List<String> =
        File(dir).listFiles().orEmpty()
            .filter { it.isFile && it.extension.lowercase() in imageExtensions }
            .sortedBy { it.name.lowercase() }
            .map { it.absolutePath }

    override fun loadImage(path: String, maxSide: Int): ImageBitmap? {
        val image = Image.makeFromEncoded(File(path).readBytes())
        val longest = maxOf(image.width, image.height)
        if (longest <= maxSide) return image.toComposeImageBitmap()
        val scale = maxSide.toFloat() / longest
        val w = (image.width * scale).toInt().coerceAtLeast(1)
        val h = (image.height * scale).toInt().coerceAtLeast(1)
        val surface = Surface.makeRasterN32Premul(w, h)
        surface.canvas.drawImageRect(image, Rect.makeWH(w.toFloat(), h.toFloat()))
        return surface.makeImageSnapshot().toComposeImageBitmap()
    }

    override val ytDlpPath: String? by lazy { findYtDlp() }

    private fun findYtDlp(): String? {
        val name = if (isWindows) "yt-dlp.exe" else "yt-dlp"
        val home = System.getProperty("user.home").orEmpty()
        val appDir = System.getProperty("jpackage.app-path")?.let { File(it).parentFile }
        val dirs = buildList {
            // Bundled next to the app (the Windows zip ships yt-dlp.exe there)
            appDir?.let { add(it); it.parentFile?.let(::add) }
            System.getProperty("compose.application.resources.dir")?.let { add(File(it)) }
            System.getenv("PATH").orEmpty().split(File.pathSeparatorChar).filter { it.isNotBlank() }.forEach { add(File(it)) }
            if (isWindows) {
                System.getenv("LOCALAPPDATA")?.let { add(File(it, "Microsoft\\WinGet\\Links")) }
                add(File(home, "scoop\\shims"))
            } else {
                add(File(home, ".local/bin")); add(File("/usr/local/bin")); add(File("/usr/bin")); add(File("/opt/homebrew/bin"))
            }
        }
        return dirs.map { File(it, name) }.firstOrNull { it.isFile && it.canExecute() }?.absolutePath
    }

    override suspend fun run(args: List<String>, timeoutMs: Long): ProcessOutput? = withContext(Dispatchers.IO) {
        val process = runCatching { ProcessBuilder(args).redirectErrorStream(false).start() }.getOrNull()
            ?: return@withContext null
        process.outputStream.close()
        var out = ""
        var err = ""
        val tOut = thread(isDaemon = true) { out = process.inputStream.bufferedReader().readText() }
        val tErr = thread(isDaemon = true) { err = process.errorStream.bufferedReader().readText() }
        if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
            process.destroyForcibly()
            return@withContext null
        }
        tOut.join(5_000); tErr.join(5_000)
        ProcessOutput(process.exitValue(), out, err)
    }
}
