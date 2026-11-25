package com.pico.theelectricfactory.vibelab.content.sky

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.ImageBasedLightComponent
import com.pico.spatial.core.ecs.ImageBasedLightReceiverComponent
import com.pico.spatial.core.ecs.ImageBasedLightSource
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureEncoding
import com.pico.spatial.core.ecs.resource.TextureResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The app's own lighting for what is lit (PBR): the platform and the 3D title. In a Mixed Stage
 * the system lights them from the user's real room, and a Stage's own environment lighting is
 * ignored there; so instead each gets a local IBL — a night gradient,
 * [NIGHT_IBL] — and the room's lighting switched off on it. The unlit things
 * (dome, stars, figures) need none.
 *
 * One light per lit thing: the platform and the 3D title each get their own, added to the Stage's
 * content. The title's is [TITLE_IBL], the same night without its navy, so its chrome reads as
 * steel rather than blue.
 */
internal suspend fun loadNightLight(ibl: String = NIGHT_IBL, exponent: Float = NIGHT_LIGHT_EXPONENT): Entity? =
    runCatching {
        // Linear, as the SDK's IBL samples load theirs: the texels are HDR radiance, not sRGB.
        // Not closed: the light keeps using it for as long as it exists.
        val option = TextureCreateOption().apply { textureEncoding = TextureEncoding.LINEAR }
        val texture = withContext(Dispatchers.IO) { TextureResource.load(ibl, LoadType.FROM_ASSETS, option) }
        Entity().apply { components.set(ImageBasedLightComponent(ImageBasedLightSource.Single(texture), exponent)) }
    }
        // Without it the system's lighting stays: worse, but the app goes on.
        .onFailure { Log.e(TAG, "night lighting failed to load", it) }
        .getOrNull()

/**
 * Lights every model in this entity's subtree by [light] alone, not by the user's room; with no
 * light (it failed to load), leaves them as they are.
 */
internal fun Entity.litBy(light: Entity?) {
    if (light == null) return
    if (components[ModelComponent::class.java] != null) {
        components.set(ImageBasedLightReceiverComponent(light))
        components.set(EnvironmentLightingSettingsComponent(0f))
    }
    for (child in getChildren()) child.litBy(light)
}

private const val NIGHT_IBL = "ibl/night_ibl.ktx"

/** The night desaturated to a faintly cool grey, same brightness. */
internal const val TITLE_IBL = "ibl/title_ibl.ktx"

/** The title's light, a little brighter than the night's so its chrome stands out: 2^0.6 = 1.5x. */
internal const val TITLE_LIGHT_EXPONENT = 9.6f
private const val TAG = "StarStories"

/**
 * How bright the night lighting is: the light is 2 to this power times the gradient's own values.
 * The brightness knob for the platform (the title has [TITLE_LIGHT_EXPONENT]); colours are in the generator. The
 * engine's light scale is large: the SDK's own IBL samples use 7 to 8, and at 0 the light is all
 * but black.
 */
private const val NIGHT_LIGHT_EXPONENT = 8f
