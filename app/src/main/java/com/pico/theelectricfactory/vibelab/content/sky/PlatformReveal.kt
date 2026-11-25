package com.pico.theelectricfactory.vibelab.content.sky

import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial

/**
 * The platform under the user's feet spreads out from its centre to its rim. Its material is a
 * Spatial Editor shader graph whose [REVEAL_PARAMETER] is how much of the disc is drawn: 0 none,
 * 1 all of it, with a soft edge between drawn and not yet drawn. Run per frame by
 * [PlatformRevealSystem].
 *
 * A material without that parameter just fades in instead, through [fadeTo].
 */
internal class PlatformRevealComponent : Component() {
    var material: ShaderGraphMaterial? = null
    var seconds = 1f
    var elapsed = 0f
    var active = false
}

/** Hides the platform, ready for [revealPlatform]. */
internal fun Entity.hidePlatform() {
    val material = revealMaterial()
    if (material == null) {
        setOpacityNow(0f)
        return
    }
    material.setParameter(REVEAL_PARAMETER, 0f)
    val reveal = components[PlatformRevealComponent::class.java] ?: PlatformRevealComponent().also { components.set(it) }
    reveal.material = material
    reveal.active = false
}

/** Draws the platform from its centre out over [seconds]. */
internal fun Entity.revealPlatform(seconds: Float) {
    val reveal = components[PlatformRevealComponent::class.java]
    if (reveal == null) {
        fadeTo(1f, seconds)
        return
    }
    reveal.seconds = seconds.coerceAtLeast(0.01f)
    reveal.elapsed = 0f
    reveal.active = true
}

/** This entity's, or its first descendant's, shader graph material with [REVEAL_PARAMETER]. */
private fun Entity.revealMaterial(): ShaderGraphMaterial? {
    components[ModelComponent::class.java]?.materials?.let { materials ->
        for (i in 0 until materials.size) {
            val m = materials[i]
            if (m is ShaderGraphMaterial && REVEAL_PARAMETER in m.getParameterNames()) return m
        }
    }
    for (child in getChildren()) child.revealMaterial()?.let { return it }
    return null
}

internal class PlatformRevealSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val entities = context.scene.queryEntity(EntityQueryCondition.hasComponent(PlatformRevealComponent::class.java))
        for (entity in entities) {
            val reveal = entity.components[PlatformRevealComponent::class.java] ?: continue
            if (!reveal.active) continue
            // Capped like FadeSystem's, so a long frame cannot skip the reveal.
            reveal.elapsed += context.deltaTime.coerceAtMost(MAX_STEP_SECONDS)
            val u = (reveal.elapsed / reveal.seconds).coerceIn(0f, 1f)
            reveal.material?.setParameter(REVEAL_PARAMETER, u * u * (3f - 2f * u))
            if (u >= 1f) reveal.active = false
        }
    }
}

/** The shader graph input on the platform's material, as named in Spatial Editor. */
internal const val REVEAL_PARAMETER = "Reveal"
