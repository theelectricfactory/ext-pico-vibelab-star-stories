package com.pico.theelectricfactory.vibelab

import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.theelectricfactory.vibelab.content.StarStoriesStage
import com.pico.theelectricfactory.vibelab.theme.VibeLabTheme

/**
 * The app is one Stage, its default container, configured in the manifest on `LaunchActivity`
 * (a Mixed Stage: it opens over the user's room). The sky and every panel live in it.
 */
fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultStage { VibeLabTheme { StarStoriesStage() } }
    }
