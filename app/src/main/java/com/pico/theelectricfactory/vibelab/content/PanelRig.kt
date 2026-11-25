package com.pico.theelectricfactory.vibelab.content

import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp

/**
 * Moves the panels' rig (ExplorerPanels.kt) towards where the grab bar's drag wants it, eased
 * over a few frames rather than jumping with every drag event, and turns it round the vertical to
 * face the user's head as it goes. Per frame in ECS, so the motion is as smooth as the frame
 * rate, whatever the rate the drag reports at.
 *
 * [target] is in the rig's parent's frame (the Stage content's); null when there is nowhere to go.
 */
internal class RigFollowComponent : Component() {
    var target: Vector3? = null

    /** While the bar is held: the rig keeps following, even when it has caught up. */
    var dragging = false

    /** The started head tracking, to face; null, or not started, and the rig only moves. */
    var hmd: HMDTrackingProvider? = null
}

internal class RigFollowSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val dt = context.deltaTime.coerceAtMost(MAX_STEP_SECONDS)
        // The share of the way left to go covered this frame: frame-rate independent easing.
        val k = 1f - exp(-dt / RIG_FOLLOW_SECONDS)
        val rigs = context.scene.queryEntity(EntityQueryCondition.hasComponent(RigFollowComponent::class.java))
        for (rig in rigs) {
            val follow = rig.components[RigFollowComponent::class.java] ?: continue
            val target = follow.target ?: continue
            val t = rig.components[TransformComponent::class.java] ?: continue
            val p = t.position
            val next = p + (target - p) * k
            t.setPosition(next)
            val yawLeft = rig.yawToHead(follow.hmd)
            if (yawLeft != null) t.quaternion = (t.quaternion * Quat(Vector3.UP, yawLeft * k)).normalize()
            val settled = (target - next).length() < SETTLED_METERS && abs(yawLeft ?: 0f) < SETTLED_RADIANS
            if (!follow.dragging && settled) follow.target = null
        }
    }
}

/**
 * The turn round its vertical that would bring this entity's front (+Z) to face the user's head,
 * in radians; null without a running [hmd] or with the head straight above it.
 */
private fun Entity.yawToHead(hmd: HMDTrackingProvider?): Float? {
    if (hmd == null || hmd.state != DataProvider.State.STARTED) return null
    // The head in this entity's own frame.
    val head = convertPositionFrom(hmd.latestData.hmdPose.position, null)
    if (head.x * head.x + head.z * head.z < 1e-4f) return null
    return atan2(head.x, head.z)
}

/** How quickly the rig catches up with the drag: about this long to cover two thirds of the way. */
private const val RIG_FOLLOW_SECONDS = 0.08f

/** A frame longer than this (a hitch) counts as this long, so the rig never overshoots. */
private const val MAX_STEP_SECONDS = 0.1f

private const val SETTLED_METERS = 0.0005f
private const val SETTLED_RADIANS = 0.002f
