package com.pico.theelectricfactory.vibelab.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.pico.theelectricfactory.vibelab.R
import com.pico.theelectricfactory.vibelab.content.sky.Hemisphere
import com.pico.theelectricfactory.vibelab.i18n.tr

/**
 * The first thing the user sees: the choice of sky, under the 3D title that
 * StarStoriesStage places above this panel. Tapping a card selects it; Explore
 * confirms. Stateless — the selection lives in StarStoriesStage.
 *
 * Content only; the look comes from `PanelStyle.kt`.
 */
@Composable
internal fun WelcomePanel(
    selected: Hemisphere,
    onSelect: (Hemisphere) -> Unit,
    onExplore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        GlassPanel(width = CHOOSE_SKY_PANEL_WIDTH, horizontalAlignment = Alignment.CenterHorizontally, spacing = 28.dp) {
            PanelHeader(
                title = tr(R.string.welcome_question),
                subtitle = tr(R.string.welcome_subtitle),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                SkyOptionCard(
                    glyph = painterResource(R.drawable.ic_glyph_north_sky),
                    title = tr(R.string.sky_north),
                    subtitle = tr(R.string.sky_north_examples),
                    selected = selected == Hemisphere.North,
                    onClick = { onSelect(Hemisphere.North) },
                )
                SkyOptionCard(
                    glyph = painterResource(R.drawable.ic_glyph_south_sky),
                    title = tr(R.string.sky_south),
                    subtitle = tr(R.string.sky_south_examples),
                    selected = selected == Hemisphere.South,
                    onClick = { onSelect(Hemisphere.South) },
                )
            }
            ChromeButton(text = tr(R.string.explore), onClick = onExplore)
        }
    }
}
