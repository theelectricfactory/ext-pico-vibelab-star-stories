package com.pico.theelectricfactory.vibelab.content.sky

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.acos
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

/**
 * A constellation's figure, built in code from its data: thin glowing bars from star to star, a
 * haloed dot on every star, and the soft tips that lead the bars as the reveal draws them (see
 * FigureAnimation.kt). Code-owned rather than Editor-authored because it is generated from 88 sets
 * of coordinates.
 *
 * The figure is meant to be a child of `SkyPivot`, whose frame is the celestial one, so it turns
 * with the stars. Everything sits just inside the sky sphere (the `radius` it is built for) so the
 * texture never hides it, and sizes are given as angles so they read the same at any radius.
 *
 * Hierarchy: `Figure_<id>` (opacity controller) → `Lines` → one bar per segment
 *                                              → `Stars` → one dot + halo per star
 *                                              → one [FigureTip] per branch drawn at once ([WavePlan])
 * Built at full size; the reveal shrinks everything to nothing first and grows it back in order.
 */
internal class ConstellationFigure(
    val constellation: Constellation,
    val root: Entity,
    /** In drawing order: each line's segments, line after line. */
    val segments: List<FigureSegment>,
    /** One per distinct star, same order as [Constellation.stars]. */
    val stars: List<FigureStar>,
    /** Enough tips for every branch the wave draws at once ([WavePlan.maxParallel]); at least one. */
    val tips: List<FigureTip>,
    /** Where along the reveal each segment is drawn, and from which end. */
    val wave: WavePlan,
    /** Where the speck burst of a dissolve starts: every star's position. */
    val starPositions: List<Vector3>,
) {
    /** The illustration behind the lines (FigureArt.kt), once loaded; null if there is none. */
    var art: Entity? = null
        private set

    /**
     * Adds the illustration, which loads after the figure is built. It joins the reveal under way,
     * or fades in at once if the figure is already showing.
     */
    fun attachArt(entity: Entity) {
        art = entity
        root.addChild(entity)
        val anim = root.components[FigureAnimationComponent::class.java]
        if (root.enabled && (anim == null || anim.mode == FigureMode.Idle)) entity.fadeTo(ART_OPACITY, ART_SECONDS)
    }

    /**
     * Drops the illustration and frees its texture and mesh (≈1 MB each), so only the figures on
     * show hold one; showing the figure again loads it anew.
     */
    fun releaseArt() {
        art?.let {
            it.removeFromParent()
            it.destroy(true)
        }
        art = null
    }
}

/** One bar, from the star at [from] to the star at [to] (index [toStar] in the figure's stars). */
internal class FigureSegment(
    val entity: Entity,
    val from: Vector3,
    val to: Vector3,
    val width: Float,
    val toStar: Int,
    val fromStar: Int,
) {
    val length = (to - from).length()

    /**
     * Shows the bar drawn for [fraction] (0..1) of its length: from [from], or from [to] when
     * [reversed]. While it is being drawn, [tip] (if given) softens its leading end: the solid bar
     * stops short of the drawn length and the tip fades out over the rest.
     */
    fun drawTo(fraction: Float, reversed: Boolean = false, tip: FigureTip? = null) {
        val f = fraction.coerceIn(0f, 1f)
        val start = if (reversed) to else from
        val dir = (if (reversed) from - to else to - from).normalize()
        val drawn = length * f
        val fade = if (tip != null && f < 1f) minOf(tip.length, drawn) else 0f
        val solid = drawn - fade
        // The box is symmetric along its axis, so its rotation serves either drawing direction.
        entity.components[TransformComponent::class.java]?.apply {
            setPosition(start + dir * (solid * 0.5f))
            setScaleVector(if (solid > 0f) Vector3(width, width, solid) else Vector3.ZERO)
        }
        tip?.place(start + dir * solid, dir, fade, width)
    }
}

/**
 * The soft leading end of a bar being drawn: [pieces] short boxes in a row, each more transparent
 * than the last, so the line fades out towards its tip instead of ending square. [length] is how
 * long the fade is.
 */
internal class FigureTip(val entity: Entity, private val pieces: List<Entity>, val length: Float) {
    /** Lays the fade from [start] along the unit [dir] for [fade], as wide as the bar ([width]). */
    fun place(start: Vector3, dir: Vector3, fade: Float, width: Float) {
        entity.components[TransformComponent::class.java]?.apply {
            setPosition(start)
            quaternion = rotationFromZ(dir)
        }
        val piece = fade / pieces.size
        for ((k, p) in pieces.withIndex()) {
            p.components[TransformComponent::class.java]?.apply {
                setPosition(Vector3(0f, 0f, piece * (k + 0.5f)))
                setScaleVector(if (piece > 0f) Vector3(width, width, piece) else Vector3.ZERO)
            }
        }
    }
}

/** A star's dot and halo, scaled together; [fullScale] is its resting size. */
internal class FigureStar(val entity: Entity, val fullScale: Float) {
    fun scaleTo(factor: Float) {
        entity.components[TransformComponent::class.java]?.setScaleVector(Vector3(fullScale * factor))
    }
}

internal fun buildFigure(constellation: Constellation, radius: Float): ConstellationFigure {
    val root = Entity()
    root.setName("Figure_${constellation.id}")
    root.components.set(OpacityControllerComponent(1f))
    val linesGroup = Entity()
    val starsGroup = Entity()
    root.addChild(linesGroup)
    root.addChild(starsGroup)

    val lineRadius = radius * LINE_RADIUS_FACTOR
    val starRadius = radius * STAR_RADIUS_FACTOR
    val lineWidth = angularSize(LINE_WIDTH_DEG, lineRadius)
    val unitBox = MeshResource.createBox(Vector3(1f, 1f, 1f), 0f)
    val unitSphere = MeshResource.createSphere(1f)
    val lineMaterial = unlit(LINE_COLOR)
    val starMaterial = unlit(STAR_COLOR)
    val haloMaterial = unlit(HALO_COLOR)

    val starIndex = constellation.stars.withIndex().associate { (i, s) -> (s.raDeg to s.decDeg) to i }

    val stars =
        constellation.stars.map { star ->
            val group = Entity()
            group.components[TransformComponent::class.java]?.setPosition(position(star, starRadius))
            group.addChild(ModelEntity(unitSphere, starMaterial))
            group.addChild(
                ModelEntity(unitSphere, haloMaterial).apply {
                    components[TransformComponent::class.java]?.setScaleVector(Vector3(HALO_SCALE))
                }
            )
            starsGroup.addChild(group)
            FigureStar(group, angularSize(starSizeDeg(star.magnitude), starRadius) / 2f).also { it.scaleTo(1f) }
        }

    val segments = mutableListOf<FigureSegment>()
    for (line in constellation.lines) {
        for ((a, b) in line.zipWithNext()) {
            val pa = position(a, lineRadius)
            val pb = position(b, lineRadius)
            val bar = ModelEntity(unitBox, lineMaterial)
            // The unit box is stretched along its local +Z from star to star.
            bar.components[TransformComponent::class.java]?.quaternion = rotationFromZ((pb - pa).normalize())
            linesGroup.addChild(bar)
            val segment =
                FigureSegment(
                    bar,
                    pa,
                    pb,
                    lineWidth,
                    toStar = starIndex.getValue(b.raDeg to b.decDeg),
                    fromStar = starIndex.getValue(a.raDeg to a.decDeg),
                )
            segment.drawTo(1f)
            segments += segment
        }
    }

    // Segment lengths as angles of sky: what the reveal's drawing speed is measured in.
    val lengthsDeg = segments.map { Math.toDegrees((it.length / lineRadius).toDouble()).toFloat() }
    val wave =
        if (LINES_AS_WAVE) {
            planWave(
                starCount = stars.size,
                edges = segments.map { it.fromStar to it.toStar },
                magnitudes = constellation.stars.map { it.magnitude },
                lengths = lengthsDeg,
                siblingDelay = WAVE_SIBLING_DELAY_DEG,
                jitter = WAVE_JITTER_DEG,
                seed = constellation.id.hashCode(),
            )
        } else {
            planInOrder(lengthsDeg)
        }
    // The tip's pieces, from the solid bar (most opaque) to the leading edge (nearly clear).
    val tipMaterials =
        List(LINE_TIP_PIECES) { k ->
            val opacity = 1f - (k + 0.5f) / LINE_TIP_PIECES
            unlit(Color4(LINE_COLOR.red, LINE_COLOR.green, LINE_COLOR.blue, LINE_COLOR.alpha * opacity))
        }
    val tips =
        List(maxOf(1, wave.maxParallel)) {
            val tip = Entity()
            val pieces = tipMaterials.map { m -> ModelEntity(unitBox, m).also { tip.addChild(it) } }
            tip.enabled = false
            linesGroup.addChild(tip)
            FigureTip(tip, pieces, angularSize(LINE_TIP_FADE_DEG, lineRadius))
        }

    return ConstellationFigure(
        constellation,
        root,
        segments,
        stars,
        tips,
        wave,
        constellation.stars.map { position(it, starRadius) },
    )
}

/**
 * Where along the reveal, and from which end, each of a figure's segments is drawn. Distances are
 * in degrees of sky: every line's tip advances by the same distance at once (see [DrawProfile]),
 * so a long segment takes longer than a short one.
 *
 * Each separate part of a figure starts at once, from its own first star:
 * - a part drawn in one stroke (a line, or a loop) starts at an end — the brighter one — or, for
 *   a loop, at its brightest star, and runs through it one segment after another, one way round;
 * - a part that branches starts at the star with the most lines (the brightest among equals) and
 *   spreads from there like a wave: when a segment reaches a star, every segment not yet drawn
 *   leaves that star, slightly out of step — the n-th one [siblingDelay] degrees after the first,
 *   in an order shuffled per figure, plus up to [jitter] more — so the branches do not move in
 *   lockstep.
 *
 * Segment i (in the figure's order) starts once the drawing has covered [start]`[i]` degrees and
 * takes [lengths]`[i]` more, drawn from its `toStar` end when [reversed]`[i]`. [distance] is where
 * the last one ends — the wave's longest run, which sets how long the lines take — and
 * [maxParallel] the most segments drawn at once.
 */
internal class WavePlan(
    val start: FloatArray,
    val lengths: FloatArray,
    val reversed: BooleanArray,
    val distance: Float,
    val maxParallel: Int,
)

/**
 * Plans the reveal over [starCount] stars joined by [edges] (from-star, to-star index pairs) of
 * [lengths] degrees (all 1 by default, for counting in segments).
 */
internal fun planWave(
    starCount: Int,
    edges: List<Pair<Int, Int>>,
    magnitudes: List<Double>,
    lengths: List<Float> = List(edges.size) { 1f },
    siblingDelay: Float = 0f,
    jitter: Float = 0f,
    seed: Int = 0,
): WavePlan {
    val random = Random(seed)
    val incident = List(starCount) { mutableListOf<Int>() }
    for ((i, edge) in edges.withIndex()) {
        incident[edge.first] += i
        if (edge.second != edge.first) incident[edge.second] += i
    }
    fun other(edge: Int, star: Int) = edges[edge].let { if (it.first == star) it.second else it.first }

    val start = FloatArray(edges.size)
    val reversed = BooleanArray(edges.size)
    val used = BooleanArray(edges.size)
    val arrival = FloatArray(starCount) { Float.POSITIVE_INFINITY }
    val done = BooleanArray(starCount)
    val brighter = compareByDescending<Int> { magnitudes[it] }

    for (seedStar in 0 until starCount) {
        if (done[seedStar] || incident[seedStar].isEmpty() || arrival[seedStar].isFinite()) continue
        // The part this star belongs to.
        val part = mutableListOf(seedStar)
        val seen = mutableSetOf(seedStar)
        var i = 0
        while (i < part.size) {
            val star = part[i++]
            for (e in incident[star]) if (seen.add(other(e, star))) part += other(e, star)
        }
        val oneStroke = part.all { incident[it].size <= 2 }
        val first =
            if (oneStroke) {
                part.filter { incident[it].size == 1 }.maxWithOrNull(brighter) ?: part.maxWith(brighter)
            } else {
                part.maxWith(compareBy<Int> { incident[it].size }.then(brighter))
            }

        // Earliest arrival first: a star sends its segments off once the first one reaches it.
        val queue = java.util.PriorityQueue<Pair<Float, Int>>(compareBy { it.first })
        arrival[first] = 0f
        queue += 0f to first
        while (queue.isNotEmpty()) {
            val (time, star) = queue.poll()
            if (done[star]) continue
            done[star] = true
            val leaving = incident[star].filter { !used[it] }.shuffled(random)
            // One stroke: only one segment leaves a star, so a loop goes one way round.
            for ((k, e) in (if (oneStroke) leaving.take(1) else leaving).withIndex()) {
                used[e] = true
                reversed[e] = edges[e].second == star && edges[e].first != star
                start[e] = time + if (oneStroke) 0f else k * siblingDelay + random.nextFloat() * jitter
                val next = other(e, star)
                val end = start[e] + lengths[e]
                if (!done[next] && end < arrival[next]) {
                    arrival[next] = end
                    queue += end to next
                }
            }
        }
    }

    val distance = edges.indices.maxOfOrNull { start[it] + lengths[it] } ?: 0f
    // The most segments under way at once: sweep their [start, start + length) intervals.
    val events = edges.indices.flatMap { listOf(start[it] to 1, start[it] + lengths[it] to -1) }.sortedWith(compareBy({ it.first }, { it.second }))
    var running = 0
    var maxParallel = 0
    for ((_, delta) in events) {
        running += delta
        maxParallel = maxOf(maxParallel, running)
    }
    return WavePlan(start, lengths.toFloatArray(), reversed, distance, maxParallel)
}

/**
 * The plain alternative to [planWave]: one segment after another, line after line, each from its
 * own `fromStar`.
 */
internal fun planInOrder(lengths: List<Float>): WavePlan {
    val start = FloatArray(lengths.size)
    var covered = 0f
    for ((i, length) in lengths.withIndex()) {
        start[i] = covered
        covered += length
    }
    return WavePlan(start, lengths.toFloatArray(), BooleanArray(lengths.size), covered, if (lengths.isEmpty()) 0 else 1)
}

/** Bright stars get bigger dots: 0.30° across at magnitude 0 or brighter, 0.12° at 5 or fainter. */
private fun starSizeDeg(magnitude: Double): Float {
    val t = ((5.0 - magnitude) / 5.0).coerceIn(0.0, 1.0).toFloat()
    return 0.12f + (0.30f - 0.12f) * t
}

/** The world size, at [distance], that subtends [degrees]. */
internal fun angularSize(degrees: Float, distance: Float) =
    2f * distance * tan(Math.toRadians(degrees / 2.0).toFloat())

private fun position(star: StarPoint, radius: Float): Vector3 {
    val d = skyDirection(star.raDeg, star.decDeg)
    return Vector3(d.x.toFloat(), d.y.toFloat(), d.z.toFloat()) * radius
}

/** The shortest rotation taking +Z onto the unit vector [to]. */
private fun rotationFromZ(to: Vector3): Quat {
    val dot = to.z.coerceIn(-1f, 1f)
    if (dot > 0.9999f) return Quat.identity()
    if (dot < -0.9999f) return Quat(Vector3(1f, 0f, 0f), Math.PI.toFloat())
    // +Z × to
    val axis = Vector3(-to.y, to.x, 0f)
    return Quat(axis.normalize(), acos(dot))
}

internal fun Vector3.length() = sqrt(x * x + y * y + z * z)

internal fun unlit(color: Color4) =
    UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setBaseColor(color) }

/** Just inside the sky sphere, lines a hair further in than the dots so the dots sit on top. */
private const val LINE_RADIUS_FACTOR = 0.975f
private const val STAR_RADIUS_FACTOR = 0.97f

/** Line thickness, as an angle: thin but legible at ~30 m. */
private const val LINE_WIDTH_DEG = 0.10f

/**
 * The soft end of a line being drawn: it fades out over this angle ahead of the solid line, in
 * [LINE_TIP_PIECES] steps of transparency. Longer reads as a softer, more brush-like stroke.
 */
private const val LINE_TIP_FADE_DEG = 1.2f
private const val LINE_TIP_PIECES = 8

/** The halo's size relative to its star's dot. */
private const val HALO_SCALE = 2.6f

private val LINE_COLOR = Color4(0.80f, 0.86f, 1.0f, 0.85f)
private val STAR_COLOR = Color4(1.0f, 1.0f, 1.0f, 1.0f)
private val HALO_COLOR = Color4(0.75f, 0.85f, 1.0f, 0.22f)
