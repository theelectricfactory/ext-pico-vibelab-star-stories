package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The ambient music: one loop for the whole experience, fading in as the app opens and each time it
 * comes back to the foreground, paused while it is in the background, released with the Stage.
 * Its level follows the user's music volume (Settings), live.
 *
 * The loop is an Ogg Vorbis file cut to loop seamlessly: MediaPlayer loops Ogg without a gap, where
 * an MP3's encoder padding would put a short silence at every turn.
 */
@Composable
internal fun BackgroundMusic() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        val player = withContext(Dispatchers.IO) { openLoop(context) } ?: return@LaunchedEffect
        try {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                player.setVolume(0f, 0f)
                player.start()
                try {
                    fadeIn(player)
                    // Then follows the music slider for as long as it plays.
                    snapshotFlow { AudioSettings.music }.collect {
                        val v = MUSIC_VOLUME * AudioSettings.musicGain
                        player.setVolume(v, v)
                    }
                } finally {
                    player.pause()
                }
            }
        } finally {
            player.release()
        }
    }
}

private fun openLoop(context: Context): MediaPlayer? =
    try {
        context.assets.openFd(MUSIC_ASSET).use { fd ->
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                isLooping = true
                prepare()
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "could not open $MUSIC_ASSET", e)
        null
    }

/** Squared ramp, so the rise sounds even to the ear rather than front-loaded. */
private suspend fun fadeIn(player: MediaPlayer) {
    val start = System.nanoTime()
    while (true) {
        val u = ((System.nanoTime() - start) / 1e9f / MUSIC_FADE_IN_SECONDS).coerceAtMost(1f)
        val v = MUSIC_VOLUME * AudioSettings.musicGain * u * u
        player.setVolume(v, v)
        if (u >= 1f) return
        delay(FADE_STEP_MILLIS)
    }
}

private const val MUSIC_ASSET = "audio/background_loop.ogg"

/** The music's level once faded in: a bed under the experience, not in front of it. */
private const val MUSIC_VOLUME = 0.3f
private const val MUSIC_FADE_IN_SECONDS = 4f
private const val FADE_STEP_MILLIS = 20L
private const val TAG = "BackgroundMusic"
