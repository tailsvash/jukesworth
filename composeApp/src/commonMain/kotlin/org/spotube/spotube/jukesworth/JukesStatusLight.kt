/*
 * Jukesworth additions (personal fork of Spotube by Kingkor Roy Tirtho and Spotube Contributors).
 * Licensed under the GNU AGPL v3 or later, like the rest of the app. Made with AI help.
 */
package org.spotube.spotube.jukesworth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.spotube.millennium.composables.MillenniumTooltip

private val Red = Color(0xFFE53935)
private val Blue = Color(0xFF2196F3)
private val Green = Color(0xFF43A047)

/** Colour and tooltip text for the status light. */
fun statusLightOf(state: TesterState, playing: Boolean, notice: String?): Pair<Color, String> = when (state) {
    TesterState.Checking -> Blue to "Checking the stream…"
    TesterState.Failed -> Red to "Failed: ${notice ?: "no working match"}"
    TesterState.Verified -> if (playing) Green to "Stream verified" else Red to "Stopped (last stream verified)"
    TesterState.Backup -> if (playing) Green to "First match was broken: playing a backup match" else Red to "Stopped (backup match)"
    TesterState.YtDlp -> if (playing) Green to "Playing through the backup engine" else Red to "Stopped (backup engine)"
    TesterState.Idle -> if (playing) Blue to "Playing (not checked yet)" else Red to "Stopped"
}

/**
 * The small round status light next to the song in the player:
 * red = stopped or failed, blue = playing or checking, green = the source check passed.
 */
@Composable
fun JukesStatusLight(trackId: String?, playing: Boolean, modifier: Modifier = Modifier) {
    val states by SourceTester.states.collectAsState()
    val notices by SourceTester.notices.collectAsState()
    val state = trackId?.let { states[it] } ?: TesterState.Idle
    val (color, text) = statusLightOf(state, playing, trackId?.let { notices[it] })
    MillenniumTooltip("Source tester: $text") {
        Box(modifier = modifier.padding(6.dp)) {
            Box(
                Modifier
                    .size(10.dp)
                    .shadow(4.dp, CircleShape, ambientColor = color, spotColor = color)
                    .background(color, CircleShape))
        }
    }
}
