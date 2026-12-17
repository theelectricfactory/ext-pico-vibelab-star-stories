package com.pico.theelectricfactory.vibelab.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.AssetBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The packed scene, in `app/src/main/assets/`. */
private const val SCENE_BUNDLE = "editor-asset.bundle"

/** The scene's name in that bundle: its `runtimeSceneKey` in `editor-asset.scenes.json`. */
private const val SCENE_NAME = "Scenes/StarSky"

/**
 * Loads the scene authored in Spatial Editor (the `editor-asset` folder).
 *
 * The build does not pack it: the bundle is already in the assets, and has to be packed again
 * after editing the scene. Load off the main thread, and close the bundle straight after — the
 * [Entity] outlives the handle.
 *
 * Every call returns a fresh [Entity], so each caller owns its own copy.
 */
internal suspend fun loadEditorScene(): Entity {
    val bundle = withContext(Dispatchers.IO) { AssetBundle.load("asset://$SCENE_BUNDLE") }
    val scene = Entity.loadSuspend(modelName = SCENE_NAME, bundle = bundle)
    bundle.close()
    return scene
}
