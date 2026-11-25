package com.pico.theelectricfactory.vibelab.content.sky

import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3

/**
 * Fades an entity's whole subtree to [FadeComponent.to] over its duration, after its delay, through
 * its [OpacityControllerComponent] (which multiplies down the hierarchy). Run per frame by
 * [FadeSystem]; fading to 0 disables the entity at the end, and fading in enables it first.
 *
 * Optionally the entity also moves with its opacity, so it settles into place as it appears and
 * eases away as it goes: [FadeComponent.grow] shrinks it by that fraction when invisible, and
 * [FadeComponent.rise] lowers it by that many meters. Both are measured from the transform it had
 * when it was first faded, which is where it ends up when fully shown.
 */
internal class FadeComponent : Component() {
    var from = 0f
    var to = 1f
    var seconds = 1f
    var delay = 0f
    var elapsed = 0f
    var active = false
    var grow = 0f
    var rise = 0f

    /** The resting transform the motion is measured from, captured once. */
    var basePosition: Vector3? = null
    var baseScale: Vector3? = null
}

/**
 * Starts fading this entity from its current opacity to [to] over [seconds], after [delay]
 * seconds, optionally growing by [grow] (a fraction of its size) and rising by [rise] meters as it
 * appears — and the reverse as it fades out.
 */
internal fun Entity.fadeTo(to: Float, seconds: Float, delay: Float = 0f, grow: Float = 0f, rise: Float = 0f) {
    val opacity =
        components[OpacityControllerComponent::class.java]
            ?: OpacityControllerComponent(if (enabled) 1f else 0f).also { components.set(it) }
    val fade = components[FadeComponent::class.java] ?: FadeComponent().also { components.set(it) }
    if (to > 0f && !enabled) {
        opacity.opacity = 0f
        enabled = true
    }
    fade.from = opacity.opacity
    fade.to = to
    fade.seconds = seconds.coerceAtLeast(0.01f)
    fade.delay = delay.coerceAtLeast(0f)
    fade.elapsed = 0f
    fade.active = true
    fade.grow = grow
    fade.rise = rise
    if (fade.basePosition == null) {
        components[TransformComponent::class.java]?.let {
            fade.basePosition = it.position
            fade.baseScale = it.scaleVector
        }
    }
    applyMotion(fade, opacity.opacity)
}

/**
 * Ends this entity's fade at once, where it was heading: its target opacity, its resting (or
 * hidden) transform, and disabled if it was fading out. Returns the opacity it was left at, so a
 * caller can tell whether the fade had stalled.
 */
internal fun Entity.finishFade(): Float? {
    val fade = components[FadeComponent::class.java] ?: return null
    val opacity = components[OpacityControllerComponent::class.java] ?: return null
    val was = opacity.opacity
    fade.active = false
    opacity.opacity = fade.to
    applyMotion(fade, fade.to)
    if (fade.to <= 0f) enabled = false
    return was
}

/** Sets opacity at once, no animation; 0 also disables the entity. */
internal fun Entity.setOpacityNow(value: Float) {
    val opacity = components[OpacityControllerComponent::class.java] ?: OpacityControllerComponent(value).also { components.set(it) }
    opacity.opacity = value
    components[FadeComponent::class.java]?.active = false
    enabled = value > 0f
}

/** Places the entity for [visibility] (0..1) between its hidden and resting transforms. */
private fun Entity.applyMotion(fade: FadeComponent, visibility: Float) {
    if (fade.grow == 0f && fade.rise == 0f) return
    val position = fade.basePosition ?: return
    val scale = fade.baseScale ?: return
    val hidden = 1f - visibility.coerceIn(0f, 1f)
    components[TransformComponent::class.java]?.apply {
        setPosition(Vector3(position.x, position.y - fade.rise * hidden, position.z))
        setScaleVector(scale * (1f - fade.grow * hidden))
    }
}

/**
 * The most a fade advances in one frame, whatever the frame took: only a real hitch (the launch's
 * loading) is cut short. Smaller would slow every fade down on a device or emulator that runs at a
 * low frame rate — at 1/30 s the emulator's fades ran at a fraction of their speed.
 */
internal const val MAX_STEP_SECONDS = 0.25f

internal class FadeSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val entities = context.scene.queryEntity(EntityQueryCondition.hasComponent(FadeComponent::class.java))
        for (entity in entities) {
            val fade = entity.components[FadeComponent::class.java] ?: continue
            if (!fade.active) continue
            fade.elapsed += context.deltaTime.coerceAtMost(MAX_STEP_SECONDS)
            val u = ((fade.elapsed - fade.delay) / fade.seconds).coerceIn(0f, 1f)
            val e = u * u * (3f - 2f * u)
            val value = fade.from + (fade.to - fade.from) * e
            entity.components[OpacityControllerComponent::class.java]?.opacity = value
            entity.applyMotion(fade, value)
            if (u >= 1f) {
                fade.active = false
                if (fade.to <= 0f) entity.enabled = false
            }
        }
    }
}
