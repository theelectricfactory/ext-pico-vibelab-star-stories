package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.pico.theelectricfactory.vibelab.R
import com.pico.theelectricfactory.vibelab.content.sky.GuideHint
import com.pico.theelectricfactory.vibelab.content.sky.GuideHintSignal
import com.pico.theelectricfactory.vibelab.i18n.tr

/** The attachment id of the guide star's hint, shared by the Stage's `attachments` and `initial`. */
internal const val GUIDE_HINT_PANEL_ID = "guideHint"

/**
 * The guide star's words: "Follow me" on its first flight, "Drag to rotate the sky" while it waits
 * for a constellation under the floor. What it says, when, how brightly and where are all decided
 * in the ECS (sky/GuideHints.kt); this mirrors it on every frame.
 */
@Composable
internal fun GuideHintPanel() {
    var hint by remember { mutableStateOf(GuideHint.None) }
    var lesson by remember { mutableStateOf(false) }
    val alpha = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos {
                hint = GuideHintSignal.hint
                if (GuideHintSignal.hint != GuideHint.None) lesson = GuideHintSignal.lesson
                alpha.floatValue = GuideHintSignal.alpha
            }
        }
    }
    // The panel wraps its label, so it always shows one: the last, while hidden (alpha 0).
    var shown by remember { mutableStateOf(GuideHint.FollowMe) }
    if (hint != GuideHint.None) shown = hint
    val text =
        when (shown) {
            GuideHint.DragSky -> tr(R.string.guide_drag_sky)
            else -> tr(R.string.guide_follow_me)
        }
    // The drag lesson is letters alone on the sky; by the guide, the words sit on a pill.
    if (lesson) GuideHintLetters(text) { alpha.floatValue } else GuideHintBubble(text) { alpha.floatValue }
}
