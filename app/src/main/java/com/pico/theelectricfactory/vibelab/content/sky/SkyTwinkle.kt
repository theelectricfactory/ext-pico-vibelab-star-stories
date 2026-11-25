package com.pico.theelectricfactory.vibelab.content.sky

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial

/**
 * The star sphere's twinkle: a Spatial Editor shader graph on the `Sky` mesh (the `SkyTwinkle`
 * object's material, `Sources/Materials/SkyTwinkle.usda`) that makes the stars flicker. It picks
 * them out by brightness and modulates them with noise drifting over time. Its inputs, as named
 * in the Editor: [TWINKLE_AMOUNT], [TWINKLE_SPEED], [TWINKLE_SCALE] and [STAR_THRESHOLD]; the app
 * sets them ([applyTwinkle]), so the values live here, not in the Editor.
 *
 * Returns the material if this entity's subtree has it, or null (the plain star map).
 */
private fun Entity.twinkleMaterial(): ShaderGraphMaterial? {
    components[ModelComponent::class.java]?.materials?.let { materials ->
        for (i in 0 until materials.size) {
            val m = materials[i]
            if (m is ShaderGraphMaterial && TWINKLE_AMOUNT in m.getParameterNames()) return m
        }
    }
    for (child in getChildren()) child.twinkleMaterial()?.let { return it }
    return null
}

/**
 * Sets the twinkle to the app's values, overriding the Editor's. Returns false when this subtree
 * has no twinkle shader (the star map stays still).
 */
internal fun Entity.applyTwinkle(): Boolean {
    val twinkle = twinkleMaterial() ?: return false
    twinkle.setParameter(TWINKLE_AMOUNT, TWINKLE_AMOUNT_VALUE)
    twinkle.setParameter(TWINKLE_SPEED, TWINKLE_SPEED_VALUE)
    twinkle.setParameter(TWINKLE_SCALE, TWINKLE_SCALE_VALUE)
    twinkle.setParameter(STAR_THRESHOLD, STAR_THRESHOLD_VALUE)
    return true
}

/** How strongly the stars flicker: brightness swings by up to this fraction. 0 is still. */
private const val TWINKLE_AMOUNT_VALUE = 2.0f

/** How fast they flicker. */
private const val TWINKLE_SPEED_VALUE = 1f

/** How fine the flicker pattern is over the sphere: higher, and nearby stars flicker apart. */
private const val TWINKLE_SCALE_VALUE = 300f

/**
 * The linear brightness from which a texel counts as a star, fully so 0.15 above it. In the
 * 8k star map, measured: the background is ~0.0006, 0.02 takes in the Milky Way's glow (0.6 % of
 * texels), 0.04 the visible stars (~0.3 %), 0.35 only the brightest few (0.04 %).
 */
private const val STAR_THRESHOLD_VALUE = 0.04f

private const val TWINKLE_AMOUNT = "TwinkleAmount"
private const val TWINKLE_SPEED = "TwinkleSpeed"
private const val TWINKLE_SCALE = "TwinkleScale"
private const val STAR_THRESHOLD = "StarThreshold"
