package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pico.theelectricfactory.vibelab.R
import com.pico.theelectricfactory.vibelab.i18n.AppLanguage
import com.pico.theelectricfactory.vibelab.i18n.tr

/**
 * The app's settings, a fourth panel at the end of the explorer's row, opened by the gear beside
 * it ([RoundIconButton]). One section per setting, under a title with a cross that closes it.
 *
 * The language, and the volumes of the music and of the sound effects; another setting is one more
 * [SettingsSection]. Stateless: ExplorerPanels owns whether it is open and applies the choices.
 *
 * Content only; the look comes from `PanelStyle.kt`.
 */
@Composable
internal fun SettingsPanel(
    language: AppLanguage,
    onLanguage: (AppLanguage) -> Unit,
    music: Float,
    onMusic: (Float) -> Unit,
    effects: Float,
    onEffects: (Float) -> Unit,
    /** A volume slider was let go, after [onMusic] / [onEffects] have moved it. */
    onMusicSet: () -> Unit,
    onEffectsSet: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassPanel(modifier = modifier, width = SIDE_PANEL_WIDTH, spacing = 32.dp) {
        PanelTitle(tr(R.string.settings)) {
            RoundIconButton(icon = painterResource(R.drawable.ic_close), description = tr(R.string.done), onClick = onDone)
        }
        SettingsSection(tr(R.string.language)) {
            LanguageToggle(
                englishSelected = language == AppLanguage.English,
                onEnglish = { onLanguage(AppLanguage.English) },
                onChinese = { onLanguage(AppLanguage.Chinese) },
            )
        }
        SettingsSection(tr(R.string.sound)) {
            VolumeSlider(label = tr(R.string.music), value = music, onValueChange = onMusic, onSet = onMusicSet)
            VolumeSlider(label = tr(R.string.sound_effects), value = effects, onValueChange = onEffects, onSet = onEffectsSet)
        }
    }
}
