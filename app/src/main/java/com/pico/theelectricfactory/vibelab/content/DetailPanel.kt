package com.pico.theelectricfactory.vibelab.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.pico.theelectricfactory.vibelab.content.sky.Constellation
import com.pico.theelectricfactory.vibelab.content.sky.ConstellationInfo
import com.pico.theelectricfactory.vibelab.content.sky.CelestialRegion
import com.pico.theelectricfactory.vibelab.content.sky.celestialRegionOf
import com.pico.theelectricfactory.vibelab.content.sky.flattenFigure
import com.pico.theelectricfactory.vibelab.R
import com.pico.theelectricfactory.vibelab.i18n.tr

/*
 * The selected constellation's story, split over two panels: [StoryPanel] with
 * its name, figure and meaning, and [FactsPanel] with a fun fact and its key stars. Their texts
 * ([ConstellationInfo]) are written by hand and not every constellation has them yet: without
 * them the story shows the name and figure alone, and the facts panel shows nothing.
 *
 * Content only; the look comes from `PanelStyle.kt`.
 */

/**
 * Name and epithet, the figure drawn flat, and the meaning, in the reader's language ([name] and
 * [info] come translated). [onShowMe] turns the sky to bring the constellation in front of the user.
 */
@Composable
internal fun StoryPanel(
    constellation: Constellation,
    name: String,
    info: ConstellationInfo?,
    onShowMe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val art =
        remember(constellation.id) {
            flattenFigure(
                    constellation.lines.map { line -> line.map { Triple(it.raDeg, it.decDeg, it.magnitude) } },
                    constellation.center,
                )
                .map { line ->
                    line.map { (x, y, mag) ->
                        Offset(x.toFloat(), y.toFloat()) to ((5.0 - mag) / 5.0).coerceIn(0.0, 1.0).toFloat()
                    }
                }
        }
    GlassPanel(modifier = modifier, width = DETAIL_PANEL_WIDTH) {
        HeadingWithAction(
            action = { PillButton(text = tr(R.string.show_me), onClick = onShowMe) },
            eyebrow = {
                // Where the constellation is on the sky, not the hemisphere it is being seen from:
                // Orion is equatorial whichever list it was picked from.
                SectionLabel(
                    when (celestialRegionOf(constellation.center.second)) {
                        CelestialRegion.Northern -> tr(R.string.region_northern)
                        CelestialRegion.Equatorial -> tr(R.string.region_equatorial)
                        CelestialRegion.Southern -> tr(R.string.region_southern)
                    }
                )
            },
        ) {
            DisplayName(name = name, epithet = info?.epithet)
        }
        InsetBox(height = 200.dp) { ConstellationArt(lines = art) }
        if (info != null) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeading(tr(R.string.meaning))
                BodyText(info.story)
            }
        }
    }
}

/**
 * A fun fact and the key stars, with a toggle under them that shows or hides their flares on the
 * sky ([keyStarsShown]; [onKeyStarsShown] sets it).
 */
@Composable
internal fun FactsPanel(
    info: ConstellationInfo,
    keyStarsShown: Boolean,
    onKeyStarsShown: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassPanel(modifier = modifier, width = DETAIL_PANEL_WIDTH) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeading(tr(R.string.did_you_know))
            BodyText(info.funFact)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel(tr(R.string.key_stars))
            for (star in info.keyStars) {
                KeyStarRow(name = star.name, note = star.note, tint = starTintOf(star.tint))
            }
        }
        KeyStarsToggle(shown = keyStarsShown, onShow = { onKeyStarsShown(true) }, onHide = { onKeyStarsShown(false) })
    }
}
