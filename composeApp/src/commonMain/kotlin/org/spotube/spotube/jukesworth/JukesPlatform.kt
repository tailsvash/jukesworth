/*
 * Jukesworth additions (personal fork of Spotube by Kingkor Roy Tirtho and Spotube Contributors).
 * Licensed under the GNU AGPL v3 or later, like the rest of the app. Made with AI help.
 */
package org.spotube.spotube.jukesworth

import androidx.compose.ui.graphics.ImageBitmap

data class ProcessOutput(val exitCode: Int, val stdout: String, val stderr: String)

/**
 * The few platform things Jukesworth needs (files, images, running yt-dlp). The desktop app
 * installs a real implementation at startup; on other platforms it stays null and every
 * Jukesworth feature quietly switches itself off.
 */
interface JukesPlatform {
    /** Folder for Jukesworth's own settings and the source tester log. */
    val stateDir: String
    fun readText(path: String): String?
    fun writeText(path: String, text: String)
    fun appendText(path: String, text: String)
    fun isDirectory(path: String): Boolean
    fun exists(path: String): Boolean
    /** Image files directly inside [dir], sorted by name. */
    fun listImages(dir: String): List<String>
    /** Decodes an image file, scaled down so its longest side is at most [maxSide] pixels. */
    fun loadImage(path: String, maxSide: Int): ImageBitmap?
    /** Full path of the yt-dlp program, or null when it isn't installed. */
    val ytDlpPath: String?
    /** Runs a program and returns its output, or null if it couldn't be started or timed out. */
    suspend fun run(args: List<String>, timeoutMs: Long): ProcessOutput?
}

object Jukes {
    var platform: JukesPlatform? = null
}
