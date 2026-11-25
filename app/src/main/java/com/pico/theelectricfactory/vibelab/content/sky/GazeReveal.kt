package com.pico.theelectricfactory.vibelab.content.sky

import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import kotlin.math.atan2
import kotlin.math.hypot

/*
 * Drawing a constellation only once the user looks at it.
 *
 * The headset's pose comes from an [HMDTrackingProvider] (full space only, so only while the sky is
 * open), which the Stage starts and hands to the pivot ([trackGaze]). A picked constellation waits
 * on the sky's pivot ([awaitGaze]) until [GazeRevealSystem] finds its centre within [GAZE_CONE_DEG]
 * of the centre of the user's view for [GAZE_DWELL_SECONDS] in a row — whether they turned their
 * head or dragged the sky to it — and then draws it. One lying low ([lowInSky]), on or under the
 * horizon, is not drawn however it is looked at: the platform would hide part of it, so the user
 * is asked to drag it up first (GuideHints.kt).
 *
 * An entity anchored to the camera (`AnchorEntity` with `AnchorTarget.createCameraTarget()`) does
 * not work for this: its transform never moves (checked on the emulator, SDK 6.1.9).
 */

/** Whether a picked constellation waits to be looked at before it is drawn; false draws it at once. */
internal const val GAZE_REVEAL_ENABLED = true

/**
 * How close to the centre of the user's view, in degrees, the constellation's centre must come:
 * smaller asks them to face it squarely, larger draws it as soon as it nears the edge of view.
 */
internal const val GAZE_CONE_DEG = 40f

/** How long, in seconds, it must stay there, so a glance sweeping past does not count. */
internal const val GAZE_DWELL_SECONDS = 0.4f

/**
 * How high above the horizon, in degrees, a constellation's centre must stand to be drawn: lower
 * counts as under the horizon. Generous, so one just on the horizon, whose lower half the platform
 * would hide, is asked to be dragged up too.
 */
internal const val HORIZON_CLEAR_DEG = 5f

/** Whether [target] (a point in this pivot's frame) lies too low to be drawn: under [HORIZON_CLEAR_DEG]. */
internal fun Entity.lowInSky(target: Vector3): Boolean = elevationDeg(target.normalize(), roomUp()) < HORIZON_CLEAR_DEG

/** The constellation waiting to be looked at, and where the head pose comes from; kept on the sky's pivot. */
internal class GazeTargetComponent : Component() {
    /** The started provider of the headset's pose, or null until the Stage hands it over. */
    var hmd: HMDTrackingProvider? = null

    /** Its centre in the pivot's frame, or null when nothing waits. */
    var target: Vector3? = null

    var onSeen: (() -> Unit)? = null

    /** Seconds it has been in view without a break. */
    var dwell = 0f

    /**
     * The last target found by the user's gaze (the same instance as [target] was), until the next
     * one waits or the wait is cancelled; null when the last wait ended any other way.
     */
    var seen: Vector3? = null
}

private fun Entity.gaze(): GazeTargetComponent =
    components[GazeTargetComponent::class.java] ?: GazeTargetComponent().also { components.set(it) }

/** Lets this pivot tell where the user looks, from [hmd]; the caller starts and stops it. */
internal fun Entity.trackGaze(hmd: HMDTrackingProvider) {
    gaze().hmd = hmd
}

/**
 * Calls [onSeen] once the user looks at [target] (a point in this pivot's frame), replacing
 * whatever waited before. With [GAZE_REVEAL_ENABLED] off, calls it at once.
 */
internal fun Entity.awaitGaze(target: Vector3, onSeen: () -> Unit) {
    if (!GAZE_REVEAL_ENABLED) {
        cancelGaze()
        onSeen()
        return
    }
    val gaze = gaze()
    gaze.target = target
    gaze.onSeen = onSeen
    gaze.dwell = 0f
    gaze.seen = null
}

/** Drops whatever waited to be looked at on this pivot. */
internal fun Entity.cancelGaze() {
    components[GazeTargetComponent::class.java]?.apply {
        target = null
        onSeen = null
        dwell = 0f
        seen = null
    }
}

/**
 * Each frame, checks every waiting constellation against where the head looks, in the pivot's own
 * frame so the sky's turn is already accounted for. Register it while the sky is on screen.
 */
internal class GazeRevealSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val pivots =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(GazeTargetComponent::class.java))
        for (pivot in pivots) {
            val gaze = pivot.components[GazeTargetComponent::class.java] ?: continue
            val target = gaze.target ?: continue
            val hmd = gaze.hmd ?: continue
            // Until the provider runs, its pose is a placeholder at the origin.
            val (eye, ahead) = pivot.gazeRay(hmd) ?: continue
            val toTarget = target - eye
            if (toTarget.length() == 0f) continue
            if (Vector3.angle(ahead, toTarget) <= GAZE_CONE_DEG && !pivot.lowInSky(target)) {
                gaze.dwell += context.deltaTime
                if (gaze.dwell >= GAZE_DWELL_SECONDS) {
                    val onSeen = gaze.onSeen
                    pivot.cancelGaze()
                    gaze.seen = target
                    onSeen?.invoke()
                }
            } else {
                gaze.dwell = 0f
            }
        }
    }
}

/**
 * Where the user's eyes are and the way they look (not normalized), in this entity's frame, from
 * [hmd]; null until the provider runs, when its pose is a placeholder at the origin.
 */
internal fun Entity.gazeRay(hmd: HMDTrackingProvider): Pair<Vector3, Vector3>? {
    if (hmd.state != DataProvider.State.STARTED) return null
    // The pose is in global space; the entity converts it into its own frame (null = global).
    val pose = hmd.latestData.hmdPose
    val eye = convertPositionFrom(pose.position, null)
    val ahead = convertPositionFrom(pose.position + pose.rotation.rotateVector(FORWARD), null) - eye
    return if (ahead.length() == 0f) null else eye to ahead
}

/**
 * Which way the user faces, in this entity's frame: the yaw (radians about +Y, as the sky rig's)
 * that turns straight ahead (−Z) to the head's heading, ignoring how far up or down it looks.
 * Null until [hmd] runs, or when the head points almost straight up or down and has no heading.
 */
internal fun Entity.headYaw(hmd: HMDTrackingProvider): Double? {
    val (_, ahead) = gazeRay(hmd) ?: return null
    if (hypot(ahead.x, ahead.z) < MIN_LEVEL_FRACTION * ahead.length()) return null
    return atan2(-ahead.x, -ahead.z).toDouble()
}

/** How level the gaze must be (horizontal part over its length) to have a heading at all. */
private const val MIN_LEVEL_FRACTION = 0.1f

/** Where the headset looks, in its own frame. */
private val FORWARD = Vector3(0f, 0f, -1f)
