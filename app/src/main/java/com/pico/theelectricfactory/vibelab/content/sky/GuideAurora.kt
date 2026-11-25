package com.pico.theelectricfactory.vibelab.content.sky

import android.util.Log
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.Directivity
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.pico.theelectricfactory.vibelab.content.AudioSettings

/*
 * How the guide star (GuideStar.kt) looks and sounds: an aurora wisp.
 *
 * Its look is two Spatial Editor shader graphs, kept in the
 * StarSky scene on the swatches under [GUIDE_FX_NODE] ([AURORA_HEAD_NODE] and
 * [AURORA_TRAIL_NODE]): node names are the contract. The head, a soft orb of swirling teal and
 * violet light, is drawn on a quad that faces the user with its +X along the flight; the trail,
 * aurora curtains rippling behind it, on a ribbon rebuilt each frame along the head's recent path
 * (u = 0 at the head, 1 at its end). Both are added onto the sky and fade with the material input
 * [PRESENCE]; all the rest of their motion is the shaders' own time.
 *
 * Its sound is a breathing pad of airy voices that plays from the head itself (spatial audio, so it
 * is heard from where the guide is, which leads the ear as well as the eye), louder as it flies,
 * and a swell as it sets off. The same pad comes in three keys of the music's E minor
 * ([GUIDE_SOUND_SETS]), taken in turn, one per flight, so the guide does not sound the same every
 * time.
 */

/** The head quad's size and the trail's width, as angles of sky, and how much flight the trail covers. */
internal const val AURORA_HEAD_DEG = 3.6f
internal const val AURORA_TRAIL_WIDTH_DEG = 2.8f
internal const val AURORA_TRAIL_SECONDS = 2.0f

/** The wisp's shader graphs, taken from the scene's swatches ([takeGuideFx]). */
internal class GuideFx(val head: ShaderGraphMaterial, val trail: ShaderGraphMaterial)

/**
 * Takes the wisp's materials off the swatches in this scene and hides the swatches, which are only
 * there to carry them (and to preview them in the Editor). Call before the scene is shown. Null if
 * the scene lacks them: the guide then stays away.
 */
internal fun Entity.takeGuideFx(): GuideFx? {
    val group = findEntity(GUIDE_FX_NODE)
    if (group == null) {
        Log.e(TAG, "the scene has no $GUIDE_FX_NODE: no guide star")
        return null
    }
    group.enabled = false
    val head = group.findEntity(AURORA_HEAD_NODE)?.presenceMaterial()?.asLight()
    val trail = group.findEntity(AURORA_TRAIL_NODE)?.presenceMaterial()?.asLight()
    if (head == null || trail == null) {
        Log.e(TAG, "the scene's $GUIDE_FX_NODE lacks the wisp's materials: no guide star")
        return null
    }
    return GuideFx(head, trail)
}

/** This entity's, or its first descendant's, shader graph material with a [PRESENCE] input. */
internal fun Entity.presenceMaterial(): ShaderGraphMaterial? {
    components[ModelComponent::class.java]?.materials?.let { materials ->
        for (i in 0 until materials.size) {
            val m = materials[i]
            if (m is ShaderGraphMaterial && PRESENCE in m.getParameterNames()) return m
        }
    }
    for (child in getChildren()) child.presenceMaterial()?.let { return it }
    return null
}

/** Added onto what is behind it, seen from both sides, and never hiding what comes after it. */
internal fun ShaderGraphMaterial.asLight() =
    apply {
        setBlendingMode(BlendingMode.ADD)
        setCullingMode(MaterialCullingMode.NONE)
        setDepthWrite(false)
    }

/** The wisp's head quad and trail ribbon, under the guide's root, with the scene's materials. */
internal class AuroraVisual(fx: GuideFx, parent: Entity) {
    private val headMaterial = fx.head
    private val trailMaterial = fx.trail
    private val trailMesh =
        MeshResource.createWithMeshModel(emptyRibbon(), BoundingBox(center = Vector3.ZERO, halfExtent = Vector3(0.01f)), "GuideTrail")
    val head: Entity = ModelEntity(headQuad(), headMaterial).apply { setName("GuideHead") }
    private val trail: Entity = ModelEntity(trailMesh, trailMaterial).apply { setName("GuideTrail") }
    private var shownPresence = -1f

    init {
        parent.addChild(head)
        parent.addChild(trail)
    }

    /** Sets the materials' [PRESENCE], only when it has changed enough to see. */
    fun setPresence(presence: Float) {
        if (abs(presence - shownPresence) > 0.004f) {
            headMaterial.setParameter(PRESENCE, presence)
            trailMaterial.setParameter(PRESENCE, presence)
            shownPresence = presence
        }
    }

    fun rebuildTrail(model: MeshModel, bounds: BoundingBox) {
        trailMesh.replaceWithMeshModel(model, bounds)
    }
}

/** A unit quad in the XY plane facing +Z, uv (0, 0) at its lower left: the head's canvas. */
private fun headQuad(): MeshResource {
    val positions = listOf(Vector3(-0.5f, -0.5f, 0f), Vector3(0.5f, -0.5f, 0f), Vector3(0.5f, 0.5f, 0f), Vector3(-0.5f, 0.5f, 0f))
    val normals = List(4) { Vector3(0f, 0f, 1f) }
    val uvs = listOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
    val model = MeshModel(positions = positions, triangleIndices = listOf(0, 1, 2, 0, 2, 3), normals = normals, uv0 = uvs)
    return MeshResource.createWithMeshModel(model, BoundingBox(center = Vector3.ZERO, halfExtent = Vector3(0.5f, 0.5f, 0.01f)), "GuideHeadQuad")
}

/** A ribbon of [TRAIL_SAMPLES] pairs, all at the origin: nothing to see until it is first laid. */
private fun emptyRibbon(): MeshModel {
    val n = TRAIL_SAMPLES * 2
    return MeshModel(
        positions = List(n) { Vector3.ZERO },
        triangleIndices = ribbonIndices(),
        normals = List(n) { Vector3(0f, 0f, 1f) },
        uv0 = List(n) { i -> Vector2((i / 2).toFloat() / (TRAIL_SAMPLES - 1), (i % 2).toFloat()) },
    )
}

/** Two triangles between each pair of samples and the next. */
private fun ribbonIndices(): List<Int> {
    val indices = ArrayList<Int>((TRAIL_SAMPLES - 1) * 6)
    for (i in 0 until TRAIL_SAMPLES - 1) {
        val a = 2 * i
        indices += listOf(a, a + 1, a + 2, a + 1, a + 3, a + 2)
    }
    return indices
}

private val RIBBON_INDICES by lazy { ribbonIndices() }

/**
 * A ribbon along [points] (head first), [width] meters across, turned to face [eye] all along: u
 * runs 0..1 from the head to the end, v across. A stretch where the path stands still keeps the
 * last direction it had, so it collapses to nothing rather than twisting.
 */
internal fun ribbon(points: List<Vector3>, width: Float, eye: Vector3): Pair<MeshModel, BoundingBox> {
    val n = points.size
    val positions = ArrayList<Vector3>(n * 2)
    val normals = ArrayList<Vector3>(n * 2)
    val uvs = ArrayList<Vector2>(n * 2)
    var lastSide: Vector3? = null
    var lo = Vector3(Float.MAX_VALUE)
    var hi = Vector3(-Float.MAX_VALUE)
    for (i in 0 until n) {
        val p = points[i]
        val along = points[min(i + 1, n - 1)] - points[max(i - 1, 0)]
        val toEye = eye - p
        var side = Vector3.cross(along, toEye)
        side = if (side.length() > 1e-6f) side.normalize() else lastSide ?: tangents(p).first
        lastSide = side
        val u = i.toFloat() / (n - 1)
        val half = side * (width / 2f)
        val normal = if (toEye.length() > 0f) toEye.normalize() else Vector3(0f, 0f, 1f)
        for ((q, v) in listOf(p + half to 1f, p - half to 0f)) {
            positions += q
            normals += normal
            uvs += Vector2(u, v)
            lo = Vector3(min(lo.x, q.x), min(lo.y, q.y), min(lo.z, q.z))
            hi = Vector3(max(hi.x, q.x), max(hi.y, q.y), max(hi.z, q.z))
        }
    }
    val bounds = BoundingBox(center = (lo + hi) * 0.5f, halfExtent = ((hi - lo) * 0.5f) + Vector3(0.01f))
    return MeshModel(positions = positions, triangleIndices = RIBBON_INDICES, normals = normals, uv0 = uvs) to bounds
}

/**
 * The rotation that turns +X to [x], +Y to [y] and +Z to [z] (an orthonormal, right-handed basis).
 */
internal fun quatFromBasis(x: Vector3, y: Vector3, z: Vector3): Quat {
    val m00 = x.x
    val m01 = y.x
    val m02 = z.x
    val m10 = x.y
    val m11 = y.y
    val m12 = z.y
    val m20 = x.z
    val m21 = y.z
    val m22 = z.z
    val trace = m00 + m11 + m22
    return when {
        trace > 0f -> {
            val s = sqrt(trace + 1f) * 2f
            Quat((m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, 0.25f * s)
        }
        m00 > m11 && m00 > m22 -> {
            val s = sqrt(1f + m00 - m11 - m22) * 2f
            Quat(0.25f * s, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s)
        }
        m11 > m22 -> {
            val s = sqrt(1f + m11 - m00 - m22) * 2f
            Quat((m01 + m10) / s, 0.25f * s, (m12 + m21) / s, (m02 - m20) / s)
        }
        else -> {
            val s = sqrt(1f + m22 - m00 - m11) * 2f
            Quat((m02 + m20) / s, (m12 + m21) / s, 0.25f * s, (m10 - m01) / s)
        }
    }.normalize()
}

/** Places a head quad at [position], facing [eye], its +X along [heading], [size] meters across. */
internal fun Entity.placeFacing(position: Vector3, eye: Vector3, heading: Vector3, size: Float) {
    var z = eye - position
    z = if (z.length() > 1e-5f) z.normalize() else (position * -1f).normalize()
    var x = heading - z * Vector3.dot(heading, z)
    if (x.length() < 1e-4f) x = tangents(position).first
    x = x.normalize()
    val y = Vector3.cross(z, x).normalize()
    components[TransformComponent::class.java]?.apply {
        setPosition(position)
        quaternion = quatFromBasis(x, y, z)
        setScaleVector(Vector3(size, size, 1f))
    }
}

/** One set of the guide's sounds: its loop and its one-shot as it sets off; either may be missing, and then stays silent. */
internal class GuideSoundSet(val loop: AudioResource?, val start: AudioResource?)

/** The sets the guide takes in turn, one per flight; empty if none loaded. */
internal class GuideSounds(val sets: List<GuideSoundSet>)

internal suspend fun loadGuideSounds(): GuideSounds =
    withContext(Dispatchers.IO) {
        fun load(file: String) =
            runCatching { AudioResource.load("guide_$file", "asset://$GUIDE_AUDIO_DIR/$file.wav", LoadType.FROM_ASSETS) }
                .onFailure { Log.e(TAG, "could not load guide sound $file", it) }
                .getOrNull()
        GuideSounds(
            GUIDE_SOUND_SETS.map { name -> GuideSoundSet(load("${name}_$LOOP_SOUND"), load("${name}_$START_SOUND")) }
                .filter { it.loop != null || it.start != null },
        )
    }

/**
 * The guide's voice: an entity kept at the head, with object audio, so its sounds come from where
 * the guide is. At a fixed level whatever the distance: the sky is 30 m away, and the guide is
 * only ever heard from there.
 */
internal class GuideVoice(val entity: Entity, private val sounds: GuideSounds) {
    /** The set this flight plays: the next one on every [start], from a random one at first. */
    private var setIndex = if (sounds.sets.isEmpty()) 0 else Random.nextInt(sounds.sets.size)
    private val set: GuideSoundSet?
        get() = sounds.sets.getOrNull(setIndex)

    private var loop: AudioPlayerController? = null
    private var loopVolume = -1f
    private var oneShot: AudioPlayerController? = null

    init {
        entity.components.set(
            ObjectAudioComponent(
                volume = 1f,
                directivity = Directivity(0f, 0f),
                distanceAttenuationMode = DistanceAttenuationMode.FIXED,
                reverbVolume = VOICE_REVERB,
            ),
        )
    }

    /** The one-shot, as the guide sets off; it moves on to the next set, whose loop follows. */
    fun start() {
        if (sounds.sets.isEmpty()) return
        stopLoop()
        setIndex = (setIndex + 1) % sounds.sets.size
        val sound = set?.start ?: return
        runCatching {
            oneShot?.close()
            oneShot = entity.prepareAudio(sound).apply {
                setVolume(START_VOLUME * AudioSettings.effectsGain)
                play()
            }
        }.onFailure { Log.w(TAG, "guide start sound failed", it) }
    }

    /** This flight's one-shot again, over its loop, to call the user's attention back to the guide. */
    fun call() {
        val sound = set?.start ?: return
        runCatching {
            oneShot?.close()
            oneShot = entity.prepareAudio(sound).apply {
                setVolume(START_VOLUME * AudioSettings.effectsGain)
                play()
            }
        }.onFailure { Log.w(TAG, "guide call sound failed", it) }
    }

    /** Keeps the loop playing at [level] (0..1) of its volume, starting it if it is not. */
    fun loop(level: Float) {
        if (loop == null) {
            val sound = set?.loop ?: return
            runCatching {
                loop = entity.prepareAudio(sound).apply {
                    setLoop(true)
                    setVolume(0f)
                    play()
                }
                loopVolume = 0f
            }.onFailure { Log.w(TAG, "guide loop failed", it) }
        }
        // Re-read every frame, so the loop follows the effects slider while it moves.
        val volume = (level * LOOP_VOLUME * AudioSettings.effectsGain).coerceIn(0f, 1f)
        if (abs(volume - loopVolume) > 0.01f) {
            loop?.setVolume(volume)
            loopVolume = volume
        }
    }

    fun stopLoop() {
        runCatching {
            loop?.stop()
            loop?.close()
        }
        loop = null
        loopVolume = -1f
    }

    fun release() {
        stopLoop()
        runCatching {
            oneShot?.stop()
            oneShot?.close()
        }
        oneShot = null
    }
}

/** The group of swatches in the StarSky scene that carries the wisp's materials, and the swatches. */
private const val GUIDE_FX_NODE = "GuideFX"
private const val AURORA_HEAD_NODE = "GuideAuroraHead"
private const val AURORA_TRAIL_NODE = "GuideAuroraTrail"

/** The shader graphs' fade, as named in the graphs. */
internal const val PRESENCE = "Presence"

/** Points along the trail: enough that its curve reads smooth at its tightest weave. */
internal const val TRAIL_SAMPLES = 36

/** The sounds, in `assets/audio/guide`, and their levels. */
private const val GUIDE_AUDIO_DIR = "audio/guide"
private const val LOOP_SOUND = "loop"
private const val START_SOUND = "start"

/**
 * The sets, `<name>_loop.wav` and `<name>_start.wav` each, in `assets/audio/guide`: the
 * same pad in E minor (the original), A minor and B minor.
 */
private val GUIDE_SOUND_SETS = listOf("aurora", "aurora_a", "aurora_b")
private const val LOOP_VOLUME = 0.55f
private const val START_VOLUME = 0.6f

/** A little of the room's reverb on the voice, so it does not sound pasted on. */
private const val VOICE_REVERB = 0.35f

private const val TAG = "GuideAurora"
