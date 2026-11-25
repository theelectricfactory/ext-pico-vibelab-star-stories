package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import com.pico.spatial.core.ecs.Entity

/** The 3D "Star Stories" title: chrome wordmark, ~1.83 m wide in the file, facing +Z, centred. */
private const val TITLE_MODEL = "asset://models/StarStoriesTitle.glb"

/** The glTF animation that loops while the title is up. */
private const val IDLE_ANIMATION = "Loop"

/** Its width in the file, meters, so it can be scaled to a target width. */
internal const val TITLE_MODEL_WIDTH = 1.83f

/** Its height in the file, meters. */
internal const val TITLE_MODEL_HEIGHT = 0.675f

/** `AnimationResource.repeat` count for "forever". */
private const val REPEAT_FOREVER = -1

/**
 * Loads the 3D title and starts its idle animation, looping. The entity must be enabled when
 * the animation starts — `playAnimation` on a disabled entity silently returns an invalid
 * controller. Must run on the main thread.
 *
 * The file's one "Loop" comes in as two clips of that name: on the model's root, the node
 * transforms (the stars' twinkle); on the skeleton root (`Shine_Rig`), the bones that sweep the
 * shine across the letters. A skinned mesh is only animated through its skeleton root, so both
 * are played, started together.
 */
internal suspend fun loadTitleModel(): Entity {
    val title = Entity.loadSuspend(TITLE_MODEL)
    title.enabled = true
    (listOf(title) + title.findSkeletonRootEntity()).forEach { it.playIdle() }
    return title
}

private fun Entity.playIdle() {
    val animations = getAnimationResources()
    val idle = animations.firstOrNull { it.getName() == IDLE_ANIMATION } ?: animations.firstOrNull()
    if (idle == null) {
        Log.w(TAG, "title: '${getName()}' has no animations")
    } else {
        playAnimation(idle.repeat(REPEAT_FOREVER))
    }
}

private const val TAG = "StarStories"
