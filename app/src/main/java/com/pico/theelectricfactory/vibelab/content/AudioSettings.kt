package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue

/**
 * The user's volumes, from Settings: the music, and the sound effects (the panels' taps, the sky's
 * reveal, dissolve and hemisphere swell, and the guide's voice). Saved, and applied at once, also
 * to what is playing: the music and the guide's loop follow a slider as it moves.
 *
 * Each is a slider position, 0..1, full by default; full plays every sound at the level it was
 * mixed at (MUSIC_VOLUME, TAP_VOLUME, …). The players multiply that level by the gain
 * ([musicGain], [effectsGain]), which follows the position squared, so that the slider's travel
 * sounds even to the ear: half way is about 12 dB down, not 6.
 *
 * The positions are Compose state for the panel; the gains are plain volatile floats, for players
 * outside Compose (SoundPool, the ECS system that drives the guide).
 */
internal object AudioSettings {
    var music by mutableFloatStateOf(1f)
        private set
    var effects by mutableFloatStateOf(1f)
        private set

    @Volatile
    var musicGain = 1f
        private set

    @Volatile
    var effectsGain = 1f
        private set

    /** Reads the saved volumes. Call once, before any sound: the Application does. */
    fun load(context: Context) {
        val prefs = prefs(context)
        changeMusic(prefs.getFloat(MUSIC_KEY, 1f))
        changeEffects(prefs.getFloat(EFFECTS_KEY, 1f))
    }

    fun changeMusic(position: Float) {
        music = position.coerceIn(0f, 1f)
        musicGain = gainOf(music)
    }

    fun changeEffects(position: Float) {
        effects = position.coerceIn(0f, 1f)
        effectsGain = gainOf(effects)
    }

    /** Saves both volumes: once a slider is let go, not on every step of its drag. */
    fun save(context: Context) {
        prefs(context).edit().putFloat(MUSIC_KEY, music).putFloat(EFFECTS_KEY, effects).apply()
    }

    private fun gainOf(position: Float) = position * position

    // The same file as the language (i18n/AppLanguage.kt): the app's one settings file.
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private const val MUSIC_KEY = "music_volume"
    private const val EFFECTS_KEY = "effects_volume"
}
