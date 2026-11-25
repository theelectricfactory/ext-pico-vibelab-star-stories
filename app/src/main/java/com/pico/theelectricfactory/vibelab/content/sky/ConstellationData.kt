package com.pico.theelectricfactory.vibelab.content.sky

import android.content.Context
import java.text.Normalizer
import org.json.JSONArray
import org.json.JSONObject

/** One vertex of a stick figure: a star's position (degrees, J2000) and its visual magnitude. */
internal data class StarPoint(val raDeg: Double, val decDeg: Double, val magnitude: Double)

/**
 * One of the 88 IAU constellations: its stick figure as polylines, and its centre (see [centerOf]).
 *
 * [id] is the IAU abbreviation ("Ori"), the key that ties the figure to its texts.
 */
internal data class Constellation(
    val id: String,
    val name: String,
    val lines: List<List<StarPoint>>,
) {
    val center: Pair<Double, Double> by lazy {
        centerOf(lines.flatten().map { it.raDeg to it.decDeg })
    }

    /** Each star once, even where several lines meet at it. */
    val stars: List<StarPoint> by lazy { lines.flatten().distinctBy { it.raDeg to it.decDeg } }

    fun isListedIn(hemisphere: Hemisphere) = isListedIn(center.second, hemisphere)
}

/** One notable star (or group) in a constellation's detail panel; [tint] names its colour. */
internal data class KeyStar(val name: String, val note: String, val tint: String)

/** The words that go with a constellation, keyed by its IAU [id]. */
internal data class ConstellationInfo(
    val id: String,
    val epithet: String,
    val story: String,
    val funFact: String,
    val keyStars: List<KeyStar>,
)

/** Hand-written texts, one entry per constellation id. */
internal const val CONSTELLATION_INFO_ASSET = "sky/constellation_info.json"

internal fun loadConstellationInfo(context: Context): Map<String, ConstellationInfo> =
    parseConstellationInfo(context.assets.open(CONSTELLATION_INFO_ASSET).bufferedReader().use { it.readText() })

internal fun parseConstellationInfo(json: String): Map<String, ConstellationInfo> {
    val array = JSONArray(json)
    return List(array.length()) { i ->
            val item = array.getJSONObject(i)
            val stars = item.getJSONArray("keyStars")
            ConstellationInfo(
                id = item.getString("id"),
                epithet = item.getString("epithet"),
                story = item.getString("story"),
                funFact = item.getString("funFact"),
                keyStars =
                    List(stars.length()) { s ->
                        val star = stars.getJSONObject(s)
                        KeyStar(star.getString("name"), star.getString("note"), star.getString("tint"))
                    },
            )
        }
        .associateBy { it.id }
}

/**
 * A constellation's words in another language than the English of [ConstellationInfo]: its name
 * too, which the English takes from the figures' file. Keyed by the IAU [id].
 */
internal data class ConstellationText(
    val id: String,
    val name: String,
    val epithet: String,
    val story: String,
    val funFact: String,
    val keyStars: List<KeyStarText>,
)

/** A key star's name and note in another language, in the English file's order. */
internal data class KeyStarText(val name: String, val note: String)

/** The Chinese texts: same entries, same key-star order as [CONSTELLATION_INFO_ASSET]. */
internal const val CHINESE_TEXTS_ASSET = "sky/zh/constellation_info.json"

internal fun loadConstellationTexts(context: Context, asset: String): Map<String, ConstellationText> =
    parseConstellationTexts(context.assets.open(asset).bufferedReader().use { it.readText() })

internal fun parseConstellationTexts(json: String): Map<String, ConstellationText> {
    val array = JSONArray(json)
    return List(array.length()) { i ->
            val item = array.getJSONObject(i)
            val stars = item.getJSONArray("keyStars")
            ConstellationText(
                id = item.getString("id"),
                name = item.getString("name"),
                epithet = item.getString("epithet"),
                story = item.getString("story"),
                funFact = item.getString("funFact"),
                keyStars = List(stars.length()) { s -> stars.getJSONObject(s).let { KeyStarText(it.getString("name"), it.getString("note")) } },
            )
        }
        .associateBy { it.id }
}

/**
 * This info in [text]'s words, or as it is without one. Only the words change: each key star keeps
 * its tint, and its place in the list, which the sky's flares follow by the English name
 * (KeyStarFlares, key_stars.json). A key star [text] has no words for stays in English.
 */
internal fun ConstellationInfo.translatedBy(text: ConstellationText?): ConstellationInfo {
    if (text == null) return this
    return copy(
        epithet = text.epithet,
        story = text.story,
        funFact = text.funFact,
        keyStars = keyStars.mapIndexed { i, star -> text.keyStars.getOrNull(i)?.let { star.copy(name = it.name, note = it.note) } ?: star },
    )
}

/**
 * What a key star's spot on the sky is: a star on the figure ([Star]) or off it ([Loose]), a
 * cluster, nebula or galaxy ([Deep]), or a name sharing another's spot ([Merged], e.g. Procyon B).
 */
internal enum class KeyStarKind { Star, Loose, Deep, Merged }

/** Where one of a constellation's key stars ([KeyStar], by [name]) lies: degrees, J2000. */
internal data class KeyStarSpot(val name: String, val raDeg: Double, val decDeg: Double, val kind: KeyStarKind)

/** Each constellation's key stars, with their positions on the sky, in the panel's order. */
internal const val KEY_STARS_ASSET = "sky/key_stars.json"

internal fun loadKeyStarSpots(context: Context): Map<String, List<KeyStarSpot>> =
    parseKeyStarSpots(context.assets.open(KEY_STARS_ASSET).bufferedReader().use { it.readText() })

internal fun parseKeyStarSpots(json: String): Map<String, List<KeyStarSpot>> {
    val root = JSONObject(json)
    return root.keys().asSequence().associateWith { id ->
        val stars = root.getJSONArray(id)
        List(stars.length()) { i ->
            val s = stars.getJSONObject(i)
            KeyStarSpot(
                name = s.getString("name"),
                raDeg = s.getDouble("ra"),
                decDeg = s.getDouble("dec"),
                kind = KeyStarKind.entries.firstOrNull { it.name.equals(s.getString("kind"), ignoreCase = true) } ?: KeyStarKind.Loose,
            )
        }
    }
}

/**
 * The constellations matching [query], best first, from all 88 regardless of hemisphere. Ignores
 * case and accents; matches the name ("cru" → Crux), any word of it ("major" → Canis Major, Ursa
 * Major), the IAU abbreviation ("CMa") and the epithet in [infos] ("hunter" → Orion). Ties keep
 * [all]'s order (alphabetical, in the reader's language). A blank query matches nothing.
 *
 * With [translations], their names and epithets match too, in either language whichever the app is
 * in: "猎户" or "orion" both find Orion. Chinese has no spaces, so there any part of them matches.
 */
internal fun searchConstellations(
    all: List<Constellation>,
    infos: Map<String, ConstellationInfo>,
    query: String,
    translations: Map<String, ConstellationText> = emptyMap(),
): List<Constellation> {
    val q = query.foldForSearch()
    if (q.isEmpty()) return emptyList()
    fun rank(c: Constellation): Int? {
        val name = c.name.foldForSearch()
        val translated = translations[c.id]
        val otherName = translated?.name?.foldForSearch()
        return when {
            name.startsWith(q) || c.id.foldForSearch() == q || otherName?.startsWith(q) == true -> 0
            name.split(' ').any { it.startsWith(q) } -> 1
            name.contains(q) || otherName?.contains(q) == true -> 2
            infos[c.id]?.epithet?.foldForSearch()?.split(' ')?.any { it.startsWith(q) } == true -> 3
            translated?.epithet?.foldForSearch()?.contains(q) == true -> 3
            else -> null
        }
    }
    return all.mapNotNull { c -> rank(c)?.let { c to it } }.sortedBy { it.second }.map { it.first }
}

/** Lower case, no accents, single spaces: "  Óri  " → "ori". */
private fun String.foldForSearch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(DIACRITICS, "")
        .lowercase()
        .trim()
        .replace(SPACES, " ")

private val DIACRITICS = Regex("\\p{M}+")
private val SPACES = Regex("\\s+")

/** The constellations' stick figures, from d3-celestial (BSD 3-Clause). */
internal const val CONSTELLATIONS_ASSET = "sky/constellations.json"

/** Reads all 88 constellations, sorted by name. Small (≈30 KB), but still: call it off the main thread. */
internal fun loadConstellations(context: Context): List<Constellation> =
    parseConstellations(context.assets.open(CONSTELLATIONS_ASSET).bufferedReader().use { it.readText() })

internal fun parseConstellations(json: String): List<Constellation> {
    val array = JSONArray(json)
    return List(array.length()) { i ->
        val item = array.getJSONObject(i)
        val lines = item.getJSONArray("lines")
        Constellation(
            id = item.getString("id"),
            name = item.getString("name"),
            lines =
                List(lines.length()) { l ->
                    val line = lines.getJSONArray(l)
                    List(line.length()) { p ->
                        val point = line.getJSONArray(p)
                        StarPoint(point.getDouble(0), point.getDouble(1), point.getDouble(2))
                    }
                },
        )
    }
}
