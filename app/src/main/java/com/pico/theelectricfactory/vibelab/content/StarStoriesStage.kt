package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ImageBasedLightComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color3
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.theelectricfactory.vibelab.content.sky.Constellation
import com.pico.theelectricfactory.vibelab.content.sky.ConstellationFigure
import com.pico.theelectricfactory.vibelab.content.sky.DISSOLVE_SECONDS
import com.pico.theelectricfactory.vibelab.content.sky.FACING_MAX_PITCH_DEG
import com.pico.theelectricfactory.vibelab.content.sky.FigureAnimationSystem
import com.pico.theelectricfactory.vibelab.content.sky.GazeRevealSystem
import com.pico.theelectricfactory.vibelab.content.sky.GuideStarSystem
import com.pico.theelectricfactory.vibelab.content.sky.KeyStarFlareSystem
import com.pico.theelectricfactory.vibelab.content.sky.ShaderWarmUpSystem
import com.pico.theelectricfactory.vibelab.content.sky.shaderWarmUp
import com.pico.theelectricfactory.vibelab.content.sky.KeyStarFlares
import com.pico.theelectricfactory.vibelab.content.sky.keyStarFlareDriver
import com.pico.theelectricfactory.vibelab.content.sky.takeKeyStarFx
import com.pico.theelectricfactory.vibelab.content.sky.PlatformRevealSystem
import com.pico.theelectricfactory.vibelab.content.sky.applyTwinkle
import com.pico.theelectricfactory.vibelab.content.sky.GuideHintSignal
import com.pico.theelectricfactory.vibelab.content.sky.attachGuideHints
import com.pico.theelectricfactory.vibelab.content.sky.attachGuideStar
import com.pico.theelectricfactory.vibelab.content.sky.loadGuideSounds
import com.pico.theelectricfactory.vibelab.content.sky.releaseGuideStar
import com.pico.theelectricfactory.vibelab.content.sky.takeGuideFx
import com.pico.theelectricfactory.vibelab.content.sky.headYaw
import com.pico.theelectricfactory.vibelab.content.sky.hidePlatform
import com.pico.theelectricfactory.vibelab.content.sky.litBy
import com.pico.theelectricfactory.vibelab.content.sky.loadNightLight
import com.pico.theelectricfactory.vibelab.content.sky.revealPlatform
import com.pico.theelectricfactory.vibelab.content.sky.Hemisphere
import com.pico.theelectricfactory.vibelab.content.sky.SkyRigComponent
import com.pico.theelectricfactory.vibelab.content.sky.SkyRigSystem
import com.pico.theelectricfactory.vibelab.content.sky.SkyAngles
import com.pico.theelectricfactory.vibelab.content.sky.anglesToFace
import com.pico.theelectricfactory.vibelab.content.sky.applySkyRig
import com.pico.theelectricfactory.vibelab.content.sky.awaitGaze
import com.pico.theelectricfactory.vibelab.content.sky.baseTiltFor
import com.pico.theelectricfactory.vibelab.content.sky.buildFigure
import com.pico.theelectricfactory.vibelab.content.sky.buildFigureArt
import com.pico.theelectricfactory.vibelab.content.sky.cancelGaze
import com.pico.theelectricfactory.vibelab.content.sky.dissolve
import com.pico.theelectricfactory.vibelab.content.sky.fadeTo
import com.pico.theelectricfactory.vibelab.content.sky.onDrag
import com.pico.theelectricfactory.vibelab.content.sky.onDragEnd
import com.pico.theelectricfactory.vibelab.content.sky.onDragStart
import com.pico.theelectricfactory.vibelab.content.sky.reveal
import com.pico.theelectricfactory.vibelab.content.sky.setOpacityNow
import com.pico.theelectricfactory.vibelab.content.sky.skyDirection
import com.pico.theelectricfactory.vibelab.content.sky.snapTo
import com.pico.theelectricfactory.vibelab.content.sky.trackGaze
import com.pico.theelectricfactory.vibelab.content.sky.turnTo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The app's one container: the Stage it opens in (Main.kt; `pico.spatial.stage.id` in the manifest). */
internal const val SKY_STAGE_ID = "StarStoriesSky"

/**
 * The app's one container: the night sky all around the user, in full space, and the panels
 * floating in it (ExplorerPanels.kt). It is the default container, a Mixed Stage, so the app opens
 * over the user's room, and a near-black navy dome fades in over the room before the welcome
 * appears; once opaque it hides the room entirely. Closing it (the Leave panel) ends the app.
 *
 * On Explore the platform spreads out under the user, then the stars fade in over the dome, from
 * the chosen hemisphere's pole and already facing the random constellation picked
 * on the welcome; that figure is drawn once the panels have appeared and the user looks at it. See
 * [show] for later picks. The sky can be dragged freely at any time.
 *
 * The sky is the `StarSky` Editor scene: `SkyPivot` → `Sky` (a 1 m star-map sphere, scaled here
 * to [SKY_RADIUS]), and the `Platform` disc on the floor. Everything per-frame runs in ECS systems
 * ([SkyRigSystem], [FigureAnimationSystem], [GazeRevealSystem], [GuideStarSystem], [PlatformRevealSystem], and the
 * panels' FadeSystem); this composable only starts them.
 */
@Composable
fun StarStoriesStage() {
    val context = LocalContext.current
    val session = StarStoriesSession
    var viewContent by remember { mutableStateOf<SpatialViewContent?>(null) }
    var pivot by remember { mutableStateOf<Entity?>(null) }
    var shellTarget by remember { mutableStateOf<Entity?>(null) }
    val scope = rememberCoroutineScope()
    val artLoading = remember { mutableSetOf<String>() }
    val sounds = rememberSkySounds()

    val figures = remember { mutableMapOf<String, ConstellationFigure>() }
    var shownFigure by remember { mutableStateOf<ConstellationFigure?>(null) }
    // Flares on the shown figure's key stars, in the panel's colours (KeyStarFlares.kt).
    var flares by remember { mutableStateOf<KeyStarFlares?>(null) }

    // Which pole the sky is shown from (or turning to).
    var skyFrom by remember { mutableStateOf<Hemisphere?>(null) }
    // What appears after Explore, all hidden until then; and whether it has started appearing.
    var dome by remember { mutableStateOf<Entity?>(null) }
    var stars by remember { mutableStateOf<Entity?>(null) }
    var platform by remember { mutableStateOf<Entity?>(null) }
    var skyHidden by remember { mutableStateOf(true) }

    // Where the user looks, for drawing a constellation once they see it. The headset's pose is
    // only available in full space, which this Stage is; started and stopped with it.
    val hmd = remember { HMDTrackingProvider() }
    DisposableEffect(hmd) {
        hmd.start()
        onDispose { hmd.stop() }
    }

    // The welcome, the explorer's panels and the grab bar that moves them, in this Stage's view.
    val panels = rememberExplorerPanels(hmd)
    // The guide star's hint: half its label's height, in meters.
    val lengths = LocalPhysicalLengthConverter.current
    val hintHalfHeight = lengths.dpToLength(GUIDE_HINT_HEIGHT, LengthUnit.Meters) / 2

    DisposableEffect(Unit) {
        System.register(SkyRigSystem::class.java)
        System.register(FigureAnimationSystem::class.java)
        System.register(GazeRevealSystem::class.java)
        System.register(GuideStarSystem::class.java)
        System.register(PlatformRevealSystem::class.java)
        System.register(KeyStarFlareSystem::class.java)
        System.register(ShaderWarmUpSystem::class.java)
        session.skyOpen = true
        onDispose {
            pivot?.releaseGuideStar()
            System.unregister(SkyRigSystem::class.java)
            System.unregister(FigureAnimationSystem::class.java)
            System.unregister(GazeRevealSystem::class.java)
            System.unregister(GuideStarSystem::class.java)
            System.unregister(PlatformRevealSystem::class.java)
            System.unregister(KeyStarFlareSystem::class.java)
            System.unregister(ShaderWarmUpSystem::class.java)
            // Closed: the app ends with it.
            session.skyOpen = false
            session.backdropShown = false
            session.skyShown = false
            session.exploring = false
            session.skyPivot = null
        }
    }

    // The Stage opens with the app over the user's room, and the dome fades in over it; the panels
    // bring in the welcome once that is done ([StarStoriesSession.backdropShown]).
    LaunchedEffect(dome) {
        val d = dome ?: return@LaunchedEffect
        delay((BACKDROP_FADE_SECONDS * 1000).toLong())
        // Opaque from now until it fades away: drawn before anything translucent, so the platform
        // always blends over it, never over the stars behind it.
        d.setDomeOpaque(true)
        session.backdropShown = true
    }

    // The stars stand just behind the dome, always opaque. They are switched on only once the
    // dome hides the room, so they never show through it while it fades in.
    LaunchedEffect(stars, session.backdropShown) {
        if (session.backdropShown) stars?.enabled = true
    }

    // After Explore, once the welcome has faded away, the platform spreads out from the user's
    // feet, then the dome fades away to unveil the stars behind it; the room never shows again.
    // The explorer's panels come in when this is done ([StarStoriesSession.skyShown]).
    LaunchedEffect(pivot, session.exploring) {
        if (!session.exploring || !skyHidden || pivot == null) return@LaunchedEffect
        delay((SKY_AFTER_EXPLORE_SECONDS * 1000).toLong())
        skyHidden = false
        platform?.revealPlatform(PLATFORM_REVEAL_SECONDS)
        delay((STARS_AFTER_PLATFORM_SECONDS * 1000).toLong())
        dome?.setDomeOpaque(false)
        dome?.fadeTo(0f, SKY_FADE_SECONDS)
        delay((SKY_FADE_SECONDS * 1000).toLong())
        session.skyShown = true
    }

    // The guide's drag lesson (GuideHints.kt) waits for the explorer's panels to be showing.
    LaunchedEffect(Unit) {
        snapshotFlow { session.exploring && session.panelsShown }.collect { GuideHintSignal.explorable = it }
    }
    DisposableEffect(Unit) { onDispose { GuideHintSignal.explorable = false } }

    /**
     * [c]'s illustration loads in the background and joins the reveal when ready. It is freed
     * when the figure dissolves, so it is loaded again on every pick; one that arrives after
     * the user has moved on is dropped.
     */
    fun loadArt(c: Constellation, figure: ConstellationFigure) {
        val art = session.figureArt[c.id]
        if (art != null && figure.art == null && artLoading.add(c.id)) {
            scope.launch {
                runCatching { buildFigureArt(context, art, SKY_RADIUS) }
                    .onSuccess { entity ->
                        if (shownFigure === figure && figure.art == null) {
                            figure.attachArt(entity)
                        } else {
                            entity.destroy(true)
                        }
                    }
                    .onFailure { e -> Log.e(TAG, "art for ${c.id} failed", e) }
                artLoading.remove(c.id)
            }
        }
    }

    /**
     * Where [c] faces the user from [h]'s pole, tipped only as far as the user could tip it: in
     * front of where they look now, not of where the Stage opened facing. The heading is read in
     * the frame of the pivot's parent, the scene, which never turns with the sky; until the
     * headset's pose is known it falls back to the Stage's forward.
     */
    fun facing(c: Constellation, h: Hemisphere): SkyAngles {
        val angles = anglesToFace(c.center.first, c.center.second, h, FACING_MAX_PITCH_DEG)
        val heading = pivot?.getParent()?.headYaw(hmd) ?: return angles
        return angles.copy(yaw = heading)
    }

    /**
     * Draws [c]'s figure once the user looks at it (see GazeReveal.kt), unless something newer
     * replaces it first. Its art may have been freed meanwhile, if it was dissolving, so it is
     * loaded again.
     */
    fun revealWhenSeen(c: Constellation, figure: ConstellationFigure) {
        val p = pivot ?: return
        val (ra, dec) = c.center
        val d = skyDirection(ra, dec)
        p.awaitGaze(Vector3(d.x.toFloat(), d.y.toFloat(), d.z.toFloat()) * SKY_RADIUS) {
            loadArt(c, figure)
            // Its key stars light up once the figure is drawn, one after another.
            flares?.attach(figure)
            reveal(figure) { flares?.ignite() }
            sounds.reveal()
        }
    }

    /**
     * Shows [pick]: the previous figure dissolves, then the new one is drawn — each time only once
     * the user looks its way ([revealWhenSeen]). The sky itself never
     * turns to a constellation picked from the hemisphere it already shows — the user finds it by
     * dragging. Three cases:
     * - the first pick, made on Explore while the sky is still hidden: the sky is turned to face
     *   it before it appears, and it is drawn once the panels have appeared;
     * - from the other hemisphere: the sky turns over to that pole with the constellation ahead,
     *   and it is drawn when the turn ends;
     * - from the same hemisphere: it is drawn where it lies, once the previous one has gone.
     * A newer pick cancels whatever this one was still waiting for.
     */
    suspend fun show(pick: SkyPick) {
        val p = pivot ?: return
        val rig = p.components[SkyRigComponent::class.java] ?: return
        val c = pick.constellation
        val previous = shownFigure
        val previousShowing = previous?.root?.enabled == true
        previous?.let { dissolve(it) }
        if (previousShowing) {
            flares?.fadeOut()
            sounds.dissolve()
        }
        val figure =
            figures.getOrPut(c.id) {
                buildFigure(c, SKY_RADIUS).also {
                    it.root.enabled = false
                    p.addChild(it.root)
                }
            }
        shownFigure = figure
        loadArt(c, figure)
        // A turn still running, or a look still awaited, for an earlier pick must not reveal it.
        rig.onTurnFinished = null
        p.cancelGaze()
        when {
            // The first pick, made on Explore while the sky is still hidden: the sky is turned to
            // it at once, before it appears, and it is drawn once the panels have appeared.
            skyHidden -> {
                rig.snapTo(facing(c, pick.from))
                p.applySkyRig(rig)
                skyFrom = pick.from
                snapshotFlow { session.panelsShown }.first { it }
            }
            pick.from != skyFrom -> {
                skyFrom = pick.from
                rig.onTurnFinished = { revealWhenSeen(c, figure) }
                rig.turnTo(facing(c, pick.from))
                sounds.hemisphereChange()
                return
            }
            previousShowing -> delay((DISSOLVE_SECONDS * 1000).toLong())
        }
        revealWhenSeen(c, figure)
    }

    // "Show me": turns the sky to bring the selected constellation in front, from the pole it is
    // shown from. A figure still waiting to be looked at is then drawn as it comes into view.
    // Requests made before this Stage opened are not replayed.
    var showMeHandled by remember { mutableStateOf(session.showMeRequests) }
    LaunchedEffect(pivot, session.showMeRequests) {
        if (session.showMeRequests == showMeHandled) return@LaunchedEffect
        val rig = pivot?.components?.get(SkyRigComponent::class.java) ?: return@LaunchedEffect
        showMeHandled = session.showMeRequests
        val c = session.selected ?: return@LaunchedEffect
        rig.turnTo(facing(c, skyFrom ?: session.hemisphere))
    }

    // The facts panel's toggle: the key stars' flares show or hide, now and for the next picks.
    LaunchedEffect(flares, session.keyStarsShown) { flares?.setShown(session.keyStarsShown) }

    // Every pick from the panels, including the one made before this Stage was ready.
    LaunchedEffect(pivot, session.pick) { session.pick?.let { show(it) } }

    SpatialView(
        modifier =
            Modifier.pointerInput(pivot, shellTarget, viewContent) {
                val p = pivot ?: return@pointerInput
                val target = shellTarget ?: return@pointerInput
                val content = viewContent ?: return@pointerInput
                val rig = p.components[SkyRigComponent::class.java] ?: return@pointerInput
                detectSpatialDragGesture(
                    context = context,
                    targetedToEntity = TargetEntity.hit(target),
                    onDragStart = { location, _ -> rig.onDragStart(location, content, p) },
                    onDragEnd = { rig.onDragEnd() },
                    onDragCancel = { rig.onDragEnd() },
                ) { drag ->
                    rig.onDrag(drag, content, p)
                }
            }
                // The panels' grab bar, caught on its collider the same way: in this view's own
                // space, which stays put while the panels follow the drag.
                .pointerInput(panels.barTarget, viewContent) {
                    val target = panels.barTarget ?: return@pointerInput
                    val content = viewContent ?: return@pointerInput
                    detectSpatialDragGesture(
                        context = context,
                        targetedToEntity = TargetEntity.hit(target),
                        onDragStart = { location, _ -> panels.onBarDragStart(location, content) },
                        onDragEnd = { panels.onBarDragEnd() },
                        onDragCancel = { panels.onBarDragEnd() },
                    ) { drag ->
                        panels.onBarDrag(drag, content)
                    }
                },
        attachments = {
            panels.attachments(this)
            // No size: it wraps its label exactly, with no empty surface round it (see GuideHintBubble).
            AttachmentPanel(id = GUIDE_HINT_PANEL_ID) { GuideHintPanel() }
        },
        initial = { content, attachments ->
            viewContent = content
            // First the room dims into the night: the dome fades in over it before anything else,
            // while the panels and the sky scene load behind it.
            val backdrop = backdrop().also { it.setOpacityNow(0f) }
            content.addEntity(backdrop)
            backdrop.fadeTo(1f, BACKDROP_FADE_SECONDS)
            dome = backdrop
            // The panels before the (slower) sky scene, so the welcome is never kept waiting for it.
            panels.setUp(content, attachments)

            val scene = loadEditorScene()
            // The guide's look rides in the scene on swatches, hidden before it shows (GuideAurora.kt).
            val guideFx = scene.takeGuideFx()
            val guideSounds = runCatching { loadGuideSounds() }.onFailure { Log.e(TAG, "guide sounds failed", it) }.getOrNull()
            // So does the key stars' flare, in the panel's star hues made bolder for the sky (onSky).
            val keyStarFx = scene.takeKeyStarFx()
            val keyStars =
                keyStarFx?.let { material ->
                    KeyStarFlares(
                        material,
                        spotsOf = { id -> session.keyStarSpots[id].orEmpty() },
                        tintOf = { id, name -> keyStarTint(session.infos[id]?.keyStars?.firstOrNull { it.name == name }?.tint).ordinal },
                        radius = SKY_RADIUS,
                    ).apply { setPalette(StarTint.entries.map { it.color.onSky().toLinearColor3() }) }
                }
            val skyPivot = scene.findEntity("SkyPivot") ?: error("StarSky scene has no SkyPivot")
            val sky = skyPivot.findEntity("Sky") ?: error("StarSky scene has no Sky")
            skyPivot.components[TransformComponent::class.java]?.setPosition(Vector3(0f, EYE_HEIGHT, 0f))
            sky.components[TransformComponent::class.java]?.setScaleVector(Vector3(SKY_RADIUS))
            val rig = SkyRigComponent()
            skyPivot.components.set(rig)
            skyPivot.trackGaze(hmd)
            // A star that leads the user's eyes to a constellation they have not found (GuideStar.kt).
            guideFx?.let { skyPivot.attachGuideStar(SKY_RADIUS, it, guideSounds) }
            // And its words, over it: "Follow me", "Drag to rotate the sky" (GuideHints.kt).
            attachments.entity(id = GUIDE_HINT_PANEL_ID)?.let { skyPivot.attachGuideHints(it, hintHalfHeight) }
            // Turned to the first pick when it comes, while still hidden (see show).
            rig.snapTo(SkyAngles(0.0, baseTiltFor(session.hemisphere), 0.0, 0.0))
            skyFrom = session.hemisphere
            skyPivot.applySkyRig(rig)

            // The stars wait, off, for the dome to hide the room; the platform stays hidden until
            // Explore, in front of the dome.
            sky.enabled = false
            // The stars twinkle (see SkyTwinkle.kt), at the app's values.
            if (!sky.applyTwinkle()) Log.w(TAG, "the sky has no twinkle shader")
            val floor = scene.findEntity("Platform")?.also { it.hidePlatform() }
            if (floor == null) Log.w(TAG, "StarSky scene has no Platform")
            // Lit by the night, not by the user's room (see NightLighting.kt).
            val light = loadNightLight()?.also { content.addEntity(it) }
            floor?.litBy(light)
            // Its environment turns with the sky, round the vertical only (see applySkyRig).
            rig.light = light?.components?.get(ImageBasedLightComponent::class.java)
            skyPivot.applySkyRig(rig)
            content.addEntity(scene)
            // Their shaders, drawn once unseen now, behind the dimming, so they are compiled before
            // the guide first shows or the first flares ignite, not on that frame (ShaderWarmUp.kt).
            content.addEntity(shaderWarmUp(listOfNotNull(guideFx?.head, guideFx?.trail, keyStarFx), hmd))
            content.addEntity(dragShell().also { shellTarget = it })
            keyStars?.let { content.addEntity(keyStarFlareDriver(it)) }
            flares = keyStars
            stars = sky
            platform = floor
            pivot = skyPivot
            session.skyPivot = skyPivot
        },
    )
}

/**
 * A near-black navy dome hiding the user's room: the night before the stars. It stands inside the
 * star sphere, so fading it away unveils the stars behind it.
 *
 * Its centre is raised [DOME_LIFT] above the eyes so that, translucent while it fades, it is still
 * drawn before the platform: translucent things are drawn far to near by their centres, and the
 * platform's centre is at the user's feet. Centred on the eyes instead, it would be drawn after the
 * platform and, behind it by depth, would not be drawn there at all, leaving the stars showing
 * through a platform still fading in. One flat colour, so the offset does not show.
 */
private fun backdrop(): Entity =
    ModelEntity(
            MeshResource.createSphere(SKY_RADIUS * DOME_RADIUS_FRACTION),
            // Transparent rather than opaque, so it can fade in.
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setCullingMode(MaterialCullingMode.NONE)
                setBaseColor(BACKDROP_COLOR)
            },
        )
        .apply { components[TransformComponent::class.java]?.setPosition(Vector3(0f, EYE_HEIGHT + DOME_LIFT, 0f)) }

/**
 * The drag target. A sphere collider around the user never reports hits — the ray starts inside
 * it — so this is a shell of thin boxes facing the user, each hit from its outside. It does not
 * rotate with the sky, so it stays a stable target.
 */
private fun dragShell(): Entity =
    Entity().apply {
        components[TransformComponent::class.java]?.setPosition(Vector3(0f, EYE_HEIGHT, 0f))
        components.set(CollisionComponent(collisionShape = dragShellShapes(), physicsMaterial = PhysicsMaterialResource()))
        components.set(InteractableComponent())
    }

/**
 * Boxes tiling a sphere of [SHELL_RADIUS] around the origin: rings at several elevations plus a
 * cap overhead, each box tangent to the sphere and thin along the radius.
 */
private fun dragShellShapes(): List<ShapeResource> {
    val shapes = mutableListOf<ShapeResource>()
    val perRing = 16
    val width = (2 * Math.PI * SHELL_RADIUS / perRing).toFloat() * 1.1f
    for (elevationDeg in listOf(-30f, 0f, 30f, 60f)) {
        val el = Math.toRadians(elevationDeg.toDouble()).toFloat()
        val ringWidth = width * kotlin.math.cos(el).coerceAtLeast(0.5f)
        val height = (SHELL_RADIUS * Math.PI / 6).toFloat() * 1.1f
        for (i in 0 until perRing) {
            val az = (2 * Math.PI * i / perRing).toFloat()
            // Box faces +Z by default; turn it to face the centre, then tilt it up.
            val rotation = (Quat(Vector3.UP, az) * Quat(Vector3(1f, 0f, 0f), el)).normalize()
            val center = rotation.rotateVector(Vector3(0f, 0f, -SHELL_RADIUS))
            shapes +=
                ShapeResource.createBox(Vector3(ringWidth, height, 0.5f))
                    .offsetByTranslationAndRotation(rotation, center)
        }
    }
    shapes +=
        ShapeResource.createBox(Vector3(SHELL_RADIUS, 0.5f, SHELL_RADIUS))
            .offsetByTranslation(Vector3(0f, SHELL_RADIUS * 0.97f, 0f))
    return shapes
}

/**
 * Switches the dome between opaque, for while it stands complete, and transparent, for its fades.
 * Opaque, it is drawn before everything translucent and hides the stars behind it by depth, so the
 * platform blends over the dome rather than over the stars. Translucent, for its fades, it relies
 * on its raised centre for that instead (see [backdrop]).
 */
private fun Entity.setDomeOpaque(opaque: Boolean) {
    val material = components[ModelComponent::class.java]?.materials?.get(0) as? UnlitMaterial ?: return
    material.setBlendingMode(if (opaque) BlendingMode.OPAQUE else BlendingMode.TRANSPARENT)
}

private val BACKDROP_COLOR = Color4(0.012f, 0.018f, 0.055f, 1f)

/** A key star's tint from its colour name in the texts; white if it has none. */
private fun keyStarTint(name: String?): StarTint = name?.let { starTintOf(it) } ?: StarTint.White

/**
 * A panel star tint as its flare shows it on the sky: the same hue, more saturated. The panel's
 * tints are pastels, which read well on glass but on the sky made a blue key star look like the
 * blue-white stars all round it. Saturation s becomes 1 − (1 − s)^[SKY_TINT_SATURATION]: pale blue
 * (s 0.21) → 0.51, orange (0.46) → 0.84; white stays white.
 */
private fun androidx.compose.ui.graphics.Color.onSky(): androidx.compose.ui.graphics.Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt(), hsv)
    hsv[1] = 1f - Math.pow((1f - hsv[1]).toDouble(), SKY_TINT_SATURATION).toFloat()
    return androidx.compose.ui.graphics.Color(android.graphics.Color.HSVToColor(hsv))
}

/** How much more saturated a key star's flare is than its panel tint ([onSky]); 1 leaves it as is. */
private const val SKY_TINT_SATURATION = 3.0

/** A panel colour (sRGB) as the linear colour the flare shader works in. */
private fun androidx.compose.ui.graphics.Color.toLinearColor3(): Color3 {
    fun linear(c: Float) = if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    return Color3(linear(red), linear(green), linear(blue))
}

/**
 * The dome's radius, as a fraction of the star sphere's, and how far its centre is raised: with
 * both, it stays inside the star sphere (lift + radius < [SKY_RADIUS]) and around the platform.
 */
private const val DOME_RADIUS_FRACTION = 0.8f
private const val DOME_LIFT = 5f

/** As the Stage opens, the dome fades in over the user's room, from 0 to fully opaque. */
private const val BACKDROP_FADE_SECONDS = 1.0f

/**
 * The sky's reveal after Explore: it waits for the welcome to fade away (the panels'
 * LEAVE_SECONDS), the platform spreads out, then the stars fade in, [STARS_AFTER_PLATFORM_SECONDS]
 * after the platform starts: less than [PLATFORM_REVEAL_SECONDS] overlaps the two.
 */
private const val SKY_AFTER_EXPLORE_SECONDS = 0.6f
private const val PLATFORM_REVEAL_SECONDS = 2.5f
private const val STARS_AFTER_PLATFORM_SECONDS = 1.5f
private const val SKY_FADE_SECONDS = 2.5f

private const val TAG = "StarStories"
private const val SKY_RADIUS = 30f
private const val SHELL_RADIUS = 20f
private const val EYE_HEIGHT = 1.5f
