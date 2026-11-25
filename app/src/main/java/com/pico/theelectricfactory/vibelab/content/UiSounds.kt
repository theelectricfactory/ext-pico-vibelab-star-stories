package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import android.media.SoundPool
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

/**
 * The panels' tap sound, played by every tappable thing (see PanelStyle's `tappable`).
 *
 * One object for the process, like [StarStoriesSession], rather than a CompositionLocal: each
 * panel is its own ComposeView inside the Stage's SpatialView, and these taps must reach all of
 * them. The panels open it ([OpenUiSounds]) and release it when they go; a tap meanwhile is silent.
 */
internal object UiSounds {
    private var pool: SoundPool? = null
    private var taps = Variants(emptyList())

    /** One of the tap's variants at random, never the same one twice in a row. */
    fun tap() {
        val sound = taps.next() ?: return
        val volume = TAP_VOLUME * AudioSettings.effectsGain
        pool?.play(sound, volume, volume, 1, 0, 1f)
    }

    fun open(context: Context) {
        if (pool != null) return
        val p = effectsPool(MAX_STREAMS)
        pool = p
        taps = Variants(p.loadFolder(context.applicationContext, TAP_DIR))
    }

    fun close() {
        pool?.release()
        pool = null
        taps = Variants(emptyList())
    }
}

/** Keeps [UiSounds] open for as long as the calling composition lives. */
@Composable
internal fun OpenUiSounds() {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        UiSounds.open(context)
        onDispose { UiSounds.close() }
    }
}

/** Every file in the folder is one take on the tap; each tap picks one. */
private const val TAP_DIR = "audio/ui"

/** A few dB under the reveal: a tap acknowledges, it does not announce. */
private const val TAP_VOLUME = 0.5f

/** Quick taps overlap their short tails. */
private const val MAX_STREAMS = 3
