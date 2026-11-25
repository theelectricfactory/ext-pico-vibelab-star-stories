package com.pico.theelectricfactory.vibelab.content.sky

import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/*
 * The reveal and the dissolve of a constellation figure, run per frame by [FigureAnimationSystem].
 *
 * Reveal, in seconds from its start:
 *   0 … 0.5     the stars swell into place, one after another, slightly overshooting;
 *   0.4 …       the lines grow star to star, each with a soft fading tip ([FigureTip]), and
 *               each star pulses as a line reaches it. Every tip moves at the same speed, which
 *               eases in, cruises and eases out over the figure's whole run ([DrawProfile]). With
 *               [LINES_AS_WAVE] they follow the figure's [WavePlan] (one stroke from an end, or
 *               a wave from the busiest star, branches slightly out of step); otherwise one
 *               segment after another, line after line;
 *   end … +0.5  a soft swell over the whole figure, then [FigureAnimationComponent.onRevealed];
 *   end … +1.0  the illustration, if any, glows in behind the lines and settles at [ART_OPACITY].
 * Dissolve: the figure fades out while specks burst from its stars and drift away, then it is
 * disabled and put back to full size, ready for the next reveal.
 *
 * Compose only starts these ([reveal], [dissolve]); the animation itself never goes through it.
 */

internal enum class FigureMode { Idle, Revealing, Dissolving }

internal class FigureAnimationComponent : Component() {
    lateinit var figure: ConstellationFigure
    var mode = FigureMode.Idle
    var elapsed = 0f

    /** Called once when a reveal finishes, on the main thread. */
    var onRevealed: (() -> Unit)? = null

    /** How far the lines have been drawn over time, for the current reveal. */
    var lines = DrawProfile(0f)

    /** When a line first reached each star, for its arrival pulse; negative if not yet. */
    var pulseAt = FloatArray(0)

    var specks: Entity? = null
    var speckVelocities: List<Pair<Entity, Vector3>> = emptyList()
}

/** Starts (or restarts) [figure]'s reveal. The figure must already be in the scene. */
internal fun reveal(figure: ConstellationFigure, onRevealed: (() -> Unit)? = null) {
    val anim = figure.animation()
    anim.clearSpecks()
    anim.mode = FigureMode.Revealing
    anim.elapsed = 0f
    anim.onRevealed = onRevealed
    anim.lines = DrawProfile(figure.wave.distance)
    anim.pulseAt = FloatArray(figure.stars.size) { -1f }
    figure.root.components[OpacityControllerComponent::class.java]?.opacity = 1f
    figure.art?.setArtOpacity(0f)
    figure.stars.forEach { it.scaleTo(0f) }
    figure.segments.forEach { it.drawTo(0f) }
    figure.tips.forEach { it.entity.enabled = false }
    figure.root.enabled = true
}

/** Fades [figure] out in a burst of specks. Does nothing if it is not showing. */
internal fun dissolve(figure: ConstellationFigure) {
    if (!figure.root.enabled) return
    val anim = figure.animation()
    anim.mode = FigureMode.Dissolving
    anim.elapsed = 0f
    anim.onRevealed = null
    figure.tips.forEach { it.entity.enabled = false }
    val group = Entity()
    val velocities = mutableListOf<Pair<Entity, Vector3>>()
    val size = angularSize(SPECK_SIZE_DEG, figure.starPositions.firstOrNull()?.length() ?: 30f) / 2f
    val perStar = (MAX_SPECKS / figure.starPositions.size.coerceAtLeast(1)).coerceIn(SPECKS_PER_STAR_MIN, SPECKS_PER_STAR_MAX)
    // Fresh resources per burst: destroying the specks afterwards releases them with it, so a
    // mesh shared across bursts would be closed by the time the next one needs it.
    val speckMesh = MeshResource.createSphere(1f)
    val speckMaterial = unlit(SPECK_COLOR)
    for (p in figure.starPositions) {
        repeat(perStar) {
            val speck = ModelEntity(speckMesh, speckMaterial)
            speck.components[TransformComponent::class.java]?.apply {
                setPosition(p)
                setScaleVector(Vector3(size * (SPECK_SIZE_MIN + Random.nextFloat() * (SPECK_SIZE_MAX - SPECK_SIZE_MIN))))
            }
            group.addChild(speck)
            val v = Vector3(Random.nextFloat() - 0.5f, Random.nextFloat() - 0.5f, Random.nextFloat() - 0.5f)
            velocities += speck to v.normalize() * (SPECK_SPEED * (0.4f + Random.nextFloat()))
        }
    }
    figure.root.addChild(group)
    anim.specks = group
    anim.speckVelocities = velocities
}

private fun ConstellationFigure.animation(): FigureAnimationComponent =
    root.components[FigureAnimationComponent::class.java]
        ?: FigureAnimationComponent().also {
            it.figure = this
            root.components.set(it)
        }

private fun FigureAnimationComponent.clearSpecks() {
    specks?.let {
        it.removeFromParent()
        it.destroy(true)
    }
    specks = null
    speckVelocities = emptyList()
}

internal class FigureAnimationSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val dt = context.deltaTime
        val figures =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(FigureAnimationComponent::class.java))
        for (entity in figures) {
            val anim = entity.components[FigureAnimationComponent::class.java] ?: continue
            when (anim.mode) {
                FigureMode.Revealing -> {
                    anim.elapsed += dt
                    stepReveal(anim)
                }
                FigureMode.Dissolving -> {
                    anim.elapsed += dt
                    stepDissolve(anim, dt)
                }
                FigureMode.Idle -> Unit
            }
        }
    }

    private fun stepReveal(anim: FigureAnimationComponent) {
        val f = anim.figure
        val t = anim.elapsed
        val linesStart = STARS_IN_SECONDS * 0.8f
        val linesEnd = linesStart + anim.lines.seconds
        val drawn = anim.lines.distanceAt(t - linesStart)
        // Once the run is over every segment is whole. Without this, float rounding can leave the
        // last segment at u = 0.99999: its solid bar stops a tip's length short of its star, and
        // the tip that covered the gap is hidden when the reveal ends.
        val linesDone = t >= linesEnd

        // Segments, each one being drawn led by a soft tip.
        var tips = 0
        for ((i, segment) in f.segments.withIndex()) {
            val reversed = f.wave.reversed[i]
            val length = f.wave.lengths[i]
            val past = drawn - f.wave.start[i]
            val u =
                when {
                    linesDone -> 1f
                    length > 0f -> (past / length).coerceIn(0f, 1f)
                    else -> if (past >= 0f) 1f else 0f
                }
            val tip = if (u > 0f && u < 1f && tips < f.tips.size) f.tips[tips++] else null
            segment.drawTo(u, reversed, tip)
            val arrival = if (reversed) segment.fromStar else segment.toStar
            if (u >= 1f && anim.pulseAt[arrival] < 0f) anim.pulseAt[arrival] = t
        }
        f.tips.forEachIndexed { k, tip -> tip.entity.enabled = k < tips }

        // Stars: staggered swell, then an arrival pulse, then the closing swell.
        for ((i, star) in f.stars.withIndex()) {
            val delay = (i * STAR_STAGGER).coerceAtMost(STARS_IN_SECONDS * 0.6f)
            val u = ((t - delay) / (STARS_IN_SECONDS - delay).coerceAtLeast(0.1f)).coerceIn(0f, 1f)
            var scale = easeOutBack(u)
            val pulse = anim.pulseAt[i]
            if (pulse >= 0f) scale += PULSE * exp(-(t - pulse) * 9f)
            if (t > linesEnd) scale += FINAL_SWELL * sin(PI.toFloat() * ((t - linesEnd) / FINAL_SECONDS).coerceIn(0f, 1f))
            star.scaleTo(scale)
        }

        // The illustration: a glow that rises past its resting level and settles back.
        f.art?.let { art ->
            val u = ((t - linesEnd) / ART_SECONDS).coerceIn(0f, 1f)
            art.setArtOpacity(ART_OPACITY * u * u * (3 - 2 * u) + ART_GLOW * sin(PI.toFloat() * u))
        }

        if (t >= linesEnd + FINAL_SECONDS && anim.onRevealed != null) {
            f.stars.forEach { it.scaleTo(1f) }
            f.tips.forEach { it.entity.enabled = false }
            val done = anim.onRevealed
            anim.onRevealed = null
            done?.invoke()
        }
        if (t >= linesEnd + maxOf(FINAL_SECONDS, if (f.art != null) ART_SECONDS else 0f)) {
            anim.mode = FigureMode.Idle
            f.stars.forEach { it.scaleTo(1f) }
            f.tips.forEach { it.entity.enabled = false }
            f.art?.setArtOpacity(ART_OPACITY)
        }
    }

    private fun stepDissolve(anim: FigureAnimationComponent, dt: Float) {
        val f = anim.figure
        val u = (anim.elapsed / DISSOLVE_SECONDS).coerceIn(0f, 1f)
        f.root.components[OpacityControllerComponent::class.java]?.opacity = 1f - u * u * (3 - 2 * u)
        // The figure itself shrinks away a little faster than the specks fade.
        val shrink = (1f - u * 1.6f).coerceAtLeast(0f)
        f.stars.forEach { it.scaleTo(shrink) }
        // A burst: fast at first, slowing as it spreads.
        val drag = exp(-SPECK_DRAG * anim.elapsed)
        for ((speck, v) in anim.speckVelocities) {
            val tr = speck.components[TransformComponent::class.java] ?: continue
            tr.setPosition(tr.position + v * (dt * drag))
        }
        if (u >= 1f) {
            anim.mode = FigureMode.Idle
            anim.clearSpecks()
            f.releaseArt()
            f.root.enabled = false
            f.root.components[OpacityControllerComponent::class.java]?.opacity = 1f
            f.stars.forEach { it.scaleTo(1f) }
            f.segments.forEach { it.drawTo(1f) }
        }
    }
}

/**
 * How far the lines have been drawn, in degrees, [seconds] into drawing a run of [distance]
 * degrees: a trapezoid of speed — up at [LINES_ACCEL] to a cruise of [distance] /
 * [LINES_REFERENCE_SECONDS] (within [LINES_MIN_SPEED]..[LINES_MAX_SPEED]), then down at the same
 * rate to stop at [distance]. A run too short for the cruise peaks halfway instead (a triangle).
 */
internal class DrawProfile(
    val distance: Float,
    private val accel: Float = LINES_ACCEL,
    cruise: Float = (distance / LINES_REFERENCE_SECONDS).coerceIn(LINES_MIN_SPEED, LINES_MAX_SPEED),
) {
    /** The top speed actually reached: the cruise, or less on a run too short for it. */
    val peak = minOf(cruise, kotlin.math.sqrt(accel * distance))
    private val rampSeconds = peak / accel
    private val rampDistance = peak * rampSeconds / 2f
    private val cruiseSeconds = if (peak > 0f) (distance - 2f * rampDistance) / peak else 0f

    /** How long the whole run takes. */
    val seconds = 2f * rampSeconds + cruiseSeconds

    fun distanceAt(seconds: Float): Float {
        val t = seconds.coerceIn(0f, this.seconds)
        return when {
            t <= rampSeconds -> accel * t * t / 2f
            t <= rampSeconds + cruiseSeconds -> rampDistance + peak * (t - rampSeconds)
            else -> {
                val left = this.seconds - t
                distance - accel * left * left / 2f
            }
        }
    }
}

/** Sets the illustration's own opacity (the figure's root multiplies it), cancelling any fade. */
private fun Entity.setArtOpacity(value: Float) {
    components[FadeComponent::class.java]?.active = false
    components[OpacityControllerComponent::class.java]?.opacity = value
}

/** A quick overshoot and settle, 0 → 1. */
private fun easeOutBack(u: Float): Float {
    val c = 1.9f
    val x = u - 1f
    return 1f + (c + 1f) * x * x * x + c * x * x
}

private val SPECK_COLOR = Color4(0.85f, 0.9f, 1f, 0.9f)

/**
 * How the lines are drawn: true follows the figure's [WavePlan] — one stroke from an end for a
 * line or a loop, a wave from the busiest star for a branching figure; false draws one segment
 * after another, line after line.
 */
internal const val LINES_AS_WAVE = true

/**
 * How out of step the branches leaving one star are, as distance along the lines: the n-th leaves
 * once the first has drawn n × [WAVE_SIBLING_DELAY_DEG] degrees, plus a random 0..[WAVE_JITTER_DEG].
 * 0 and 0 move them in lockstep.
 */
internal const val WAVE_SIBLING_DELAY_DEG = 1.5f
internal const val WAVE_JITTER_DEG = 0.8f

/*
 * The speed the lines are drawn at, in degrees of sky per second, shared by every tip ([DrawProfile]):
 * it builds up at [LINES_ACCEL] (deg/s²), cruises, and slows down at the same rate to stop as the
 * last line ends. The acceleration is the same for every figure; the cruising speed grows with
 * the figure's run — as if covering it in [LINES_REFERENCE_SECONDS] — within
 * [LINES_MIN_SPEED]..[LINES_MAX_SPEED]. A short figure may not reach it before it must slow down.
 */
private const val LINES_ACCEL = 20f
private const val LINES_MIN_SPEED = 8f
private const val LINES_MAX_SPEED = 25f
private const val LINES_REFERENCE_SECONDS = 2.5f
private const val STARS_IN_SECONDS = 0.5f
private const val STAR_STAGGER = 0.03f
private const val PULSE = 0.7f
private const val FINAL_SWELL = 0.35f
private const val FINAL_SECONDS = 0.5f
internal const val DISSOLVE_SECONDS = 1.6f

/** The illustration's resting opacity: present, but quieter than the stars and lines. */
internal const val ART_OPACITY = 0.45f

/** How far the illustration's glow-in overshoots its resting opacity, and how long it takes. */
private const val ART_GLOW = 0f
internal const val ART_SECONDS = 1.0f
/*
 * The dissolve's burst of specks. Each star throws [SPECKS_PER_STAR_MIN]..[SPECKS_PER_STAR_MAX]
 * specks, [MAX_SPECKS] in all at most, each [SPECK_SIZE_DEG] wide times a random
 * [SPECK_SIZE_MIN]..[SPECK_SIZE_MAX], flying off at up to [SPECK_SPEED] and slowing by [SPECK_DRAG].
 * They fade with the figure, over [DISSOLVE_SECONDS].
 */
private const val MAX_SPECKS = 220
private const val SPECKS_PER_STAR_MIN = 6
private const val SPECKS_PER_STAR_MAX = 14

/** A speck's width, as an angle seen from the centre of the sky. */
private const val SPECK_SIZE_DEG = 0.1f
private const val SPECK_SIZE_MIN = 0.3f
private const val SPECK_SIZE_MAX = 1.2f

/** Starting speed, meters per second at ~30 m: about 7°/s; each speck gets 40–140 % of it. */
private const val SPECK_SPEED = 1.9f

/** How fast the burst slows: its speed falls to 1/e every 1/[SPECK_DRAG] seconds. */
private const val SPECK_DRAG = 1.2f
