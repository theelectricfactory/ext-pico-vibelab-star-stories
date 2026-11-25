package com.pico.theelectricfactory.vibelab.content.sky

import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.ImageBasedLightComponent
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.gesture.SpatialDragValue
import com.pico.spatial.ui.geometry.Offset3D
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow

/**
 * The sky's orientation, kept on `SkyPivot` as one free rotation, [orientation]: no angles and no
 * limits, so it can turn any way at all.
 *
 * Three things move it:
 * - a drag grabs the sky: each step turns it by the rotation that carries the point under the
 *   pointer to where the pointer is now, so that point stays under it, whatever way it goes;
 * - after release, [SkyRigSystem] keeps turning it at the drag's [angularVelocity] while friction
 *   bleeds it off (inertia);
 * - [turnTo] eases it, the shortest way round, to a goal given as [SkyAngles] — facing a
 *   constellation, or a new hemisphere. A drag cuts it short.
 */
internal class SkyRigComponent : Component() {
    /** The pivot's rotation in the room. */
    var orientation = Quat()

    /** Room axis times radians per second, measured while dragging, coasting after release. */
    var angularVelocity = Vector3.ZERO

    var dragging = false

    /**
     * How far the user has turned the sky by hand, in degrees, all drags together (not the coast
     * after them): what tells the drag lesson (GuideHints.kt) the user has got it.
     */
    var draggedDegrees = 0f

    /** Wall-clock time of the previous drag step, to turn a step into a speed. */
    var lastDragNanos = 0L

    /** Where the drag is now, in the view's pixels: its start plus every step so far. */
    var pointer = Vector3.ZERO

    /** Room direction from the user's eyes to [pointer] at the previous step. */
    var lastPointerDirection: Vector3? = null

    /** The eased turn in progress, if any. */
    var turn: Turn? = null

    /** Called once when a [turnTo] completes, or when a drag cuts it short. */
    var onTurnFinished: (() -> Unit)? = null

    /** The night light (NightLighting.kt), whose environment spins round with the sky. */
    var light: ImageBasedLightComponent? = null
}

/** An eased turn from one orientation to another, the shortest way round. */
internal class Turn(val from: Quat, val to: Quat, val seconds: Float) {
    var elapsed = 0f
}

/** Applies the rig's orientation to the pivot's transform, and turns the night light to match. */
internal fun Entity.applySkyRig(rig: SkyRigComponent) {
    components[TransformComponent::class.java]?.quaternion = rig.orientation
    rig.light?.let { light -> lightTurnFor(rig.orientation)?.let { light.rotation = it } }
}

/**
 * The night light's turn that puts its bright side of the horizon ([IBL_BRIGHT_AZIMUTH])
 * under the brightest part of the sky, the Milky Way's core, wherever the
 * sky has turned it. Round the room's vertical only, so the light's horizon stays level; the two
 * share an azimuth, not a height. Null when the core is too near straight up or down to have one.
 */
private fun lightTurnFor(skyOrientation: Quat): Quat? {
    val core = skyOrientation.rotateVector(MILKY_WAY_CORE)
    if (core.x * core.x + core.z * core.z < MIN_CORE_HORIZONTAL_SQ) return null
    return Quat(Vector3.UP, atan2(core.x, core.z) - IBL_BRIGHT_AZIMUTH)
}

/** The pivot's orientation for these angles: Yaw · Pitch · Base · Sidereal (see SkyMath.kt). */
private fun orientationOf(a: SkyAngles): Quat =
    (Quat(Vector3.UP, a.yaw.toFloat()) * Quat(RIGHT, a.pitch.toFloat()) * Quat(RIGHT, a.baseTilt.toFloat()) *
            Quat(Vector3.UP, a.sidereal.toFloat()))
        .normalize()

/** The angle, in degrees, between two unit orientations: 2·acos|q1·q2|. */
private fun degreesBetween(a: Quat, b: Quat): Float =
    Math.toDegrees(2.0 * acos(abs(Quat.dot(a, b)).coerceAtMost(1f).toDouble())).toFloat()

/**
 * How long a turn of [degrees] takes: at [TURN_DEGREES_PER_SECOND] on average, so a long turn is
 * not rushed nor a short one dragged out, within [TURN_MIN_SECONDS]..[TURN_MAX_SECONDS].
 */
private fun turnSecondsFor(degrees: Float): Float =
    (degrees / TURN_DEGREES_PER_SECOND).coerceIn(TURN_MIN_SECONDS, TURN_MAX_SECONDS)

/** Sets the orientation for [angles] at once, with no animation — for the very first frame. */
internal fun SkyRigComponent.snapTo(angles: SkyAngles) {
    orientation = orientationOf(angles)
    turn = null
    angularVelocity = Vector3.ZERO
}

/**
 * Eases from the current orientation to [goal], the shortest way round; stops any coasting. It
 * takes [seconds], or by default a time that grows with how far the sky has to turn.
 */
internal fun SkyRigComponent.turnTo(goal: SkyAngles, seconds: Float? = null) {
    val to = orientationOf(goal)
    turn = Turn(orientation, to, seconds ?: turnSecondsFor(degreesBetween(orientation, to)))
    angularVelocity = Vector3.ZERO
}

/** Starts a drag of any kind: the user takes the sky over from whatever moved it. */
internal fun SkyRigComponent.beginDrag() {
    dragging = true
    // The turn stops where it is, but what waited for it still happens.
    if (turn != null) {
        turn = null
        onTurnFinished?.invoke()
    }
    angularVelocity = Vector3.ZERO
    lastDragNanos = java.lang.System.nanoTime()
    lastPointerDirection = null
}

internal fun SkyRigComponent.onDragStart(location: Offset3D, content: SpatialViewContent, pivot: Entity) {
    beginDrag()
    pointer = Vector3(location.x, location.y, location.z)
    lastPointerDirection = pointerDirection(content, pivot)
}

/**
 * One step of a drag — controller ray or hand alike — as grabbing the sky: the star under the
 * pointer follows it exactly, whichever way it goes and whichever way the user faces.
 *
 * The drag arrives as a 3D step in view pixels, added to where it started. Converted to the room,
 * that point gives the direction from the user's eyes to the pointer; the sky turns by the
 * rotation that carries the previous direction onto this one.
 */
internal fun SkyRigComponent.onDrag(drag: SpatialDragValue, content: SpatialViewContent, pivot: Entity) {
    pointer += Vector3(drag.dragAmount.x, drag.dragAmount.y, drag.dragAmount.z)
    val from = lastPointerDirection ?: return
    val to = pointerDirection(content, pivot) ?: return
    lastPointerDirection = to
    dragBy(from, to, pivot)
}

/**
 * One step of a drag that began on an empty part of a panel's surface rather than on the sky: the
 * panel stands between the user and the sky and takes the ray first, so it forwards the drag here.
 *
 * Its pointer moves over the panel, in the panel's own space, which is not the sky's: so it grabs
 * the point of the sky straight behind the panels instead, taken to stand
 * [FORWARDED_DRAG_DISTANCE] ahead of the user (−Z when the sky opened), and moves it by the step
 * ([meters], in the panel's frame, +Y down as in the view).
 */
internal fun SkyRigComponent.onForwardedDrag(meters: Vector3, pivot: Entity) {
    val from = Vector3(0f, 0f, -FORWARDED_DRAG_DISTANCE)
    // Pointer to the right: the point moves right. Up (view y < 0): it rises.
    val to = Vector3(meters.x, -meters.y, -FORWARDED_DRAG_DISTANCE)
    dragBy(from.normalize(), to.normalize(), pivot)
}

/**
 * Turns the sky by the rotation carrying unit direction [from] onto [to], and tracks the drag's
 * angular speed for the fling.
 */
private fun SkyRigComponent.dragBy(from: Vector3, to: Vector3, pivot: Entity) {
    val cross = Vector3.cross(from, to)
    val sin = cross.length()
    if (sin < MIN_STEP_SIN) return
    val angle = atan2(sin, Vector3.dot(from, to))
    val axis = cross / sin
    orientation = (Quat(axis, angle) * orientation).normalize()
    draggedDegrees += Math.toDegrees(angle.toDouble()).toFloat()

    // Velocity from this step, smoothed so one jittery sample at release does not fling the sky.
    val now = java.lang.System.nanoTime()
    val dt = max((now - lastDragNanos) / 1e9f, MIN_STEP_SECONDS)
    lastDragNanos = now
    angularVelocity += (axis * (angle / dt) - angularVelocity) * VELOCITY_SMOOTHING

    pivot.applySkyRig(this)
}

/**
 * Unit direction, in the room, from the sky's centre (the user's eyes) to [SkyRigComponent.pointer];
 * null when the pointer is too close to the eyes to give a steady direction.
 */
private fun SkyRigComponent.pointerDirection(content: SpatialViewContent, pivot: Entity): Vector3? {
    val root = content.localSpatialCoordinateSpace as? Entity ?: return null
    val point = content.convertPosition(pointer, ViewCoordinateSpace.Local, root)
    val offset = point - pivot.convertPositionTo(Vector3.ZERO, root)
    return if (offset.length() < MIN_POINTER_DISTANCE) null else offset.normalize()
}

internal fun SkyRigComponent.onDragEnd() {
    dragging = false
    lastPointerDirection = null
    // A pause before letting go means the user meant to stop: no fling.
    val heldStill = (java.lang.System.nanoTime() - lastDragNanos) / 1e9f > STILL_BEFORE_RELEASE_SECONDS
    val speed = angularVelocity.length()
    angularVelocity =
        when {
            heldStill -> Vector3.ZERO
            speed > MAX_SPEED -> angularVelocity * (MAX_SPEED / speed)
            else -> angularVelocity
        }
}

/**
 * Advances every sky once per frame, in ECS rather than through Compose: an eased [Turn] if one
 * is running, otherwise the inertia after a drag. Register it while the sky is on screen.
 */
internal class SkyRigSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val dt = context.deltaTime
        val pivots =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(SkyRigComponent::class.java))
        for (pivot in pivots) {
            val rig = pivot.components[SkyRigComponent::class.java] ?: continue
            if (rig.dragging) continue
            val turn = rig.turn
            if (turn != null) {
                advanceTurn(rig, turn, dt)
                pivot.applySkyRig(rig)
            } else if (rig.angularVelocity != Vector3.ZERO) {
                coast(rig, dt)
                pivot.applySkyRig(rig)
            }
        }
    }

    private fun advanceTurn(rig: SkyRigComponent, turn: Turn, dt: Float) {
        turn.elapsed += dt
        val t = (turn.elapsed / turn.seconds).coerceIn(0f, 1f)
        // Ease in and out, quintic, on a clock that runs fast early and slows towards the end
        // (1 − (1 − t)^ARRIVAL_EASE): the peak comes about a third of the way in, at ~2.2× the
        // even pace, leaving a long, soft settle on the constellation.
        val s = 1f - (1f - t).pow(ARRIVAL_EASE)
        val e = s * s * s * (s * (6f * s - 15f) + 10f)
        rig.orientation = Quat.slerp(turn.from, turn.to, e)
        if (t >= 1f) {
            rig.turn = null
            rig.onTurnFinished?.invoke()
        }
    }

    private fun coast(rig: SkyRigComponent, dt: Float) {
        val speed = rig.angularVelocity.length()
        if (speed < STOP_SPEED) {
            rig.angularVelocity = Vector3.ZERO
            return
        }
        rig.orientation = (Quat(rig.angularVelocity / speed, speed * dt) * rig.orientation).normalize()
        rig.angularVelocity = rig.angularVelocity * exp(-FRICTION_PER_SECOND * dt)
    }
}

private val RIGHT = Vector3(1f, 0f, 0f)

/**
 * The brightest part of the star map, in the sky's own frame: the galactic centre (RA 266.4°,
 * Dec −29°), where the map's light, blurred over ~30°, peaks.
 */
private val MILKY_WAY_CORE = skyDirection(266.4, -29.0).let { Vector3(it.x.toFloat(), it.y.toFloat(), it.z.toFloat()) }

/** Azimuth (atan2(x, z)) of the night light's bright side, its direction (-0.8, 0, 0.6) in the IBL. */
private val IBL_BRIGHT_AZIMUTH = atan2(-0.8f, 0.6f)

/** Below this squared horizontal length (~13° from straight up or down) the core's azimuth is too shaky to follow. */
private const val MIN_CORE_HORIZONTAL_SQ = 0.05f

/*
 * How long an automatic turn ("Show me", a change of hemisphere) takes: long enough for its
 * distance at [TURN_DEGREES_PER_SECOND] on average, within [TURN_MIN_SECONDS]..[TURN_MAX_SECONDS].
 * E.g. 30° → 1.2 s (the minimum), 90° → 1.8 s, 180° → 3.5 s (the maximum).
 */
private const val TURN_DEGREES_PER_SECOND = 50f
private const val TURN_MIN_SECONDS = 1.2f
private const val TURN_MAX_SECONDS = 3.5f

/**
 * Exponential friction: the speed falls to 1/e every 1/[FRICTION_PER_SECOND] seconds. At 2.2 a
 * fling coasts for about a second and a half before it settles.
 */
private const val FRICTION_PER_SECOND = 2.2f

/**
 * For a drag forwarded from the volume ([onForwardedDrag]): how far away, in meters, the volume is
 * taken to be. Its pointer moving this far turns the sky by about one radian (~57°), so a
 * smaller value turns the sky faster and a larger one slower.
 */
private const val FORWARDED_DRAG_DISTANCE = 1.2f

/** How far turning to face a constellation may tip the sky from its pole, in degrees ([MAX_PITCH_DEG]). */
internal val FACING_MAX_PITCH_DEG = MAX_PITCH_DEG

/** A drag step smaller than this (sine of its angle) is too small to give a steady axis. */
private const val MIN_STEP_SIN = 1e-6f

/** Weight of the newest sample in the smoothed velocity. */
private const val VELOCITY_SMOOTHING = 0.35f

/** Guards against a near-zero time step turning into an absurd speed. */
private const val MIN_STEP_SECONDS = 1f / 120f

/** Holding still this long before release cancels the fling. */
private const val STILL_BEFORE_RELEASE_SECONDS = 0.12f

/** Fastest coast, radians per second (~170°/s). */
private const val MAX_SPEED = 3f

/** A pointer nearer the eyes than this, in meters, gives too shaky a direction to drag by. */
private const val MIN_POINTER_DISTANCE = 0.1f

/** Below this the sky is considered stopped, radians per second. */
private const val STOP_SPEED = 0.005f

/**
 * How much longer a [turnTo] takes to settle than to set off: 1 is the plain symmetric quintic,
 * higher stretches the arrival into a slower, softer stop.
 */
private const val ARRIVAL_EASE = 1.4f
