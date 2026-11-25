package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.core.ecs.Entity
import com.pico.theelectricfactory.vibelab.content.sky.Constellation
import com.pico.theelectricfactory.vibelab.content.sky.CHINESE_TEXTS_ASSET
import com.pico.theelectricfactory.vibelab.content.sky.ConstellationInfo
import com.pico.theelectricfactory.vibelab.content.sky.ConstellationText
import com.pico.theelectricfactory.vibelab.content.sky.FigureArt
import com.pico.theelectricfactory.vibelab.content.sky.Hemisphere
import com.pico.theelectricfactory.vibelab.content.sky.KeyStarSpot
import com.pico.theelectricfactory.vibelab.content.sky.loadConstellationInfo
import com.pico.theelectricfactory.vibelab.content.sky.loadConstellationTexts
import com.pico.theelectricfactory.vibelab.content.sky.loadConstellations
import com.pico.theelectricfactory.vibelab.content.sky.loadFigureArt
import com.pico.theelectricfactory.vibelab.content.sky.loadKeyStarSpots
import com.pico.theelectricfactory.vibelab.content.sky.searchConstellations
import com.pico.theelectricfactory.vibelab.content.sky.translatedBy
import com.pico.theelectricfactory.vibelab.i18n.AppLanguage
import java.text.Collator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One pick to show in the sky: [constellation], seen from [from]. [seq] makes every pick new. */
internal data class SkyPick(val constellation: Constellation, val from: Hemisphere, val seq: Int)

/**
 * The app's state, shared by the panels (welcome, list, story, facts) and
 * the sky Stage. They are separate composition roots in one process, so the state lives here, once,
 * as Compose state both can read; the panels write to it, and the sky reacts to [pick].
 *
 * Main thread only, like any Compose state.
 */
internal object StarStoriesSession {
    var constellations by mutableStateOf<List<Constellation>>(emptyList())
        private set
    /** The English texts: the canonical ones, which the sky's flares follow by key-star name. */
    var infos by mutableStateOf<Map<String, ConstellationInfo>>(emptyMap())
        private set

    /** The Chinese words for the same texts, names included; read through [nameOf] and [infoOf]. */
    var chineseTexts by mutableStateOf<Map<String, ConstellationText>>(emptyMap())
        private set

    /** All 88 in Chinese order (pinyin, as Chinese readers expect), for the list in Chinese. */
    private var chineseOrder by mutableStateOf<List<Constellation>>(emptyList())
    var figureArt by mutableStateOf<Map<String, FigureArt>>(emptyMap())
        private set

    /** Where each constellation's key stars lie on the sky, for their flares (KeyStarFlares.kt). */
    var keyStarSpots by mutableStateOf<Map<String, List<KeyStarSpot>>>(emptyMap())
        private set

    /** Whether the sky Stage is open. It opens with the app, over the room, and shows on [exploring]. */
    var skyOpen by mutableStateOf(false)

    /** Whether the sky's dome has finished fading in over the room: the welcome waits for it. */
    var backdropShown by mutableStateOf(false)

    /** Whether the user is exploring: the sky shows, and the list, story and facts, not the welcome. */
    var exploring by mutableStateOf(false)

    /** Whether the sky has finished appearing after Explore: the explorer's panels wait for it. */
    var skyShown by mutableStateOf(false)
    var hemisphere by mutableStateOf(Hemisphere.North)
        private set
    var selected by mutableStateOf<Constellation?>(null)
        private set
    var query by mutableStateOf("")

    /** Whether the explorer's panels have finished appearing: the first figure waits for them. */
    var panelsShown by mutableStateOf(false)

    /** Whether the key stars' flares show on the sky; the facts panel toggles it, for every pick. */
    var keyStarsShown by mutableStateOf(true)
        private set

    /** Bumped each time the user asks to see the selected constellation: the sky turns to it. */
    var showMeRequests by mutableStateOf(0)
        private set

    /**
     * The sky's pivot while the sky is open, so the panels can forward drags made on their empty
     * parts to it. Not Compose state: only read when a drag starts.
     */
    var skyPivot: Entity? = null

    /** The latest pick, for the sky to reveal (and to turn to, when it changes hemisphere). */
    var pick by mutableStateOf<SkyPick?>(null)
        private set

    /**
     * The list, in [language]'s alphabetical order: the hemisphere's constellations, or search
     * results from all 88 while typing (in either language).
     */
    fun listed(language: AppLanguage): List<Constellation> {
        val all = if (language == AppLanguage.Chinese && chineseOrder.isNotEmpty()) chineseOrder else constellations
        return if (query.isBlank()) all.filter { it.isListedIn(hemisphere) } else searchConstellations(all, infos, query, chineseTexts)
    }

    /** [c]'s name in [language]. */
    fun nameOf(c: Constellation, language: AppLanguage): String =
        if (language == AppLanguage.Chinese) chineseTexts[c.id]?.name ?: c.name else c.name

    /** The texts of the constellation [id] in [language]; null where none are written. */
    fun infoOf(id: String, language: AppLanguage): ConstellationInfo? {
        val info = infos[id] ?: return null
        return if (language == AppLanguage.Chinese) info.translatedBy(chineseTexts[id]) else info
    }

    /** Reads the assets once; later calls return at once. */
    suspend fun load(context: Context) {
        if (constellations.isNotEmpty()) return
        val app = context.applicationContext
        val loaded = withContext(Dispatchers.IO) { Triple(loadConstellations(app), loadConstellationInfo(app), loadFigureArt(app)) }
        val spots = withContext(Dispatchers.IO) { runCatching { loadKeyStarSpots(app) }.getOrDefault(emptyMap()) }
        // Without them the app still works, in English.
        val chinese = withContext(Dispatchers.IO) { runCatching { loadConstellationTexts(app, CHINESE_TEXTS_ASSET) }.getOrDefault(emptyMap()) }
        val collator = Collator.getInstance(AppLanguage.Chinese.locale)
        chineseOrder = loaded.first.sortedWith(compareBy(collator) { chinese[it.id]?.name ?: it.name })
        chineseTexts = chinese
        infos = loaded.second
        figureArt = loaded.third
        keyStarSpots = spots
        constellations = loaded.first
    }

    /**
     * Back to a fresh experience, as the app opens. This object lives as long as the process, and
     * the system may keep the process after the app's window is closed, so without this a new
     * launch would inherit the last one's pick (and draw it during the welcome).
     */
    fun startOver() {
        exploring = false
        backdropShown = false
        skyShown = false
        panelsShown = false
        pick = null
        selected = null
        query = ""
        hemisphere = Hemisphere.North
        keyStarsShown = true
        skyPivot = null
    }

    /** Switches to [h] and picks one of its constellations at random. */
    fun chooseHemisphere(h: Hemisphere) {
        hemisphere = h
        val choices = constellations.filter { it.isListedIn(h) }
        // Prefer the ones whose stories are written, so the first impression is a full panel.
        val pool = choices.filter { it.id in infos }.ifEmpty { choices }
        if (pool.isNotEmpty()) show(pool.random(), h)
    }

    /** Asks the sky to turn the selected constellation in front of the user. */
    fun showMe() {
        showMeRequests++
    }

    /** Shows or hides the key stars' flares on the sky. */
    fun showKeyStars(shown: Boolean) {
        keyStarsShown = shown
    }

    /** Picks [c] from the list; a search result from the other sky takes the user there. */
    fun select(c: Constellation) {
        val sky = if (c.isListedIn(hemisphere)) hemisphere else hemisphere.other()
        if (c.id != selected?.id || sky != hemisphere) {
            hemisphere = sky
            show(c, sky)
        }
    }

    private fun show(c: Constellation, from: Hemisphere) {
        selected = c
        pick = SkyPick(c, from, (pick?.seq ?: 0) + 1)
    }
}

/** The other hemisphere: where a constellation not visible from this one is found. */
internal fun Hemisphere.other() = if (this == Hemisphere.North) Hemisphere.South else Hemisphere.North
