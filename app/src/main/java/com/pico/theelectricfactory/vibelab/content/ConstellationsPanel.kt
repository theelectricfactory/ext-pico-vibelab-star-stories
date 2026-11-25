package com.pico.theelectricfactory.vibelab.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pico.theelectricfactory.vibelab.content.sky.Constellation
import com.pico.theelectricfactory.vibelab.R
import com.pico.theelectricfactory.vibelab.content.sky.Hemisphere
import com.pico.theelectricfactory.vibelab.i18n.tr

/**
 * The list of constellations visible from the chosen hemisphere, with a search box and the
 * hemisphere switch (tapping a row is the action).
 *
 * While [query] is not blank, [constellations] are the search results from all 88 instead, and
 * [tagOf] names the sky of those not visible from [hemisphere] ("From the South"); picking one of them
 * switches the sky, so search and switch never disagree. [nameOf] gives each its name in the
 * reader's language.
 *
 * The list scrolls itself to the selection when it changes from outside, e.g. the random pick
 * after choosing a hemisphere. Content only; the look comes from `PanelStyle.kt`.
 */
@Composable
internal fun ConstellationsPanel(
    hemisphere: Hemisphere,
    constellations: List<Constellation>,
    nameOf: (Constellation) -> String,
    selectedId: String?,
    query: String,
    onQuery: (String) -> Unit,
    tagOf: (Constellation) -> String?,
    onHemisphere: (Hemisphere) -> Unit,
    onSelect: (Constellation) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(selectedId, constellations) {
        val index = constellations.indexOfFirst { it.id == selectedId }
        if (index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            listState.animateScrollToItem((index - 2).coerceAtLeast(0))
        }
    }
    GlassPanel(modifier = modifier, width = CONSTELLATIONS_PANEL_WIDTH) {
        PanelTitle(tr(R.string.constellations)) { CountBadge(constellations.size) }
        ConstellationSearch(query = query, onQuery = onQuery)
        HemisphereToggle(
            northSelected = hemisphere == Hemisphere.North,
            onNorth = { onHemisphere(Hemisphere.North) },
            onSouth = { onHemisphere(Hemisphere.South) },
        )
        // The list and its scroll bar, side by side.
        Row(modifier = Modifier.fillMaxWidth().height(LIST_HEIGHT), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (constellations.isEmpty() && query.isNotBlank()) {
                    item { EmptyListNote(tr(R.string.no_match, query.trim())) }
                }
                items(constellations, key = { it.id }) { c ->
                    ConstellationRow(name = nameOf(c), selected = c.id == selectedId, onClick = { onSelect(c) }, tag = tagOf(c))
                }
            }
            ListScrollBar(listState, Modifier.fillMaxHeight())
        }
    }
}

/** Eight rows and a bit, as in the design, so it reads as scrollable. */
private val LIST_HEIGHT = 556.dp
