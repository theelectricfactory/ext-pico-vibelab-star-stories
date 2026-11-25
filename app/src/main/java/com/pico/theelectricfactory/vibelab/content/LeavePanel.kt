package com.pico.theelectricfactory.vibelab.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pico.theelectricfactory.vibelab.R
import com.pico.theelectricfactory.vibelab.i18n.tr

/**
 * The confirmation before leaving the experience, a fourth panel at the end of the explorer's row,
 * opened by the Leave button beside it. Cancel keeps the user where they were; Leave closes the
 * app. Stateless: ExplorerPanels does both.
 *
 * Content only; the look comes from `PanelStyle.kt`.
 */
@Composable
internal fun LeavePanel(onStay: () -> Unit, onLeave: () -> Unit, modifier: Modifier = Modifier) {
    GlassPanel(modifier = modifier, width = SIDE_PANEL_WIDTH, spacing = 28.dp) {
        PanelTitle(tr(R.string.leave_question))
        BodyText(tr(R.string.leave_explanation))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp, androidx.compose.ui.Alignment.End)) {
            GlassPillButton(text = tr(R.string.cancel), onClick = onStay)
            PillButton(text = tr(R.string.leave), onClick = onLeave)
        }
    }
}
