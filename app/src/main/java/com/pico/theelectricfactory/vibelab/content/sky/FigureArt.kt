package com.pico.theelectricfactory.vibelab.content.sky

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/*
 * A constellation's illustration (the hunter, the bear…), laid on the sky behind its lines.
 *
 * Any art works in one format: a PNG and three of its pixels marked with the stars they sit on
 * (see ArtProjection in SkyMath.kt). The first art is Stellarium's "modern" sky culture, prepared as
 * grey on black, no alpha, so it is drawn additively and black
 * reads as transparent. Art with real alpha would use "blend": "alpha".
 *
 * The image becomes a grid of [GRID] × [GRID] cells bent onto the inside of the sky sphere, a little
 * further out than the lines and stars so it never covers them.
 */

/** One illustration: its asset [file], its pixel size and its three anchors. */
internal data class FigureArt(
    val id: String,
    val file: String,
    val width: Int,
    val height: Int,
    val additive: Boolean,
    val anchors: List<ArtAnchor>,
)

/** Each constellation's illustration, by id; ids without an entry simply have no art. */
internal const val FIGURE_ART_ASSET = "sky/figure_art.json"

internal fun loadFigureArt(context: Context): Map<String, FigureArt> =
    parseFigureArt(context.assets.open(FIGURE_ART_ASSET).bufferedReader().use { it.readText() })

internal fun parseFigureArt(json: String): Map<String, FigureArt> {
    val array = JSONArray(json)
    return List(array.length()) { i ->
            val item = array.getJSONObject(i)
            val size = item.getJSONArray("size")
            val anchors = item.getJSONArray("anchors")
            FigureArt(
                id = item.getString("id"),
                file = item.getString("file"),
                width = size.getInt(0),
                height = size.getInt(1),
                additive = item.optString("blend", "add") == "add",
                anchors =
                    List(anchors.length()) { a ->
                        val anchor = anchors.getJSONObject(a)
                        ArtAnchor(
                            anchor.getDouble("x"),
                            anchor.getDouble("y"),
                            anchor.getDouble("ra"),
                            anchor.getDouble("dec"),
                        )
                    },
            )
        }
        .associateBy { it.id }
}

/**
 * Builds [art]'s entity for a sky of [radius], hidden (opacity 0) until the reveal brings it in.
 * Decoding the image and creating the mesh run off the main thread. Its mesh and texture are its
 * own, so destroying it releases them.
 */
internal suspend fun buildFigureArt(context: Context, art: FigureArt, radius: Float): Entity {
    val (texture, mesh) =
        withContext(Dispatchers.IO) {
            val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val bitmap =
                context.assets.open("sky/${art.file}").use { BitmapFactory.decodeStream(it, null, options) }
                    ?: error("Could not decode sky/${art.file}")
            val texture = TextureResource.create(bitmap)
            bitmap.recycle()
            texture to MeshResource.createWithMeshModel(artMesh(art, radius * ART_RADIUS_FACTOR), name = "Art_${art.id}")
        }
    val material =
        UnlitMaterial.create(if (art.additive) BlendingMode.ADD else BlendingMode.TRANSPARENT).apply {
            setBaseColorTexture(texture)
            setBaseColor(ART_TINT)
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
        }
    return ModelEntity(mesh, material).apply {
        setName("Art_${art.id}")
        components.set(OpacityControllerComponent(0f))
    }
}

/** The image as a bent grid: each vertex at the sky direction of its pixel, at [distance]. */
private fun artMesh(art: FigureArt, distance: Float): MeshModel {
    val projection = ArtProjection(art.anchors)
    val positions = ArrayList<Vector3>()
    val normals = ArrayList<Vector3>()
    val uvs = ArrayList<Vector2>()
    for (j in 0..GRID) {
        for (i in 0..GRID) {
            val u = i.toDouble() / GRID
            val v = j.toDouble() / GRID
            val d = projection.direction(u * art.width, v * art.height)
            val dir = Vector3(d.x.toFloat(), d.y.toFloat(), d.z.toFloat())
            positions += dir * distance
            normals += dir * -1f
            uvs += Vector2(u.toFloat(), if (UV_ORIGIN_TOP) v.toFloat() else 1f - v.toFloat())
        }
    }
    val indices = ArrayList<Int>(GRID * GRID * 6)
    for (j in 0 until GRID) {
        for (i in 0 until GRID) {
            val a = j * (GRID + 1) + i
            val b = a + 1
            val c = a + GRID + 1
            val d = c + 1
            indices += listOf(a, c, b, b, c, d)
        }
    }
    return MeshModel(positions, indices, normals = normals, uv0 = uvs)
}

/** Cells per side of the bent image: enough that even the largest figures stay round. */
private const val GRID = 16

/** Further out than the lines (0.975) and stars (0.97), still inside the star texture. */
private const val ART_RADIUS_FACTOR = 0.985f

/**
 * Whether uv (0, 0) is the image's top-left. Not documented for MeshModel; on the emulator, `true`
 * drew Ursa Major mirrored against its stars, so the origin is the bottom-left.
 */
private const val UV_ORIGIN_TOP = false

/** A cool tint, so the art reads as part of the night sky rather than a picture on it. */
private val ART_TINT = Color4(0.70f, 0.80f, 1.0f, 1.0f)
