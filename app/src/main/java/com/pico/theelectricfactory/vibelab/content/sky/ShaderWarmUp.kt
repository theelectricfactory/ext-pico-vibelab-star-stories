package com.pico.theelectricfactory.vibelab.content.sky

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hmd.HMDTrackingProvider

/*
 * Draws shader graph materials once, unseen, while the sky loads, so the GPU compiles them then
 * rather than on the frame each effect first shows.
 *
 * A material is compiled for the GPU the first time something drawn with it is in view. The guide
 * star's and the key-star flares' materials ride in on swatches that are hidden before they are
 * ever drawn (takeGuideFx, takeKeyStarFx), so without this their compile lands on the frame the
 * guide first appears, or the first flares ignite: a hitch you can feel on the headset.
 *
 * Each material is drawn on a small quad [WARM_UP_DISTANCE] along the user's gaze, so it is in view
 * and not culled, at Presence 0: their output is scaled by it and added onto what is behind them
 * (asLight), so they draw nothing at all. After [WARM_UP_FRAMES] frames drawn, the quads are hidden
 * for good. The materials' owners set their own Presence when they first show.
 */

/** The quads and the user's head, which they stand in front of. */
internal class ShaderWarmUpComponent(val holder: Entity, val hmd: HMDTrackingProvider) : Component() {
    /** Frames still to draw in view, and frames still to wait for the head's pose before giving up on it. */
    var frames = WARM_UP_FRAMES
    var patience = WARM_UP_PATIENCE_FRAMES
}

/**
 * An entity that draws [materials] unseen for its first frames in the scene ([ShaderWarmUpSystem]).
 * Add it to the Stage's content, untransformed, as soon as the materials are known.
 */
internal fun shaderWarmUp(materials: List<ShaderGraphMaterial>, hmd: HMDTrackingProvider): Entity {
    val root = Entity().apply { setName("ShaderWarmUp") }
    val holder = Entity().apply { setName("ShaderWarmUpQuads") }
    val quad = warmQuad()
    for ((i, material) in materials.withIndex()) {
        material.setParameter(PRESENCE, 0f)
        val entity = ModelEntity(quad, material).apply { setName("ShaderWarmUp$i") }
        // Side by side, so no quad sits behind another.
        entity.components[TransformComponent::class.java]?.setPosition(Vector3((i - (materials.size - 1) / 2f) * 1.2f, 0f, 0f))
        holder.addChild(entity)
    }
    root.addChild(holder)
    root.components.set(ShaderWarmUpComponent(holder, hmd))
    // Until the head's pose comes in, straight ahead of where the Stage was opened, at eye height.
    holder.components[TransformComponent::class.java]?.setPosition(Vector3(0f, EYE_HEIGHT_GUESS, -WARM_UP_DISTANCE))
    return root
}

/** Keeps each warm-up's quads in front of the user, then hides them once drawn for long enough. */
internal class ShaderWarmUpSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val entities =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(ShaderWarmUpComponent::class.java))
        for (root in entities) {
            if (!root.enabled) continue
            val warm = root.components[ShaderWarmUpComponent::class.java] ?: continue
            val ray = root.gazeRay(warm.hmd)
            if (ray != null) {
                val (eye, ahead) = ray
                val at = eye + ahead.normalize() * WARM_UP_DISTANCE
                warm.holder.placeFacing(at, eye, tangents(at).first, WARM_UP_QUAD_SIZE)
                warm.frames--
            } else if (--warm.patience <= 0) {
                // No pose yet: it stands straight ahead, which is where the user faces as the Stage opens.
                warm.frames--
            }
            if (warm.frames <= 0) root.enabled = false
        }
    }
}

/** A quad in the XY plane facing +Z, with the same vertex layout as the guide's and the flares' meshes. */
private fun warmQuad(): MeshResource {
    val positions = listOf(Vector3(-0.5f, -0.5f, 0f), Vector3(0.5f, -0.5f, 0f), Vector3(0.5f, 0.5f, 0f), Vector3(-0.5f, 0.5f, 0f))
    val model =
        MeshModel(
            positions = positions,
            triangleIndices = listOf(0, 1, 2, 0, 2, 3),
            normals = List(4) { Vector3(0f, 0f, 1f) },
            uv0 = listOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f)),
        )
    return MeshResource.createWithMeshModel(model, BoundingBox(center = Vector3.ZERO, halfExtent = Vector3(0.5f, 0.5f, 0.01f)), "ShaderWarmUpQuad")
}

/** Frames drawn in view: a few beyond the first, in case the renderer compiles over more than one. */
private const val WARM_UP_FRAMES = 20

/** Frames to wait for the head's pose before warming up straight ahead instead. */
private const val WARM_UP_PATIENCE_FRAMES = 30

/** How far in front of the eyes the quads stand, and how big each is (the holder's scale; quads 1.2 apart). */
private const val WARM_UP_DISTANCE = 2f
private const val WARM_UP_QUAD_SIZE = 0.05f

/** Where the eyes are taken to be before the pose comes in, in the Stage's frame (feet at its origin). */
private const val EYE_HEIGHT_GUESS = 1.5f
