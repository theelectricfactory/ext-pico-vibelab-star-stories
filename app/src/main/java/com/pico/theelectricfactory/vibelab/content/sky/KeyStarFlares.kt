package com.pico.theelectricfactory.vibelab.content.sky

import android.util.Log
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import com.pico.spatial.core.math.Color3
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/*
 * Flares on a constellation's key stars: the stars its facts panel lists, marked right on the sky
 * in the colours the panel gives them.
 *
 * Their look is one Spatial Editor shader graph, kept in the
 * StarSky scene on the swatch [KEY_STAR_FLARE_NODE] under [KEY_STAR_FX_NODE] (node
 * names are the contract): a white-hot core, a halo in the star's tint, a four-pointed sparkle like
 * the panel's star icon that turns and breathes, and a ripple of colour every few seconds. When a
 * figure has been drawn they ignite one after another, in the panel's order — each fades in with one
 * ripple just like the ones that follow — and they fade with the figure.
 *
 * Each constellation's flares are one mesh, built once, a child of its figure's root (so they turn
 * with the sky and hide with the figure): a quad per key star, tangent to the sky just in front of
 * the figure, [FLARE_DEG] across. Every flare shares the one material; what differs between them
 * (tint, ignition order, a random seed, star or deep-sky object) rides in the quad's uv, packed as
 * the shader expects. The material's inputs `Clock` (seconds since the ignition
 * began) and [PRESENCE] are driven by [KeyStarFlareSystem]; the rest of the motion is the shader's
 * own time. Only one figure shows at a time, so one clock serves them all.
 */

/** The flares' material, taken from the scene's swatch ([takeKeyStarFx]), and what it needs. */
internal class KeyStarFlares(
    private val material: ShaderGraphMaterial,
    /** A constellation's key-star spots, in the panel's order ([KeyStarSpot]); read when first shown. */
    private val spotsOf: (constellationId: String) -> List<KeyStarSpot>,
    /** The panel's tint index (0..[TINTS) − 1) for a constellation's key star, by name. */
    private val tintOf: (constellationId: String, starName: String) -> Int,
    private val radius: Float,
) {
    private val meshes = mutableMapOf<String, Entity>()

    /** Whether the user wants the flares (the facts panel's toggle). */
    private var shown = true

    /** Whether the figure on show has been drawn, so its flares are (or would be) lit. */
    private var lit = false

    /** The animation state, on an entity of its own that [KeyStarFlareSystem] finds. */
    val state = KeyStarFlareComponent().also { it.material = material }

    /**
     * Sets the panel's colours, linear, in its tint order (Orange, Blue, White, Red, Yellow): the
     * shader's `Tint0`..`Tint4`.
     */
    fun setPalette(linear: List<Color3>) {
        linear.take(TINTS).forEachIndexed { i, c -> material.setParameter("Tint$i", c) }
        material.setParameter(STAGGER, IGNITE_STAGGER_SECONDS)
    }

    /**
     * Gives [figure] its flares, if its constellation has key stars, and keeps them dark until
     * [ignite]. Call as the figure's reveal starts.
     */
    fun attach(figure: ConstellationFigure) {
        val id = figure.constellation.id
        if (id !in meshes) {
            val mesh = buildMesh(id) ?: return
            figure.root.addChild(mesh)
            meshes[id] = mesh
        }
        lit = false
        state.hide()
    }

    /** Lights the flares of the figure on show, one after another, unless the user has hidden them. */
    fun ignite() {
        lit = true
        if (shown) state.ignite()
    }

    /** Fades the flares out, with the figure that dissolves. */
    fun fadeOut() {
        lit = false
        state.fadeOut()
    }

    /**
     * Shows or hides the flares at the user's request. Shown again on a drawn figure, they ignite
     * one after another as they did when it was drawn; hidden, they fade out. Remembered for the
     * next figures.
     */
    fun setShown(value: Boolean) {
        if (value == shown) return
        shown = value
        if (!lit) return
        if (value) state.ignite() else state.fadeOut()
    }

    private fun buildMesh(id: String): Entity? {
        val shown = spotsOf(id).filter { it.kind != KeyStarKind.Merged }
        if (shown.isEmpty()) return null
        val positions = ArrayList<Vector3>(shown.size * 4)
        val normals = ArrayList<Vector3>(shown.size * 4)
        val uvs = ArrayList<Vector2>(shown.size * 4)
        val indices = ArrayList<Int>(shown.size * 6)
        var lo = Vector3(Float.MAX_VALUE)
        var hi = Vector3(-Float.MAX_VALUE)
        val distance = radius * FLARE_RADIUS_FACTOR
        for ((order, spot) in shown.withIndex()) {
            val d = skyDirection(spot.raDeg, spot.decDeg)
            val dir = Vector3(d.x.toFloat(), d.y.toFloat(), d.z.toFloat())
            val center = dir * distance
            val deep = spot.kind == KeyStarKind.Deep
            val half = angularSize(if (deep) DEEP_FLARE_DEG else FLARE_DEG, distance) / 2f
            val (east, north) = tangents(center)
            // The flare's own data, packed beside each corner's uv, as the shader graph unpacks it.
            val a = tintOf(id, spot.name).coerceIn(0, TINTS - 1) + TINTS * (if (deep) 1 else 0)
            val b = min(order, MAX_ORDER) + 4 * seedOf(id, spot.name)
            val base = positions.size
            for ((cu, cv) in CORNERS) {
                val p = center + east * ((cu * 2f - 1f) * half) + north * ((cv * 2f - 1f) * half)
                positions += p
                normals += dir * -1f
                uvs += Vector2(cu + 2f * a, cv + 2f * b)
                lo = Vector3(min(lo.x, p.x), min(lo.y, p.y), min(lo.z, p.z))
                hi = Vector3(max(hi.x, p.x), max(hi.y, p.y), max(hi.z, p.z))
            }
            indices += listOf(base, base + 1, base + 2, base, base + 2, base + 3)
        }
        val model = MeshModel(positions = positions, triangleIndices = indices, normals = normals, uv0 = uvs)
        val bounds = BoundingBox(center = (lo + hi) * 0.5f, halfExtent = (hi - lo) * 0.5f + Vector3(0.01f))
        val mesh = runCatching { MeshResource.createWithMeshModel(model, bounds, "KeyStarFlares_$id") }
            .onFailure { Log.e(TAG, "flares for $id failed", it) }
            .getOrNull() ?: return null
        return ModelEntity(mesh, material).apply { setName("KeyStarFlares_$id") }
    }
}

/**
 * Takes the flares' material off the swatch in this scene and hides the swatch, which is only there
 * to carry it (and to preview it in the Editor). Call before the scene is shown. Null if the scene
 * lacks it: the key stars then go unmarked.
 */
internal fun Entity.takeKeyStarFx(): ShaderGraphMaterial? {
    val group = findEntity(KEY_STAR_FX_NODE)
    if (group == null) {
        Log.e(TAG, "the scene has no $KEY_STAR_FX_NODE: no key-star flares")
        return null
    }
    group.enabled = false
    return group.findEntity(KEY_STAR_FLARE_NODE)?.presenceMaterial()?.asLight()
        ?: null.also { Log.e(TAG, "the scene's $KEY_STAR_FX_NODE lacks the flare material: no key-star flares") }
}

/** The flares' clock and presence, advanced by [KeyStarFlareSystem]. */
internal class KeyStarFlareComponent : Component() {
    lateinit var material: ShaderGraphMaterial

    /** Seconds since the ignition began; null when not igniting (resting or dark). */
    private var clock: Float? = null
    private var presence = 0f
    private var presenceGoal = 0f
    private var shownClock = Float.NaN
    private var shownPresence = -1f

    /** Dark, ready for an ignition: every flare's own clock is still below zero. */
    fun hide() {
        clock = null
        presence = 0f
        presenceGoal = 0f
        write(DARK_CLOCK, 0f)
    }

    fun ignite() {
        clock = 0f
        presence = 1f
        presenceGoal = 1f
        write(0f, 1f)
    }

    fun fadeOut() {
        presenceGoal = 0f
    }

    fun step(dt: Float) {
        var c = clock
        if (c != null) {
            c += dt
            // Once the last flare has settled, the clock rests: the steady look, and no more writes.
            clock = if (c > IGNITE_SETTLE_SECONDS) null else c
        }
        if (presence != presenceGoal) {
            presence = (presence - dt / FADE_OUT_SECONDS).coerceAtLeast(presenceGoal)
        }
        write(clock ?: if (presenceGoal > 0f || presence > 0f) RESTING_CLOCK else shownClock, presence)
    }

    private fun write(clock: Float, presence: Float) {
        if (!clock.isNaN() && clock != shownClock) {
            material.setParameter(CLOCK, clock)
            shownClock = clock
        }
        if (abs(presence - shownPresence) > 0.004f || (presence == 0f && shownPresence != 0f)) {
            // Eased, so the fade starts and ends softly.
            val u = presence * presence * (3f - 2f * presence)
            material.setParameter(PRESENCE, u)
            shownPresence = presence
        }
    }
}

/** Advances the key-star flares once per frame, in ECS rather than through Compose. */
internal class KeyStarFlareSystem : System() {
    override fun update(context: SceneUpdateContext) {
        // Capped like the other fades (Fade.kt), so a hitch does not skip the ignition.
        val dt = min(context.deltaTime, MAX_STEP_SECONDS)
        for (entity in context.scene.queryEntity(EntityQueryCondition.hasComponent(KeyStarFlareComponent::class.java))) {
            entity.components[KeyStarFlareComponent::class.java]?.step(dt)
        }
    }
}

/** An entity carrying [flares]' animation state, for [KeyStarFlareSystem]. Add it to the scene. */
internal fun keyStarFlareDriver(flares: KeyStarFlares): Entity =
    Entity().apply {
        setName("KeyStarFlareDriver")
        components.set(flares.state)
    }

/** A steady 0..7 per star, so its sparkle turns and its ripples beat on their own. */
private fun seedOf(id: String, name: String): Int = ((id + name).hashCode() and 0x7fffffff) % 8

/** The quad's corners, as (u, v), counter-clockwise. */
private val CORNERS = listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f)

/** The panel's tints, as the shader's `Tint0`..`Tint4`. */
internal const val TINTS = 5

/** The shader packs 4 ignition places; any further key star lights with the last. */
private const val MAX_ORDER = 3

/** A flare's quad, as an angle of sky: a star's, and a deep-sky object's (softer and wider). */
private const val FLARE_DEG = 7f
private const val DEEP_FLARE_DEG = 9f

/** Just in front of the figure's dots (0.97 R) and lines (0.975 R), so they add onto them. */
private const val FLARE_RADIUS_FACTOR = 0.962f

/** Seconds between one flare's ignition and the next, and until the last has settled. */
private const val IGNITE_STAGGER_SECONDS = 0.45f
// The last flare's first ripple (3.6 s in the shader) must have run out before the clock rests.
private const val IGNITE_SETTLE_SECONDS = IGNITE_STAGGER_SECONDS * MAX_ORDER + 4f

/** The clock while resting (every flare long past its ignition) and while dark (none reached yet). */
private const val RESTING_CLOCK = 100f
private const val DARK_CLOCK = -10f

/** How long the flares take to fade with a dissolving figure (the figure takes DISSOLVE_SECONDS). */
private const val FADE_OUT_SECONDS = 0.8f

/** The swatch group in the StarSky scene, and the swatch, that carry the flare material. */
private const val KEY_STAR_FX_NODE = "KeyStarFX"
private const val KEY_STAR_FLARE_NODE = "KeyStarFlare"

/** The shader graph's inputs, as named in the graph. */
private const val CLOCK = "Clock"
private const val STAGGER = "Stagger"

private const val TAG = "KeyStarFlares"
