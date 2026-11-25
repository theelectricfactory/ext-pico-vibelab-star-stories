package com.pico.theelectricfactory.vibelab.content.sky

import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * An aurora wisp that leads the user's eyes to a constellation waiting to be looked at (see
 * GazeReveal.kt).
 *
 * If the user has not found the constellation [GUIDE_DELAY_SECONDS] after it started waiting, the
 * wisp appears where they are looking and weaves across the sky to it: a soft orb of swirling teal
 * and violet light, trailing aurora curtains along the way it came (GuideAurora.kt draws it), and
 * sounding from where it is, so the ear leads the head too.
 *
 * The first time it appears it does not set off at once: it flutters in front of the user for
 * [FIRST_BECKON_SECONDS] (staying in front of them as they look about), long enough for its
 * "Follow me" to show and be read (GuideHints.kt), and only then leads the way.
 *
 * It goes only as fast as the user's eyes go with it: at full speed within [GUIDE_FULL_SPEED_DEG]
 * of the centre of their view, easing off the further out it gets, and halting by
 * [GUIDE_STOP_DEG], near the edge of their view. So it leads a step ahead of a user who follows,
 * and waits for one who does not, setting off again as soon as they look its way. It never stops
 * floating on the spot meanwhile (its trail gathering in about it as it slows). If they leave it
 * behind, [GUIDE_LEFT_BEHIND_DEG] or more off the centre of their view, for
 * [GUIDE_RETURN_AFTER_SECONDS], it comes back to the centre of where they look now, quickly, and
 * calls them: it swells ([PULSE_GROW]), sounds its call again, and flutters there for
 * [RETURN_BECKON_SECONDS] before leading off once more. Once it arrives it floats about the
 * constellation. Once the constellation is drawn
 * (which happens as soon as it nears the user's view, often while the guide is still on its way) the
 * guide goes on to the constellation's centre at full speed, follow it or not, and fades there; if
 * the pick is replaced instead, it fades where it is.
 *
 * It never goes under the floor, which hides the sky below the horizon ([GUIDE_FLOOR_DEG]). While
 * the constellation lies down there, the guide heads for the floor's edge straight above it instead
 * and waits there, sliding along the edge as the user drags the sky, until the constellation rises
 * into view and the guide can go on to it.
 *
 * The guide lives on the sky's pivot and flies over its sphere, so it turns with the sky while the
 * user drags it, and what it leaves behind stays where it was left on the sky. The sky turning on
 * its own (a hemisphere change, "Show me") already brings the constellation ahead, so the guide
 * keeps out of the way meanwhile.
 */

/** Whether the guide flies at all; false leaves the user to find constellations on their own. */
internal const val GUIDE_STAR_ENABLED = true

/**
 * How long, in seconds, a constellation waits out of view before the guide sets off: 0 sends it
 * with every pick; longer leaves room for users who already know where to look.
 */
internal const val GUIDE_DELAY_SECONDS = 1.2f

/**
 * How far from the centre of the user's view, in degrees, the guide still goes at full speed, and
 * how far out it has slowed to a halt; it eases between the two. A wider gap slows it earlier and
 * more gently.
 */
internal const val GUIDE_FULL_SPEED_DEG = 12f
internal const val GUIDE_STOP_DEG = 36f

/**
 * Beyond this many degrees from the centre of view the guide counts as left behind — it has all but
 * halted near the edge of the user's view, or is out of it — and after [GUIDE_RETURN_AFTER_SECONDS]
 * left behind it comes back to the centre of where the user looks.
 */
internal const val GUIDE_LEFT_BEHIND_DEG = 30f
internal const val GUIDE_RETURN_AFTER_SECONDS = 1.5f

/**
 * How long, in seconds, the guide flutters in front of the user before leading off: the first time
 * it appears (time for "Follow me" to fade in and be read), and each time it has come back.
 */
internal const val FIRST_BECKON_SECONDS = 3f
internal const val RETURN_BECKON_SECONDS = 1.2f

/** The guide and its flight; kept on the sky's pivot, beside its [GazeTargetComponent]. */
internal class GuideStarComponent(
    val root: Entity,
    /** How far from the pivot the guide flies. */
    val radius: Float,
    /** Its head and trail, and its voice. */
    val aurora: AuroraVisual,
    val voice: GuideVoice?,
) : Component() {
    var phase = GuidePhase.Idle

    /** Where the user's eyes are, in the pivot's frame, as last seen; and the way the head goes. */
    var eye = Vector3.ZERO
    var heading = Vector3(1f, 0f, 0f)

    /** The target being guided to, as handed to awaitGaze; a different one starts over. */
    var target: Vector3? = null

    /** Seconds spent in the current phase. */
    var elapsed = 0f

    /** Seconds since the guide appeared, the clock of its history. */
    var clock = 0f

    /**
     * How far along its float the head is, and how widely and how fast it floats now: both ease
     * towards what is asked of them, so the float never jumps or stalls.
     */
    var driftPhase = 0f
    var driftSpeed = GUIDE_HOLD_SPEED
    var driftRadius = GUIDE_HOLD_RADIUS_DEG

    /** How much of the guide shows, 0..1: its shaders fade with it. */
    var presence = 0f

    /**
     * The current leg of the flight: from and to, as unit directions from the pivot; the axis it
     * turns [from] about to reach [to], and by how much (radians, the long way round when the short
     * way dips; see [chooseArc]); and how many times it weaves from side to side on the way.
     */
    var from = Vector3.ZERO
    var to = Vector3.ZERO
    var axis = Vector3.UP
    var sweep = 0f
    var waves = 1f

    /** How far, in radians, it weaves to either side at the widest: less on a short leg. */
    var weave = 0f

    /** How far along the leg the head is, and how fast it goes and may go, in radians (per second). */
    var distance = 0f
    var speed = 0f
    var cruise = 1f

    /** Seconds the guide has been left behind by the user's eyes without a break. */
    var unseen = 0f

    /** Whether it has appeared yet, with its long first beckon; and how long the current beckon lasts. */
    var introduced = false
    var beckonFor = 0f

    /** Seconds into its swell when it calls the user; past [PULSE_SECONDS], none. Negative waits. */
    var pulseAge = PULSE_SECONDS

    /**
     * Whether it is waiting at the floor's edge this frame, arrived there with its constellation still
     * under the floor: the user has to drag the sky up to bring it on (see GuideHints.kt).
     */
    var waitingBelow = false

    /**
     * Where the head is now, in the pivot's frame, and where it would be without its float: the
     * point on its way that a new leg sets off from.
     */
    var head = Vector3.ZERO
    var base = Vector3.ZERO

    /** Where the head has been lately, which the trail follows back. */
    val history = HeadHistory(HISTORY_SIZE)
}

/**
 * Idle: hidden. Waiting: a constellation waits, the guide not yet sent. Beckoning: fluttering in
 * front of the user, about to lead off. Guiding: on its way to the
 * constellation, as far as the user follows. Returning: coming back to where the user looks.
 * Finishing: the constellation was found on the way, and it goes on to its centre regardless, then
 * fades there. Resting: arrived, floating about the constellation. Leaving: fading away.
 */
internal enum class GuidePhase { Idle, Waiting, Beckoning, Guiding, Returning, Finishing, Resting, Leaving }

/** The head's recent positions, newest last, in a ring of [size]; samples closer than [HISTORY_STEP_SECONDS] are skipped. */
internal class HeadHistory(private val size: Int) {
    private val times = FloatArray(size)
    private val points = Array(size) { Vector3.ZERO }
    private var newest = -1
    private var count = 0

    fun clear() {
        newest = -1
        count = 0
    }

    fun add(time: Float, point: Vector3) {
        if (count > 0 && time - times[newest] < HISTORY_STEP_SECONDS) {
            points[newest] = point
            return
        }
        newest = (newest + 1) % size
        times[newest] = time
        points[newest] = point
        if (count < size) count++
    }

    /** Where the head was at [time], between the samples around it; null before the oldest one. */
    fun at(time: Float): Vector3? {
        var later = -1
        for (i in 0 until count) {
            val index = (newest - i + size) % size
            if (times[index] <= time) {
                if (later < 0) return points[index]
                val k = (time - times[index]) / (times[later] - times[index])
                return points[index] + (points[later] - points[index]) * k
            }
            later = index
        }
        return null
    }
}

/**
 * Gives this pivot a guide flying over a sphere of [radius]; hidden until it is needed. [fx] is
 * its look, taken from the scene ([takeGuideFx]), and [sounds] its voice (silent without them).
 */
internal fun Entity.attachGuideStar(radius: Float, fx: GuideFx, sounds: GuideSounds?) {
    val root = Entity().apply {
        setName("GuideStar")
        enabled = false
    }
    val aurora = AuroraVisual(fx, root)
    val voice = sounds?.let { s -> GuideVoice(Entity().apply { setName("GuideVoice") }.also { root.addChild(it) }, s) }
    addChild(root)
    components.set(GuideStarComponent(root, radius * GUIDE_RADIUS_FACTOR, aurora, voice))
}

/** Silences this pivot's guide for good: its sounds would otherwise outlive the sky; and hides its hint. */
internal fun Entity.releaseGuideStar() {
    components[GuideStarComponent::class.java]?.voice?.release()
    GuideHintSignal.clear()
}

/**
 * Each frame, sends, flies, rests or hides every pivot's guide, by where its constellation lies
 * against where the user looks, and draws it. Register it while the sky is on screen,
 * with [GazeRevealSystem].
 */
internal class GuideStarSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val pivots =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(GuideStarComponent::class.java))
        val dt = context.deltaTime.coerceAtMost(MAX_STEP_SECONDS)
        for (pivot in pivots) {
            val guide = pivot.components[GuideStarComponent::class.java] ?: continue
            guide.step(pivot, dt)
            if (guide.root.enabled) guide.animate(dt)
            // Its words, if it has any to say now, above it (GuideHints.kt).
            pivot.components[GuideHintComponent::class.java]?.update(guide, pivot, dt)
        }
    }

    private fun GuideStarComponent.step(pivot: Entity, dt: Float) {
        val gaze = pivot.components[GazeTargetComponent::class.java]
        val turning = pivot.components[SkyRigComponent::class.java]?.turn != null
        val target = gaze?.target?.takeIf { GUIDE_STAR_ENABLED && !turning }
        elapsed += dt
        waitingBelow = false

        // The user found the constellation on the way: it is drawn, and the guide still goes all the
        // way to its centre, whether they follow or not, before fading there.
        // If the centre lies under the floor, it goes as far as the floor's edge, below it.
        val found = this.target
        if (target == null && found != null && gaze?.seen === found && !turning) {
            if (phase == GuidePhase.Guiding || phase == GuidePhase.Returning || phase == GuidePhase.Beckoning) {
                // From a beckon there is no leg yet: it starts one from where it is.
                if (phase == GuidePhase.Beckoning) setLeg(base, aboveFloor(found, pivot.roomUp()), pivot.roomUp(), keepSpeed = false)
                enter(GuidePhase.Finishing)
            }
            if (phase == GuidePhase.Finishing) {
                // Heading back to the user, it was going elsewhere: this sets it on to the constellation.
                headFor(aboveFloor(found, pivot.roomUp()), pivot.roomUp())
                val arrived = fly(dt, eagerness = 1f)
                moveHead(dt)
                if (arrived && fadeOut(dt)) {
                    this.target = null
                    phase = GuidePhase.Idle
                }
                return
            }
        }

        if (target == null) {
            this.target = null
            if (phase != GuidePhase.Idle && phase != GuidePhase.Leaving) enter(GuidePhase.Leaving)
            if (fadeOut(dt)) phase = GuidePhase.Idle
            return
        }
        // A new pick: whatever the guide was doing for the last one fades while this one waits.
        if (target !== this.target) {
            this.target = target
            enter(GuidePhase.Waiting)
        }
        val hmd = gaze.hmd ?: return
        val (eye, ahead) = pivot.gazeRay(hmd) ?: return
        this.eye = eye
        val up = pivot.roomUp()
        val inView = Vector3.angle(ahead, target - eye) <= GAZE_CONE_DEG
        // How far the head is from the centre of the user's view.
        val offView = Vector3.angle(ahead, head - eye)
        // Where the guide is headed: the constellation, or, while it lies under the floor, the edge of
        // the floor above it. While it lies low — under the floor, or too near the horizon to be drawn
        // (lowInSky) — the guide waits there for the user to drag it up.
        val goal = aboveFloor(target, up)
        val underFloor = Vector3.angle(goal, target) > REPLAN_DEG || pivot.lowInSky(target)

        when (phase) {
            GuidePhase.Idle, GuidePhase.Leaving, GuidePhase.Finishing -> enter(GuidePhase.Waiting)
            GuidePhase.Waiting -> {
                fadeOut(dt)
                // About to be drawn by GazeRevealSystem: no need to guide. One lying low is not drawn,
                // so the guide still goes to show where it is and ask for a drag.
                if (inView && !underFloor) elapsed = 0f
                if (elapsed >= GUIDE_DELAY_SECONDS) appear(beckonSpot(ahead, up), goal, up)
            }
            GuidePhase.Beckoning -> {
                grow(dt)
                beckon(beckonSpot(ahead, up), dt)
                if (elapsed >= beckonFor) {
                    speed = 0f
                    setLeg(base, goal, up, keepSpeed = false)
                    unseen = 0f
                    enter(GuidePhase.Guiding)
                }
            }
            GuidePhase.Guiding -> {
                grow(dt)
                headFor(goal, up)
                val arrived = fly(dt, eagerness = followedBy(offView))
                moveHead(dt)
                if (arrived && !underFloor) enter(GuidePhase.Resting)
                else if (lost(offView, dt)) comeBack(ahead, up)
                else waitingBelow = arrived && underFloor
            }
            GuidePhase.Returning -> {
                grow(dt)
                val arrived = fly(dt, eagerness = 1f)
                moveHead(dt)
                // Nearly back in the middle of the user's view: it calls them, then leads off again.
                if (offView <= GUIDE_FULL_SPEED_DEG || arrived) startBeckon(RETURN_BECKON_SECONDS, pulseDelay = 0f)
            }
            GuidePhase.Resting -> {
                presence = 1f
                // Dragged down under the floor again: back to its edge, to wait there.
                if (underFloor) {
                    setLeg(base, goal, up, keepSpeed = true)
                    enter(GuidePhase.Guiding)
                    return
                }
                base = to * radius
                head = drift(base, IDLE_RADIUS_DEG, IDLE_SPEED, dt)
                if (lost(offView, dt)) comeBack(ahead, up)
            }
        }
    }
}

/**
 * [d] (a direction or a point in the pivot's frame, whose room [up] is given) as a unit direction,
 * raised if need be to the lowest the guide goes, [GUIDE_FLOOR_DEG] below the horizon, straight
 * above where it was: the floor hides whatever lies lower.
 */
private fun aboveFloor(d: Vector3, up: Vector3): Vector3 {
    val n = d.normalize()
    val lowest = -Math.toRadians(GUIDE_FLOOR_DEG.toDouble()).toFloat()
    if (Vector3.dot(n, up) >= sin(lowest)) return n
    var level = n - up * Vector3.dot(n, up)
    // Straight down has no bearing: any will do.
    if (level.length() < 1e-4f) level = tangents(up).first
    return (level.normalize() * cos(lowest) + up * sin(lowest)).normalize()
}

/**
 * Turns the guide towards [goal] if it has moved off the end of the leg it is on — the sky dragged
 * while the constellation lies under the floor, so the edge it waits at shifts — setting off from
 * where it is, at the speed it has.
 */
private fun GuideStarComponent.headFor(goal: Vector3, up: Vector3) {
    if (Vector3.angle(goal, to) > REPLAN_DEG) setLeg(base, goal, up, keepSpeed = true)
}

/** Puts the head where the leg has it, with its float on top. */
private fun GuideStarComponent.moveHead(dt: Float) {
    base = pathAt(distance)
    head = drift(base, GUIDE_HOLD_RADIUS_DEG, GUIDE_HOLD_SPEED, dt)
}

/** The room's up in this pivot's frame, which the sky's turn tilts: for keeping the flight above the floor. */
internal fun Entity.roomUp() =
    (convertPositionFrom(Vector3.UP, null) - convertPositionFrom(Vector3.ZERO, null)).normalize()

/** Grows the guide a step of [dt] seconds in, after appearing. */
private fun GuideStarComponent.grow(dt: Float) {
    presence = (presence + dt / APPEAR_SECONDS).coerceAtMost(1f)
}

/** Counts how long the head has been left behind, [offView] degrees off; true once it is too long. */
private fun GuideStarComponent.lost(offView: Float, dt: Float): Boolean {
    unseen = if (offView > GUIDE_LEFT_BEHIND_DEG) unseen + dt else 0f
    return unseen >= GUIDE_RETURN_AFTER_SECONDS
}

/**
 * How much of its cruise the guide may go at, 1..0, with its head [offView] degrees from the centre
 * of the user's view: all of it within [GUIDE_FULL_SPEED_DEG], none past [GUIDE_STOP_DEG], easing
 * in between.
 */
private fun followedBy(offView: Float): Float {
    val t = ((GUIDE_STOP_DEG - offView) / (GUIDE_STOP_DEG - GUIDE_FULL_SPEED_DEG)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** How far the guide is from moving at its full speed, 1 (stopped) .. 0. */
private fun GuideStarComponent.stillness() = 1f - (speed / cruise).coerceIn(0f, 1f)

private fun GuideStarComponent.enter(next: GuidePhase) {
    phase = next
    elapsed = 0f
}

/** Fades the guide a step of [dt] seconds away, where it stands; true once it is gone. */
private fun GuideStarComponent.fadeOut(dt: Float): Boolean {
    if (!root.enabled) return true
    presence = (presence - dt / LEAVE_SECONDS).coerceAtLeast(0f)
    if (presence <= 0f) {
        root.enabled = false
        voice?.stopLoop()
    }
    return !root.enabled
}

/**
 * Appears at [start], in the user's line of sight, and sets off towards [goal], both in the pivot's
 * frame, where the room's [up] is given too. If it is still fading from a previous pick, it carries
 * on from there instead.
 */
private fun GuideStarComponent.appear(start: Vector3, goal: Vector3, up: Vector3) {
    if (!root.enabled) {
        presence = 0f
        root.enabled = true
        voice?.start()
        clock = 0f
        driftPhase = 0f
        driftSpeed = GUIDE_HOLD_SPEED
        driftRadius = GUIDE_HOLD_RADIUS_DEG
        history.clear()
        speed = 0f
        setLeg(start, goal, up, keepSpeed = false)
        moveHead(0f)
        // The first time, it shows itself before leading the way, swelling once it has grown in.
        if (!introduced) {
            introduced = true
            startBeckon(FIRST_BECKON_SECONDS, pulseDelay = APPEAR_SECONDS, call = false)
            return
        }
    } else {
        setLeg(base, goal, up, keepSpeed = true)
    }
    unseen = 0f
    enter(GuidePhase.Guiding)
    moveHead(0f)
}

/**
 * Flutters in front of the user for [seconds] before leading off: it swells after [pulseDelay]
 * seconds and, if [call], sounds its call again.
 */
private fun GuideStarComponent.startBeckon(seconds: Float, pulseDelay: Float, call: Boolean = true) {
    beckonFor = seconds
    pulseAge = -pulseDelay
    speed = 0f
    unseen = 0f
    if (call) voice?.call()
    enter(GuidePhase.Beckoning)
}

/**
 * Where it flutters while beckoning: [BECKON_ABOVE_DEG] over the centre of the user's view
 * ([ahead]), clear of the panels in front of them, which hide the sky behind them; never under
 * the floor.
 */
private fun beckonSpot(ahead: Vector3, up: Vector3): Vector3 {
    val look = ahead.normalize()
    val right = Vector3.cross(look, up)
    if (right.length() < 1e-4f) return aboveFloor(look, up)
    val raised = Quat(right.normalize(), Math.toRadians(BECKON_ABOVE_DEG.toDouble()).toFloat()).rotateVector(look)
    return aboveFloor(raised, up)
}

/**
 * A step of [dt] seconds of beckoning: its place eases after [spot] (a direction from the pivot),
 * so it keeps in front of the user as they look about, and it flutters about it, wider and
 * livelier than on the way.
 */
private fun GuideStarComponent.beckon(spot: Vector3, dt: Float) {
    val k = 1f - exp(-dt / BECKON_FOLLOW_SECONDS)
    val from = base.normalize()
    base = (from + (spot.normalize() - from) * k).normalize() * radius
    head = drift(base, BECKON_RADIUS_DEG, BECKON_SPEED, dt)
}

/**
 * Comes back, quickly, to the middle of where the user looks now, [ahead]; it beckons once there
 * (see the Returning phase).
 */
private fun GuideStarComponent.comeBack(ahead: Vector3, up: Vector3) {
    setLeg(base, beckonSpot(ahead, up), up, keepSpeed = true, speedFactor = GUIDE_RETURN_SPEED_FACTOR)
    unseen = 0f
    enter(GuidePhase.Returning)
}

/**
 * A new leg, from [start] to [end] (points or directions in the pivot's frame), by the way round
 * that keeps above the floor. [keepSpeed] carries the current speed into it, up to its own cruise.
 */
private fun GuideStarComponent.setLeg(start: Vector3, end: Vector3, up: Vector3, keepSpeed: Boolean, speedFactor: Float = 1f) {
    from = start.normalize()
    to = end.normalize()
    chooseArc(up)
    val degrees = Math.toDegrees(sweep.toDouble()).toFloat()
    // As fast as the old timed flight's average, a little more to make up for speeding up and slowing down.
    val seconds = (degrees / GUIDE_DEGREES_PER_SECOND).coerceIn(GUIDE_MIN_SECONDS, GUIDE_MAX_SECONDS)
    cruise = (sweep / seconds * GUIDE_CRUISE_FACTOR * speedFactor).coerceAtLeast(1e-3f)
    waves = (degrees / GUIDE_WAVE_LENGTH_DEG).coerceAtLeast(1f)
    weave = Math.toRadians(minOf(GUIDE_WAVE_AMPLITUDE_DEG, degrees * GUIDE_WAVE_MAX_FRACTION).toDouble()).toFloat()
    distance = 0f
    speed = if (keepSpeed) speed.coerceAtMost(cruise) else 0f
}

/**
 * Moves the head a step of [dt] seconds along the leg, at [eagerness] (0..1) of its cruise: easing
 * towards that speed rather than jumping to it, and slowing in time to stop at the leg's end. True
 * once there.
 */
private fun GuideStarComponent.fly(dt: Float, eagerness: Float): Boolean {
    val remaining = sweep - distance
    if (remaining <= ARRIVE_RADIANS) {
        distance = sweep
        speed = 0f
        return true
    }
    speed += (cruise * eagerness - speed) * (1f - exp(-dt / GUIDE_SPEED_EASE_SECONDS))
    // No faster than lets it brake to a stop right at the end.
    speed = minOf(speed, sqrt(2f * cruise / GUIDE_LANDING_SECONDS * remaining))
    distance = (distance + speed * dt).coerceAtMost(sweep)
    return false
}

/**
 * Records where the head is, keeps the voice on it, louder the faster it flies, and lays the wisp:
 * its head at the head, facing the user and turned along the flight, and its trail along where the
 * head has been; the shaders do the rest.
 */
private fun GuideStarComponent.animate(dt: Float) {
    clock += dt
    history.add(clock, head)
    val motion = 1f - stillness()
    voice?.let { v ->
        v.entity.components[TransformComponent::class.java]?.setPosition(head)
        v.loop(presence * (LOOP_RESTING_LEVEL + (1f - LOOP_RESTING_LEVEL) * motion))
    }
    // The way it goes, smoothed, so the head does not shiver with the float.
    history.at(clock - HEADING_LOOKBACK_SECONDS)?.let { past ->
        val d = head - past
        if (d.length() > 1e-4f) heading = (heading + (d.normalize() - heading) * HEADING_EASE).normalize()
    }
    // Its swell as it calls the user: up and back down once.
    val swell = if (pulseAge in 0f..PULSE_SECONDS) sin(PI.toFloat() * pulseAge / PULSE_SECONDS) else 0f
    pulseAge += dt
    val size = degToMeters(AURORA_HEAD_DEG) * (HEAD_GROW + (1f - HEAD_GROW) * presence) * (1f + PULSE_GROW * swell)
    aurora.head.placeFacing(head, eye, heading, size)
    aurora.setPresence(presence)

    val points = ArrayList<Vector3>(TRAIL_SAMPLES)
    var last = head
    for (i in 0 until TRAIL_SAMPLES) {
        val p = if (i == 0) head else history.at(clock - AURORA_TRAIL_SECONDS * i / (TRAIL_SAMPLES - 1)) ?: last
        points += p
        last = p
    }
    val (model, bounds) = ribbon(points, degToMeters(AURORA_TRAIL_WIDTH_DEG), eye)
    aurora.rebuildTrail(model, bounds)
}

/**
 * Where on the leg the head is, [along] radians in: on its way round the sphere, weaving from side
 * to side of it [GuideStarComponent.waves] times — widest midway, none at either end, so it leaves
 * where it started and lands where it is headed exactly.
 */
private fun GuideStarComponent.pathAt(along: Float): Vector3 {
    val e = if (sweep > 0f) (along / sweep).coerceIn(0f, 1f) else 1f
    val onPath = Quat(axis, along).rotateVector(from)
    // The axis is square to the path at every point of it, so turning towards it steps sideways.
    val side = weave * sin(2f * PI.toFloat() * waves * e) * sin(PI.toFloat() * e)
    return (onPath * cos(side) + axis * sin(side)) * radius
}

/**
 * Picks which way round the great circle through [from] and [to] the flight goes. The short way,
 * unless it dips under the floor — lower than [GUIDE_FLOOR_DEG] below the horizon and than both
 * ends — while the long way does not dip as far: the part of the circle under the floor is one
 * stretch, so when the short way holds it, the long way stays above. Both ends are never lower
 * than the floor ([aboveFloor]), so one way or the other keeps above it.
 */
private fun GuideStarComponent.chooseArc(up: Vector3) {
    val shortSweep = Math.toRadians(Vector3.angle(from, to).toDouble()).toFloat()
    var shortAxis = Vector3.cross(from, to)
    // Opposite (or equal) directions have no single circle: go over the top.
    if (shortAxis.length() < 1e-4f) shortAxis = Vector3.cross(from, up)
    if (shortAxis.length() < 1e-4f) shortAxis = Vector3.cross(from, Vector3(1f, 0f, 0f))
    shortAxis = shortAxis.normalize()
    axis = shortAxis
    sweep = shortSweep

    val floor = minOf(-GUIDE_FLOOR_DEG, elevationDeg(from, up), elevationDeg(to, up)) - 1f
    val shortLow = lowestDeg(shortAxis, shortSweep, up)
    if (shortLow >= floor) return
    val longAxis = -shortAxis
    val longSweep = 2f * PI.toFloat() - shortSweep
    if (lowestDeg(longAxis, longSweep, up) > shortLow) {
        axis = longAxis
        sweep = longSweep
    }
}

/** The lowest elevation, in degrees, the flight from [GuideStarComponent.from] about [axis] by [sweep] passes. */
private fun GuideStarComponent.lowestDeg(axis: Vector3, sweep: Float, up: Vector3): Float =
    (0..ARC_SAMPLES).minOf { i -> elevationDeg(Quat(axis, sweep * i / ARC_SAMPLES).rotateVector(from), up) }

/** How far above the horizon the unit direction [d] points, in degrees. */
internal fun elevationDeg(d: Vector3, up: Vector3) =
    Math.toDegrees(asin(Vector3.dot(d, up).coerceIn(-1f, 1f).toDouble())).toFloat()

/**
 * [centre] moved off by the head's float, a step of [dt] seconds on: a drift that never quite
 * repeats (two sines of unrelated frequencies on each axis), up to [radiusDeg] away, at [pace] (1 is
 * the path's own pace). Its phase only ever moves on, by the pace eased towards [pace], so changing
 * the radius or the pace never makes it jump or stall.
 */
private fun GuideStarComponent.drift(centre: Vector3, radiusDeg: Float, pace: Float, dt: Float): Vector3 {
    val ease = 1f - exp(-dt / GUIDE_FLOAT_EASE_SECONDS)
    driftSpeed += (pace - driftSpeed) * ease
    driftRadius += (radiusDeg - driftRadius) * ease
    driftPhase += driftSpeed * dt
    if (driftRadius <= 0f) return centre
    val (u, v) = tangents(centre)
    val s = driftPhase
    val x = sin(0.53f * s) + 0.5f * sin(1.37f * s + 1.1f)
    val y = sin(0.71f * s) + 0.5f * sin(1.13f * s + 2.3f)
    // Both sums stay within ±1.5.
    return centre + (u * x + v * y) * (degToMeters(driftRadius) / 1.5f)
}

/** The world length, at the guide's distance, of an arc of [degrees] (small, so a straight line will do). */
private fun GuideStarComponent.degToMeters(degrees: Float) = angularSize(degrees, radius)

/** Two unit directions across the sky at [point], at right angles to it and to each other. */
internal fun tangents(point: Vector3): Pair<Vector3, Vector3> {
    val n = point.normalize()
    var u = Vector3.cross(n, Vector3.UP)
    if (u.length() < 1e-4f) u = Vector3.cross(n, Vector3(1f, 0f, 0f))
    u = u.normalize()
    return u to Vector3.cross(n, u).normalize()
}

/**
 * The lowest the guide goes, in degrees below the horizon: it never heads for anything lower, and
 * its flight goes the other way round rather than dip under it. The platform (25 m across, 1.5 m
 * under the eyes) hides the sky below about 7°; this keeps the guide clear of its rim.
 */
private const val GUIDE_FLOOR_DEG = 4f

/** How far, in degrees, where it is headed may move before it changes course. */
private const val REPLAN_DEG = 0.5f

/** Points checked along each way round when choosing between them. */
private const val ARC_SAMPLES = 48

/** Just inside where the figures are drawn, so the guide passes in front of them. */
private const val GUIDE_RADIUS_FACTOR = 0.96f

/**
 * The flight's speed: a leg of sky flown at [GUIDE_DEGREES_PER_SECOND] would take
 * [GUIDE_MIN_SECONDS]..[GUIDE_MAX_SECONDS], and the guide cruises [GUIDE_CRUISE_FACTOR] times that
 * fast, since it spends part of each leg speeding up and slowing down. It comes back to the user
 * [GUIDE_RETURN_SPEED_FACTOR] times faster still.
 */
private const val GUIDE_DEGREES_PER_SECOND = 20f
private const val GUIDE_MIN_SECONDS = 1.5f
private const val GUIDE_MAX_SECONDS = 4.5f
private const val GUIDE_CRUISE_FACTOR = 1.3f
private const val GUIDE_RETURN_SPEED_FACTOR = 2.2f

/**
 * How gently its speed follows the user's eyes: about this many seconds to get two thirds of the way
 * to a new speed. Higher is softer and lazier, lower snappier.
 */
private const val GUIDE_SPEED_EASE_SECONDS = 0.45f

/** How long, in seconds, it takes to brake from its cruise to a stop at the end of a leg. */
private const val GUIDE_LANDING_SECONDS = 0.8f

/**
 * Its float on the way, which never stops: how far, as an angle of sky, it strays from its path, and
 * at what pace (as [IDLE_SPEED]). Once it arrives, both ease out to [IDLE_RADIUS_DEG] and [IDLE_SPEED].
 */
private const val GUIDE_HOLD_RADIUS_DEG = 2f
private const val GUIDE_HOLD_SPEED = 2.5f

/** Close enough to a leg's end to count as there. */
private const val ARRIVE_RADIANS = 1e-3f

/**
 * The head's history: a sample at most every [HISTORY_STEP_SECONDS], [HISTORY_SIZE] of them, which
 * must cover [AURORA_TRAIL_SECONDS].
 */
private const val HISTORY_STEP_SECONDS = 1f / 120f
private const val HISTORY_SIZE = 260

/**
 * The wisp's head turns along the way the head went this long ago, easing [HEADING_EASE] of
 * the way there each frame; it starts [HEAD_GROW] of its size and grows to full as it appears.
 */
private const val HEADING_LOOKBACK_SECONDS = 0.12f
private const val HEADING_EASE = 0.15f
private const val HEAD_GROW = 0.4f

/** The voice's loop while the guide waits or rests, as a share of its level in full flight. */
private const val LOOP_RESTING_LEVEL = 0.45f

/**
 * The flight's weave: it swings this far to either side of its way (degrees of sky, at its widest),
 * but no more than [GUIDE_WAVE_MAX_FRACTION] of the way's length, once every
 * [GUIDE_WAVE_LENGTH_DEG] of the way and at least once. 0 flies straight.
 */
private const val GUIDE_WAVE_AMPLITUDE_DEG = 6f
private const val GUIDE_WAVE_MAX_FRACTION = 0.15f
private const val GUIDE_WAVE_LENGTH_DEG = 50f

/** How far, as an angle of sky, it floats from the constellation's centre once arrived. */
private const val IDLE_RADIUS_DEG = 8.0f

/**
 * How gently its float changes, between the quick, small one on the way and the wide, calm one
 * about the constellation: about this many seconds to get two thirds of the way.
 */
private const val GUIDE_FLOAT_EASE_SECONDS = 0.6f

/** How fast it drifts along that path: 1 is the path's own pace; lower is slower and calmer. */
private const val IDLE_SPEED = 1f

/**
 * Its beckon: how far over the centre of the user's view it flutters, how quickly it keeps up with
 * their look (seconds to get two thirds of the way), and its flutter, wider and livelier than on the
 * way ([GUIDE_HOLD_RADIUS_DEG], [GUIDE_HOLD_SPEED]).
 */
private const val BECKON_ABOVE_DEG = 12f
private const val BECKON_FOLLOW_SECONDS = 0.35f
private const val BECKON_RADIUS_DEG = 3f
private const val BECKON_SPEED = 3.5f

/** Its swell as it calls the user: this much bigger at the top of it, over this many seconds. */
private const val PULSE_GROW = 0.7f
private const val PULSE_SECONDS = 0.8f

/** Growing in as it sets off, and shrinking away once it is no longer needed. */
private const val APPEAR_SECONDS = 0.25f
private const val LEAVE_SECONDS = 1.2f
