package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * The sky's sound effects: a constellation being drawn, and one dissolving.
 *
 * Plain SoundPool rather than the SDK's spatial audio: a figure is only drawn once the user looks
 * at it, so the sound already comes from where they face, and short one-shots are what SoundPool
 * is for. The sounds decode in the background as this is created; a play before then is silent.
 */
internal class SkySounds(context: Context) : AutoCloseable {
    private val pool = effectsPool(MAX_STREAMS)

    // Every file in a folder is one tuning of the same sound; each play picks one.
    private val revealSounds = Variants(pool.loadFolder(context, REVEAL_DIR))
    private val dissolveSounds = Variants(pool.loadFolder(context, DISSOLVE_DIR))
    private val hemisphereSound = pool.loadAsset(context, HEMISPHERE_ASSET)

    fun reveal() = play(revealSounds.next(), REVEAL_VOLUME)

    fun dissolve() = play(dissolveSounds.next(), DISSOLVE_VOLUME)

    fun hemisphereChange() = play(hemisphereSound, HEMISPHERE_VOLUME)

    /** At [volume], the level it was mixed at, scaled by the user's effects volume (Settings). */
    private fun play(sound: Int?, volume: Float) {
        val v = volume * AudioSettings.effectsGain
        if (sound != null) pool.play(sound, v, v, 1, 0, 1f)
    }

    override fun close() = pool.release()
}

/** One of [sounds] at random, never the same one twice in a row. */
internal class Variants(private val sounds: List<Int>) {
    private var last: Int? = null

    fun next(): Int? = sounds.filter { it != last }.ifEmpty { sounds }.randomOrNull().also { last = it }
}

/** The sky's sounds, for as long as the calling composition lives. */
@Composable
internal fun rememberSkySounds(): SkySounds {
    val context = LocalContext.current
    val sounds = remember { SkySounds(context) }
    DisposableEffect(sounds) { onDispose { sounds.close() } }
    return sounds
}

/** A SoundPool for the app's short one-shots, logging any sound that fails to decode. */
internal fun effectsPool(maxStreams: Int): SoundPool =
    SoundPool.Builder()
        .setMaxStreams(maxStreams)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
        .apply {
            setOnLoadCompleteListener { _, id, status ->
                if (status != 0) Log.e(TAG, "sound $id failed to decode (status $status)")
            }
        }

internal fun SoundPool.loadFolder(context: Context, dir: String): List<Int> =
    (context.assets.list(dir) ?: emptyArray()).sorted().mapNotNull { loadAsset(context, "$dir/$it") }

internal fun SoundPool.loadAsset(context: Context, path: String): Int? =
    try {
        context.assets.openFd(path).use { load(it, 1) }
    } catch (e: Exception) {
        Log.e(TAG, "could not load $path", e)
        null
    }

/** The reveal chime tuned to notes of E minor, the music's home key (see BackgroundMusic). */
private const val REVEAL_DIR = "audio/reveal"

/** The dissolve's breath as recorded and tuned down, softer and longer the lower it goes. */
private const val DISSOLVE_DIR = "audio/dissolve"

/** A slow airy swell, peaking about 2 s in: the middle of the sky's turn to the other pole. */
private const val HEMISPHERE_ASSET = "audio/HemisphereChange.mp3"

/** Levels over the music: the dissolve is recorded about 12 dB softer than the reveal. */
private const val REVEAL_VOLUME = 0.5f
private const val DISSOLVE_VOLUME = 1f
private const val HEMISPHERE_VOLUME = 1f

/** A quick run of picks can overlap a dissolve with the next reveal, and with the last ones' long tails. */
private const val MAX_STREAMS = 6
private const val TAG = "SkySounds"
