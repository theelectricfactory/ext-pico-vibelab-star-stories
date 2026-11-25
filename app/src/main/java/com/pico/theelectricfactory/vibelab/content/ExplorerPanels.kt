package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.AttachmentPanelBuilder
import com.pico.spatial.ui.foundation.content.SpatialViewAttachments
import com.pico.spatial.ui.geometry.Offset3D
import com.pico.spatial.ui.foundation.gesture.SpatialDragValue
import com.pico.spatial.ui.foundation.gesture.detectDragGestures
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.theelectricfactory.vibelab.content.sky.FadeComponent
import com.pico.theelectricfactory.vibelab.content.sky.FadeSystem
import com.pico.theelectricfactory.vibelab.content.sky.Hemisphere
import com.pico.theelectricfactory.vibelab.content.sky.SkyRigComponent
import com.pico.theelectricfactory.vibelab.content.sky.TITLE_IBL
import com.pico.theelectricfactory.vibelab.content.sky.TITLE_LIGHT_EXPONENT
import com.pico.theelectricfactory.vibelab.content.sky.GuideHintSignal
import com.pico.theelectricfactory.vibelab.content.sky.LessonAnchor
import com.pico.theelectricfactory.vibelab.content.sky.beginDrag
import com.pico.theelectricfactory.vibelab.content.sky.fadeTo
import com.pico.theelectricfactory.vibelab.content.sky.finishFade
import com.pico.theelectricfactory.vibelab.content.sky.litBy
import com.pico.theelectricfactory.vibelab.content.sky.loadNightLight
import com.pico.theelectricfactory.vibelab.content.sky.onDragEnd
import com.pico.theelectricfactory.vibelab.content.sky.onForwardedDrag
import com.pico.theelectricfactory.vibelab.content.sky.setOpacityNow
import com.pico.theelectricfactory.vibelab.R
import com.pico.theelectricfactory.vibelab.i18n.AppLanguageSetting
import com.pico.theelectricfactory.vibelab.i18n.tr
import kotlin.math.sqrt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The app's panels, in the sky Stage (StarStoriesStage.kt), all under one entity — the rig — that
 * the grab bar under the explorer's panels moves round the user ([grabBar]); the welcome has none.
 *
 * The row's panels stand on one line by their bottom edges, whatever their heights: each wraps its
 * content, measures it ([Measured]), and is raised half of it above the line, its entity being
 * its centre. Nothing here assumes how tall the system makes a surface or which point of it it
 * hangs from: in the Stage, fixed 1200 dp surfaces with their content at the bottom left the row
 * far lower than laid out, and anchoring them by their bottom edge did not help.
 *
 * Journey: the welcome — the 3D title over the hemisphere choice — floats in the user's room →
 * *Explore* swaps it for three panels across: the constellation list, its story and its facts.
 * Two round buttons stand beside the grab bar, on its right: Settings and Leave. Either
 * opens a fourth panel at the end of the row (SettingsPanel.kt, LeavePanel.kt): the buttons go,
 * the row slides over to stay centred, and the panel settles in; closing it reverses that. Leave
 * closes the Stage, and with it the app.
 *
 * The Stage owns the one SpatialView; this hands it [ExplorerPanels.attachments] and
 * [ExplorerPanels.setUp]. Positions are meters in the rig's frame (+Y up, +Z towards the user),
 * laid out round its origin as the volume they once lived in was round its centre. State lives in
 * [StarStoriesSession], shared with the sky; the panels stay stateless.
 *
 * Every panel's content reads the state it shows itself: each attachment is its own composition,
 * built by a builder that is not composable, so values captured from here can go stale in it.
 */
internal class ExplorerPanels {
    /** The panels, for the Stage's SpatialView `attachments`. */
    var attachments: AttachmentPanelBuilder.() -> Unit = {}
        internal set

    /** Adds the rig, the title and the panels to the Stage's content: call from its SpatialView's `initial`. */
    var setUp: suspend (content: SpatialViewContent, attachments: SpatialViewAttachments) -> Unit = { _, _ -> }
        internal set

    /**
     * The grab bar, a 3D entity with a generous collider, for the Stage's SpatialView to detect
     * drags on (a spatial drag targeted at it), as it does the sky's: in the view's own, fixed
     * space, not the bar's, which moves under the pointer. Null until set up.
     */
    var barTarget by mutableStateOf<Entity?>(null)
        internal set

    /** The bar's drag, from the Stage's detector: where it started, each step, and its end. */
    var onBarDragStart: (location: Offset3D, content: SpatialViewContent) -> Unit = { _, _ -> }
        internal set
    var onBarDrag: (drag: SpatialDragValue, content: SpatialViewContent) -> Unit = { _, _ -> }
        internal set
    var onBarDragEnd: () -> Unit = {}
        internal set
}

/** A grab bar drag under way: the pointer in the view's pixels, where it and the rig started. */
private class BarDrag {
    var pointer = Vector3.ZERO
    var grabbedAt: Vector3? = null
    var rigFrom: Vector3? = null
}

/**
 * The panels and everything that drives them, for as long as the calling composition (the Stage)
 * lives. [hmd] is the Stage's head tracking: the rig turns to face the user as they move it.
 */
@Composable
internal fun rememberExplorerPanels(hmd: HMDTrackingProvider): ExplorerPanels {
    val handle = remember { ExplorerPanels() }
    val context = LocalContext.current
    val session = StarStoriesSession
    // Each time the app opens: nothing of an earlier launch in the same process carries over.
    remember { session.startOver() }
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    // The panel entities once loaded, and once placed (which starts the transitions).
    var loaded by remember { mutableStateOf<Map<String, Entity>>(emptyMap()) }
    var panels by remember { mutableStateOf<Map<String, Entity>>(emptyMap()) }
    var title by remember { mutableStateOf<Entity?>(null) }
    var rig by remember { mutableStateOf<Entity?>(null) }
    val barDrag = remember { BarDrag() }
    var welcomeChoice by remember { mutableStateOf(Hemisphere.North) }
    // The fourth panel at the end of the explorer's row, if one is open.
    var side by remember { mutableStateOf(SidePanel.None) }
    // The fourth panel that is showing, or on its way in; null when none is.
    var sideShown by remember { mutableStateOf<String?>(null) }
    // The row as laid out: list, story and facts alone (false), and shifted over to make room for
    // the fourth panel (true), which it places too. And which of the two the row stands at.
    var rowPlaces by remember { mutableStateOf<Map<Boolean, Map<String, Place>>>(emptyMap()) }
    var rowWithSide by remember { mutableStateOf(false) }
    // The row's panels' measured heights, by id, in dp: each is raised half of it above the line.
    val heights = remember { mutableStateMapOf<String, Dp>() }
    // Each panel's latest fade, by id, for the Compose side of it (see [Faded]).
    val panelFades = remember { mutableStateMapOf<String, PanelFade>() }

    // Panels are laid out in dp but placed in meters; and a panel without a size is capped at the
    // container's view, so each gets an explicit size in pixels with its content placed in it.
    val density = LocalDensity.current
    val lengths = LocalPhysicalLengthConverter.current
    fun meters(dp: Dp) = lengths.dpToLength(dp, LengthUnit.Meters)
    fun panelSize(dp: DpSize) = with(density) { IntSize(dp.width.roundToPx(), dp.height.roundToPx()) }
    // Where the buttons beside the grab bar begin, from the bar's centre (meters, the rig's frame).
    fun barButtonsStart() = meters(GRAB_BAR_SIZE.width) * EXPLORE_SCALE / 2 + meters(BAR_BUTTONS_GAP) * EXPLORE_SCALE
    // A row panel's place with its entity, its centre, half its measured height above [place]'s
    // y, which is the line it stands on.
    fun Place.standing(id: String): Place {
        val half = meters(heights[id] ?: 0.dp) * scale / 2
        return Place(Vector3(position.x, position.y + half, position.z), yawDeg, scale)
    }

    LaunchedEffect(Unit) { session.load(context) }

    // The music and the panels' tap sound live as long as the experience.
    BackgroundMusic()
    OpenUiSounds()

    DisposableEffect(Unit) {
        System.register(FadeSystem::class.java)
        System.register(RigFollowSystem::class.java)
        onDispose {
            System.unregister(FadeSystem::class.java)
            System.unregister(RigFollowSystem::class.java)
        }
    }

    // The welcome waits for the sky's dome to hide the room; bounded, in case it never does.
    var awaitingNight by remember { mutableStateOf(true) }

    // A panel's entity moves it, and its content fades in Compose on the same timing: what an
    // attachment draws does not follow its entity's opacity, not even its being disabled.
    // Once it should be over, each fade is ended where it was heading, whatever happened to it
    // frame by frame; unless a newer fade of that panel has replaced it meanwhile.
    // Opacity only, no grow: scaling an attachment's entity makes the system re-measure, re-lay
    // out and redraw its whole panel on every frame of the fade, which drops the frame rate.
    fun fadePanel(id: String, to: Float, seconds: Float, delay: Float = 0f) {
        val panel = panels[id] ?: return
        val fade = PanelFade(to, seconds, delay)
        panel.fadeTo(to, seconds, delay = delay)
        panelFades[id] = fade
        scope.launch {
            delay(((delay + seconds) * 1000).toLong() + SETTLE_MARGIN_MILLIS)
            if (panelFades[id] !== fade) return@launch
            val was = panel.finishFade()
            if (was != null && was != to) Log.w(TAG, "$id fade stalled at $was, set to $to")
        }
    }

    // Slides list, story and facts to the row without or [withSide] the fourth panel. Only while
    // they are not fading: a fade moves its entity too.
    suspend fun slideRow(withSide: Boolean) {
        val target = rowPlaces[withSide] ?: return
        val moving =
            ROW_PANEL_IDS.mapNotNull { id ->
                val entity = loaded[id] ?: return@mapNotNull null
                val from = entity.components[TransformComponent::class.java]?.position ?: return@mapNotNull null
                val to = target[id]?.standing(id) ?: return@mapNotNull null
                Triple(entity, from, to)
            }
        val start = withFrameNanos { it }
        var u = 0f
        while (u < 1f) {
            u = ((withFrameNanos { it } - start) / 1e9f / SLIDE_SECONDS).coerceIn(0f, 1f)
            val e = SmoothStep.transform(u)
            for ((entity, from, to) in moving) {
                val p = to.position
                entity.components[TransformComponent::class.java]?.setPosition(
                    Vector3(from.x + (p.x - from.x) * e, from.y + (p.y - from.y) * e, from.z + (p.z - from.z) * e)
                )
            }
        }
        for ((entity, _, to) in moving) entity.place(to)
        rowWithSide = withSide
    }

    // The grab bar's drag, as the sky's (SkyRig.kt): the pointer, in the Stage view's pixels, is
    // where the drag started plus every step since; converted to the Stage's space, its travel is
    // where the rig should go, which RigFollowSystem eases it to, facing the user. Kept within
    // reach: never into the user's face nor out of it, never under the floor.
    fun viewPoint(content: SpatialViewContent): Vector3? {
        val root = content.localSpatialCoordinateSpace as? Entity ?: return null
        return content.convertPosition(barDrag.pointer, ViewCoordinateSpace.Local, root)
    }
    fun withinReach(target: Vector3, content: SpatialViewContent): Vector3 {
        val y = target.y.coerceIn(RIG_MIN_HEIGHT, RIG_MAX_HEIGHT)
        val root = content.localSpatialCoordinateSpace as? Entity
        if (root == null || hmd.state != DataProvider.State.STARTED) return Vector3(target.x, y, target.z)
        val head = root.convertPositionFrom(hmd.latestData.hmdPose.position, null)
        val dx = target.x - head.x
        val dz = target.z - head.z
        val d = sqrt(dx * dx + dz * dz)
        if (d < 1e-3f) return Vector3(target.x, y, target.z)
        val kept = d.coerceIn(RIG_MIN_DISTANCE, RIG_MAX_DISTANCE) / d
        return Vector3(head.x + dx * kept, y, head.z + dz * kept)
    }
    handle.onBarDragStart = { location, content ->
        barDrag.pointer = Vector3(location.x, location.y, location.z)
        barDrag.grabbedAt = viewPoint(content)
        barDrag.rigFrom = rig?.components?.get(TransformComponent::class.java)?.position
        rig?.components?.get(RigFollowComponent::class.java)?.dragging = true
        handle.barTarget?.setBarColor(GRAB_BAR_HELD)
    }
    handle.onBarDrag = { drag, content ->
        barDrag.pointer += Vector3(drag.dragAmount.x, drag.dragAmount.y, drag.dragAmount.z)
        val from = barDrag.grabbedAt
        val rigFrom = barDrag.rigFrom
        val now = viewPoint(content)
        val follow = rig?.components?.get(RigFollowComponent::class.java)
        if (from != null && rigFrom != null && now != null && follow != null) {
            follow.target = withinReach(rigFrom + (now - from), content)
        }
    }
    handle.onBarDragEnd = {
        // Let go: the rig settles where it was heading.
        rig?.components?.get(RigFollowComponent::class.java)?.dragging = false
        barDrag.grabbedAt = null
        handle.barTarget?.setBarColor(GRAB_BAR_REST)
    }

    fun explore(h: Hemisphere) {
        if (session.exploring || session.constellations.isEmpty()) return
        side = SidePanel.None
        session.exploring = true
        session.chooseHemisphere(h)
    }

    // The welcome and the explorer take turns, each in sequence:
    // - welcome: the title rises into view, then the hemisphere panel settles in under it;
    // - explore: both fade away, the sky appears (platform, then stars), and once it is showing the
    //   list, the story and the facts settle in; only then does the sky draw the first constellation.
    // The grab bar comes and goes with the explorer's row.
    LaunchedEffect(panels, title, session.exploring) {
        if (panels.isEmpty()) return@LaunchedEffect
        val rise = meters(APPEAR_RISE)
        side = SidePanel.None
        if (session.exploring) {
            title?.fadeTo(0f, LEAVE_SECONDS, rise = rise)
            fadePanel(WELCOME_PANEL_ID, 0f, LEAVE_SECONDS)
            snapshotFlow { session.skyShown }.first { it }
            fadePanel(LIST_PANEL_ID, 1f, APPEAR_SECONDS)
            fadePanel(STORY_PANEL_ID, 1f, APPEAR_SECONDS, delay = STAGGER_SECONDS)
            fadePanel(FACTS_PANEL_ID, 1f, APPEAR_SECONDS, delay = 2 * STAGGER_SECONDS)
            handle.barTarget?.fadeTo(1f, APPEAR_SECONDS, delay = STAGGER_SECONDS, grow = APPEAR_GROW)
            // The buttons come with the facts panel they stand by.
            fadePanel(SETTINGS_BUTTON_ID, 1f, APPEAR_SECONDS, delay = 2 * STAGGER_SECONDS)
            fadePanel(LEAVE_BUTTON_ID, 1f, APPEAR_SECONDS, delay = 2 * STAGGER_SECONDS)
            delay(((2 * STAGGER_SECONDS + APPEAR_SECONDS) * 1000).toLong())
            session.panelsShown = true
        } else {
            session.panelsShown = false
            fadePanel(LIST_PANEL_ID, 0f, LEAVE_SECONDS)
            fadePanel(STORY_PANEL_ID, 0f, LEAVE_SECONDS)
            fadePanel(FACTS_PANEL_ID, 0f, LEAVE_SECONDS)
            fadePanel(SETTINGS_BUTTON_ID, 0f, LEAVE_SECONDS)
            fadePanel(LEAVE_BUTTON_ID, 0f, LEAVE_SECONDS)
            // Faded out, it is disabled, and so is its collider.
            handle.barTarget?.fadeTo(0f, LEAVE_SECONDS, grow = APPEAR_GROW)
            if (awaitingNight) {
                withTimeoutOrNull(NIGHT_WAIT_MILLIS) { snapshotFlow { session.backdropShown }.first { it } }
                awaitingNight = false
            }
            title?.fadeTo(1f, TITLE_APPEAR_SECONDS, delay = INTRO_DELAY_SECONDS, rise = rise)
            fadePanel(WELCOME_PANEL_ID, 1f, WELCOME_APPEAR_SECONDS, delay = INTRO_DELAY_SECONDS + WELCOME_AFTER_TITLE_SECONDS)
        }
    }

    // The fourth panel: opening one, the row slides over and it settles in at the row's end;
    // opening the other instead, the first goes before the second comes, so the two never overlap;
    // closing it, it goes and the row slides back. The Settings and Leave buttons stay all along,
    // so either panel is one tap away whatever is open.
    LaunchedEffect(panels, side) {
        if (panels.isEmpty()) return@LaunchedEffect
        val open = side.panelId
        val leaving = sideShown?.takeIf { it != open }
        for (id in listOf(SETTINGS_PANEL_ID, LEAVE_PANEL_ID)) if (id != open) fadePanel(id, 0f, LEAVE_SECONDS)
        if (open != null) {
            if (leaving != null) delay((LEAVE_SECONDS * 1000).toLong())
            if (!rowWithSide) slideRow(withSide = true)
            fadePanel(open, 1f, APPEAR_SECONDS)
            sideShown = open
        } else {
            sideShown = null
            if (rowWithSide) {
                delay((LEAVE_SECONDS * 1000).toLong() + SETTLE_MARGIN_MILLIS)
                slideRow(withSide = false)
            }
        }
    }

    // A row panel whose content changes height (another constellation's texts, a search) is raised
    // or lowered to keep its bottom on the line.
    LaunchedEffect(panels) {
        if (panels.isEmpty()) return@LaunchedEffect
        snapshotFlow { heights.toMap() }.collect {
            val row = rowPlaces[rowWithSide] ?: return@collect
            val sides = rowPlaces[true] ?: return@collect
            for (id in ROW_PANEL_IDS + SIDE_PANEL_IDS) {
                val place = (if (id in SIDE_PANEL_IDS) sides[id] else row[id]) ?: continue
                loaded[id]?.setHeightTo(place.standing(id).position.y)
            }
        }
    }

    // The guide's drag lesson (GuideHints.kt) stands centred over the middle panel, a gap above its
    // top edge, wherever the row is; its height changes with the constellation's texts.
    LaunchedEffect(loaded) {
        val story = loaded[STORY_PANEL_ID] ?: return@LaunchedEffect
        snapshotFlow { heights[STORY_PANEL_ID] ?: 0.dp }.collect { h ->
            GuideHintSignal.lessonAnchor = LessonAnchor(story, meters(h / 2 + LESSON_GAP))
        }
    }
    DisposableEffect(Unit) { onDispose { GuideHintSignal.lessonAnchor = null } }

    // Laid out once everything is loaded, in the rig's frame.
    LaunchedEffect(loaded, title) {
        val t = title ?: return@LaunchedEffect
        if (loaded.isEmpty()) return@LaunchedEffect

        // The welcome: the title stands on the glass panel, the pair centred on the rig. The
        // panel is drawn at [WELCOME_SCALE] and brought [WELCOME_FORWARD] towards the user.
        val titleScale = meters(TITLE_WIDTH) / TITLE_MODEL_WIDTH
        val titleHeight = TITLE_MODEL_HEIGHT * titleScale
        val welcomeHeight = meters(WELCOME_CONTENT_HEIGHT) * WELCOME_SCALE
        val groupTop = (welcomeHeight + meters(TITLE_GAP) + titleHeight) / 2
        val welcomeY = groupTop - titleHeight - meters(TITLE_GAP) - welcomeHeight / 2
        t.place(Place(Vector3(0f, groupTop - titleHeight / 2 + meters(TITLE_LIFT), 0f), 0f, titleScale))
        loaded[WELCOME_PANEL_ID]?.place(Place(Vector3(0f, welcomeY, meters(WELCOME_FORWARD)), 0f, WELCOME_SCALE))

        // The explorer: list, story and facts three across, and the fourth panel's room after the
        // facts, the row shifted over to keep all four centred. These places are on the line
        // ([bottom]); each panel's entity stands half its height above it ([standing]).
        val bottom = -meters(ROW_FRAME_HEIGHT / 2 - EXPLORE_BOTTOM_MARGIN)
        val z = -meters(EXPLORE_CENTRE_DEPTH)
        val gap = meters(EXPLORE_PANEL_GAP)
        val triptych =
            threeAcross(
                bottom = bottom,
                z = z,
                left = LIST_PANEL_ID to meters(CONSTELLATIONS_PANEL_WIDTH),
                middle = STORY_PANEL_ID to meters(DETAIL_PANEL_WIDTH),
                right = FACTS_PANEL_ID to meters(DETAIL_PANEL_WIDTH),
                gap = gap,
            )
        val a = Math.toRadians(EXPLORE_ANGLE_DEG.toDouble())
        val cos = kotlin.math.cos(a).toFloat()
        val sin = kotlin.math.sin(a).toFloat()
        val wing = meters(DETAIL_PANEL_WIDTH) * EXPLORE_SCALE
        val hinge = wing / 2 + gap
        // The facts panel's outer bottom corner, and the list's outer edge (see [threeAcross]).
        val factsCorner = Vector3(hinge + wing * cos, bottom, z + wing * sin)
        val listOuter = -(hinge + meters(CONSTELLATIONS_PANEL_WIDTH) * EXPLORE_SCALE * cos)
        val fourth =
            nextInRow(
                corner = factsCorner,
                yawDeg = -EXPLORE_ANGLE_DEG,
                gap = gap,
                width = meters(SIDE_PANEL_WIDTH) * EXPLORE_SCALE,
                y = triptych.getValue(FACTS_PANEL_ID).position.y,
            )
        val shift = -(listOuter + fourth.outerX) / 2
        fun Place.shifted() = Place(Vector3(position.x + shift, position.y, position.z), yawDeg, scale)
        rowPlaces =
            mapOf(
                false to triptych,
                true to triptych.mapValues { it.value.shifted() } + mapOf(SETTINGS_PANEL_ID to fourth.place.shifted(), LEAVE_PANEL_ID to fourth.place.shifted()),
            )
        for ((id, place) in rowPlaces.getValue(rowWithSide)) loaded[id]?.place(place.standing(id))
        // The fourth panels stand at the row's end even while the row does not make room for them:
        // they only show once it does.
        for (id in SIDE_PANEL_IDS) loaded[id]?.place(rowPlaces.getValue(true).getValue(id).standing(id))

        // One grab bar under the whole row, centred: the row stays centred on the rig with or
        // without its fourth panel. Settings and Leave beside it on its right, centred on it.
        val barY = bottom - meters(BAR_GAP) * EXPLORE_SCALE - meters(GRAB_BAR_SIZE.height) * EXPLORE_SCALE / 2
        handle.barTarget?.place(Place(Vector3(0f, barY, z), 0f, 1f))
        val button = meters(ROUND_BUTTON_SIZE) * EXPLORE_SCALE
        val firstButton = barButtonsStart() + button / 2
        loaded[SETTINGS_BUTTON_ID]?.place(Place(Vector3(firstButton, barY, z), 0f, EXPLORE_SCALE))
        loaded[LEAVE_BUTTON_ID]?.place(Place(Vector3(firstButton + button + meters(ROUND_BUTTON_GAP) * EXPLORE_SCALE, barY, z), 0f, EXPLORE_SCALE))
        panels = loaded
    }

    handle.setUp = { content, attachments ->
        // The rig: in front of the user (the Stage's −Z, where they faced as it opened), at eye
        // height, facing them. Everything below hangs from it, hidden until placed and faded in.
        val r =
            Entity().apply {
                setName("PanelRig")
                components[TransformComponent::class.java]?.setPosition(Vector3(0f, RIG_HEIGHT, -RIG_DISTANCE))
            }
        r.components.set(RigFollowComponent().also { it.hmd = hmd })
        content.addEntity(r)
        rig = r
        // The grab bar, placed with the layout; hidden (and off) until the explorer shows.
        // Its reach runs from far out on its left to just short of the buttons on its right, which
        // it must not cover: in front of them, it would take their taps.
        val reachLeft = -meters(BAR_REACH.width) * EXPLORE_SCALE / 2
        val reachRight = barButtonsStart() - meters(BAR_REACH_CLEARANCE) * EXPLORE_SCALE
        val barHeight = meters(GRAB_BAR_SIZE.height) * EXPLORE_SCALE
        handle.barTarget =
            grabBar(
                // As deep as it is tall: rounded by half of that, it is a pill all round.
                size = Vector3(meters(GRAB_BAR_SIZE.width) * EXPLORE_SCALE, barHeight, barHeight),
                rim = meters(PANEL_STROKE_WIDTH) * EXPLORE_SCALE,
                reach = Vector3(reachRight - reachLeft, meters(BAR_REACH.height) * EXPLORE_SCALE, BAR_REACH_DEPTH),
                reachOffset = Vector3((reachLeft + reachRight) / 2, -meters(BAR_REACH_DROP) * EXPLORE_SCALE, 0f),
            ).also {
                it.setOpacityNow(0f)
                r.addChild(it)
            }
        title =
            loadTitleModel().also {
                it.setOpacityNow(0f)
                r.addChild(it)
                // Its chrome lit by its own steel-grey night, not by the user's room (see NightLighting.kt).
                it.litBy(loadNightLight(TITLE_IBL, TITLE_LIGHT_EXPONENT)?.also { light -> content.addEntity(light) })
            }
        val found = mutableMapOf<String, Entity>()
        for (id in ALL_PANEL_IDS) {
            attachments.entity(id = id)?.let { panel ->
                panel.setOpacityNow(0f)
                r.addChild(panel)
                found[id] = panel
            }
        }
        loaded = found
    }

    handle.attachments = {
        AttachmentPanel(id = WELCOME_PANEL_ID, size = panelSize(WELCOME_PANEL_SIZE)) {
            Centered {
                Faded(panelFades[WELCOME_PANEL_ID]) {
                    WelcomePanel(
                        selected = welcomeChoice,
                        onSelect = { welcomeChoice = it },
                        onExplore = { explore(welcomeChoice) },
                    )
                }
            }
        }
        AttachmentPanel(id = LIST_PANEL_ID) {
            OnLine(LIST_PANEL_ID, fade = panelFades[LIST_PANEL_ID], heights = heights) {
                val hemisphere = session.hemisphere
                // Read here, in the panel's own composition, so it follows a change of language.
                val language = AppLanguageSetting.current
                // The search tag reads as the hemisphere toggle does.
                val otherSky = tr(if (hemisphere.other() == Hemisphere.North) R.string.sky_north else R.string.sky_south)
                ConstellationsPanel(
                    hemisphere = hemisphere,
                    constellations = session.listed(language),
                    nameOf = { c -> session.nameOf(c, language) },
                    selectedId = session.selected?.id,
                    query = session.query,
                    onQuery = { session.query = it },
                    tagOf = { c -> if (c.isListedIn(hemisphere)) null else otherSky },
                    onHemisphere = { h -> if (h != hemisphere) session.chooseHemisphere(h) },
                    onSelect = { c -> session.select(c) },
                    modifier = Modifier.heightIn(min = ROW_PANEL_HEIGHT),
                )
            }
        }
        AttachmentPanel(id = STORY_PANEL_ID) {
            OnLine(STORY_PANEL_ID, fade = panelFades[STORY_PANEL_ID], heights = heights) {
                val language = AppLanguageSetting.current
                session.selected?.let { c ->
                    StoryPanel(
                        constellation = c,
                        name = session.nameOf(c, language),
                        info = session.infoOf(c.id, language),
                        onShowMe = session::showMe,
                        modifier = Modifier.heightIn(min = ROW_PANEL_HEIGHT),
                    )
                }
            }
        }
        AttachmentPanel(id = FACTS_PANEL_ID) {
            OnLine(FACTS_PANEL_ID, fade = panelFades[FACTS_PANEL_ID], heights = heights) {
                // Empty, and so invisible, for a constellation whose texts are not written yet.
                session.selected?.let { c ->
                    session.infoOf(c.id, AppLanguageSetting.current)?.let {
                        FactsPanel(
                            info = it,
                            keyStarsShown = session.keyStarsShown,
                            onKeyStarsShown = session::showKeyStars,
                            modifier = Modifier.heightIn(min = ROW_PANEL_HEIGHT),
                        )
                    }
                }
            }
        }
        AttachmentPanel(id = SETTINGS_BUTTON_ID, size = panelSize(DpSize(ROUND_BUTTON_SURFACE, ROUND_BUTTON_SURFACE))) {
            BottomAligned(fade = panelFades[SETTINGS_BUTTON_ID], alignment = Alignment.Center) {
                RoundIconButton(icon = painterResource(R.drawable.ic_settings), description = tr(R.string.settings), onClick = { side = side.toggled(SidePanel.Settings) })
            }
        }
        AttachmentPanel(id = LEAVE_BUTTON_ID, size = panelSize(DpSize(ROUND_BUTTON_SURFACE, ROUND_BUTTON_SURFACE))) {
            BottomAligned(fade = panelFades[LEAVE_BUTTON_ID], alignment = Alignment.Center) {
                RoundIconButton(icon = painterResource(R.drawable.ic_leave), description = tr(R.string.leave), onClick = { side = side.toggled(SidePanel.Leave) })
            }
        }
        AttachmentPanel(id = LEAVE_PANEL_ID) {
            OnLine(LEAVE_PANEL_ID, fade = panelFades[LEAVE_PANEL_ID], heights = heights) {
                LeavePanel(
                    onStay = { side = SidePanel.None },
                    // The Stage is the app's only container: closing it ends the app.
                    onLeave = { scope.launch { navigator.closeStage() } },
                )
            }
        }
        AttachmentPanel(id = SETTINGS_PANEL_ID) {
            OnLine(SETTINGS_PANEL_ID, fade = panelFades[SETTINGS_PANEL_ID], heights = heights) {
                SettingsPanel(
                    language = AppLanguageSetting.current,
                    onLanguage = { AppLanguageSetting.choose(context, it) },
                    music = AudioSettings.music,
                    onMusic = AudioSettings::changeMusic,
                    effects = AudioSettings.effects,
                    onEffects = AudioSettings::changeEffects,
                    onMusicSet = { AudioSettings.save(context) },
                    // A tap at the new level, so the user hears what they set.
                    onEffectsSet = {
                        AudioSettings.save(context)
                        UiSounds.tap()
                    },
                    onDone = { side = SidePanel.None },
                )
            }
        }
    }
    return handle
}

/**
 * A row panel's content, wrapped by its attachment (no fixed surface), faded, and measured into
 * [heights] under [id], in its own dp: what places it on the row's line ([standing]). Hidden, it
 * is not composed and keeps its last height. Drags on it that nobody takes turn the sky.
 */
@Composable
private fun OnLine(id: String, fade: PanelFade?, heights: MutableMap<String, Dp>, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    Faded(fade) {
        Box(
            modifier =
                Modifier.forwardDragsToSky().onSizeChanged { size ->
                    if (size.height > 0) {
                        val h = with(density) { size.height.toDp() }
                        if (heights[id] != h) heights[id] = h
                    }
                }
        ) {
            content()
        }
    }
}

/**
 * Sets this entity's height to [y], and the resting place its fade moves it from too, so a fade
 * under way carries on from there.
 */
private fun Entity.setHeightTo(y: Float) {
    components[TransformComponent::class.java]?.let { t ->
        val p = t.position
        if (kotlin.math.abs(p.y - y) > 1e-5f) t.setPosition(Vector3(p.x, y, p.z))
    }
    components[FadeComponent::class.java]?.let { fade -> fade.basePosition?.let { fade.basePosition = Vector3(it.x, y, it.z) } }
}

/**
 * A panel's content at the bottom of its attachment's fixed-size surface, so panels of different
 * heights stand on one line and grow upwards with their content; or at another [alignment]. The
 * surface around the content is transparent but still takes the ray, so drags there go to the sky
 * ([forwardDragsToSky]).
 */
@Composable
private fun BottomAligned(
    fade: PanelFade?,
    alignment: Alignment = Alignment.BottomCenter,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().forwardDragsToSky(),
        contentAlignment = alignment,
    ) {
        Faded(fade, content)
    }
}

/** A panel's fade, as [fadeTo] was last asked for it. */
private class PanelFade(val to: Float, val seconds: Float, val delay: Float)

/**
 * A panel's content, faded in Compose on its entity's timing ([fade]; hidden until it has one).
 * Not composed at all while fully hidden, so nothing of it — the system glass included — can
 * show before its fade starts.
 */
@Composable
private fun Faded(fade: PanelFade?, content: @Composable () -> Unit) {
    val alpha by
        animateFloatAsState(
            targetValue = fade?.to ?: 0f,
            animationSpec =
                tween(
                    durationMillis = ((fade?.seconds ?: 0f) * 1000).toInt(),
                    delayMillis = ((fade?.delay ?: 0f) * 1000).toInt(),
                    easing = SmoothStep,
                ),
            label = "panel fade",
        )
    if (alpha > 0f) Box(modifier = Modifier.graphicsLayer { this.alpha = alpha }) { content() }
}

/** The easing FadeSystem uses, so a panel's content and its entity move together. */
private val SmoothStep = Easing { u -> u * u * (3f - 2f * u) }

/**
 * While exploring, forwards a drag made on this panel's surface to the sky, as if the sky had been
 * dragged: the panels' surfaces stand between the user and the sky and take the ray even where
 * they show nothing. Whatever the content uses itself (a list's scroll, a button) it keeps, as
 * children see the pointer first; only drags nobody takes reach here. The drag's pixels go to the
 * sky as meters (see [com.pico.theelectricfactory.vibelab.content.sky.onForwardedDrag]).
 */
@Composable
private fun Modifier.forwardDragsToSky(): Modifier {
    val context = LocalContext.current
    val session = StarStoriesSession
    val density = LocalDensity.current
    val lengths = LocalPhysicalLengthConverter.current
    fun meters(px: Float) = lengths.dpToLength((px / density.density).dp, LengthUnit.Meters)
    return pointerInput(session.exploring) {
        if (!session.exploring) return@pointerInput
        // Looked up on every event: the sky may open or close while this listens.
        fun sky(): Pair<Entity, SkyRigComponent>? {
            val pivot = session.skyPivot ?: return null
            val rig = pivot.components[SkyRigComponent::class.java] ?: return null
            return pivot to rig
        }
        // Compose's touch-slop drag, not detectSpatialDragGesture: the spatial one starts as soon
        // as the system reports a drag, possibly before a list in a panel has passed its touch
        // slop, and then takes the pointer from it, so the scroll turned the sky now and then.
        // With the same slop, the child sees each event first and always wins.
        detectDragGestures(
            onDragStart = { sky()?.second?.beginDrag() },
            onDragEnd = { sky()?.second?.onDragEnd() },
            onDragCancel = { sky()?.second?.onDragEnd() },
            context = context,
            targetedToEntity = null,
        ) { _, dragAmount ->
            val (pivot, rig) = sky() ?: return@detectDragGestures
            rig.onForwardedDrag(Vector3(meters(dragAmount.x), meters(dragAmount.y), 0f), pivot)
        }
    }
}

/** A panel's content, centred in its attachment's fixed-size surface. */
@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

/**
 * The frame the explorer's row is laid out in, as the volume it once lived in: the row's bottom
 * stands [EXPLORE_BOTTOM_MARGIN] above this frame's bottom, half of it below the rig's origin.
 */
private val ROW_FRAME_HEIGHT = 1300.dp

/**
 * Where the rig starts, in the Stage (origin at the user's feet, −Z where they faced as it
 * opened): its origin at about eye height, this far ahead. And how far and how high the grab bar
 * may take it: never into the user's face nor out of reach, never under the floor.
 */
private const val RIG_HEIGHT = 1.45f
private const val RIG_DISTANCE = 1.9f
private const val RIG_MIN_DISTANCE = 0.9f
private const val RIG_MAX_DISTANCE = 4f
private const val RIG_MIN_HEIGHT = 0.6f
private const val RIG_MAX_HEIGHT = 2.6f

/** The room between the row's line and the grab bar under it. */
private val BAR_GAP = 70.dp

/** The room between the grab bar's end and the Settings button beside it. */
private val BAR_BUTTONS_GAP = 28.dp

/** How far short of the buttons the bar's reach stops. */
private val BAR_REACH_CLEARANCE = 10.dp

/**
 * Where the grab bar can be caught: far wider and taller than the pill (300 × 28 dp), above all
 * for gaze, which aims less finely than a ray (and the farther the panels, the smaller it looks).
 * Its width here is what it would span centred; on the right it stops short of the buttons. It
 * reaches [BAR_REACH_DROP] further down than up, where there is nothing else to aim at, and
 * barely over the panels above; a little deep, so nothing in front of it takes the gaze first.
 */
private val BAR_REACH = DpSize(900.dp, 300.dp)
private val BAR_REACH_DROP = 90.dp
private const val BAR_REACH_DEPTH = 0.04f

/**
 * The grab bar: a pill in the round buttons' glass colour ([GRAB_BAR_REST]), [size] in meters,
 * rounded by half its height, edged with their rim ([GRAB_BAR_RIM], [rim] wide); with the
 * system's hover highlight (gaze, rays, hands; it reaches the edge too) and a collider of
 * [reach], its centre [reachOffset] from the bar's. It is a 3D entity rather than a panel: a
 * panel's surface would take the gaze from the collider, and a panel's hover cannot show
 * through it.
 */
private fun grabBar(size: Vector3, rim: Float, reach: Vector3, reachOffset: Vector3): Entity =
    pill(size, GRAB_BAR_REST)
        .apply {
            // The edge: the same pill, [rim] larger all round and set back, so from the front only
            // its rim shows round the bar. Set back by more than its extra depth, it never shows
            // in front; drawn far to near, it is drawn first and the bar over it.
            addChild(
                pill(Vector3(size.x + 2 * rim, size.y + 2 * rim, size.z + 2 * rim), GRAB_BAR_RIM).apply {
                    setName("GrabBarRim")
                    components[TransformComponent::class.java]?.setPosition(Vector3(0f, 0f, -2 * rim))
                }
            )
            setName("GrabBar")
            components.set(InteractableComponent())
            components.set(
                CollisionComponent(
                    collisionShape = listOf(ShapeResource.createBox(reach).offsetByTranslation(reachOffset)),
                    physicsMaterial = PhysicsMaterialResource(),
                )
            )
            components.set(HoverEffectComponent())
        }

/** A pill of [size] (meters), rounded by just under half its smallest side, in flat [color]. */
private fun pill(size: Vector3, color: androidx.compose.ui.graphics.Color): Entity =
    ModelEntity(
        // Just under half: a radius of exactly half its smallest side may not be honoured.
        MeshResource.createBox(size, cornerRadius = minOf(size.y, size.z) * 0.49f),
        // Transparent, so it can fade in and out with the row.
        UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setBaseColor(color.toColor4()) },
    )

/** Sets the grab bar's colour (not its edge's): rest, or held. */
private fun Entity.setBarColor(color: androidx.compose.ui.graphics.Color) {
    (components[ModelComponent::class.java]?.materials?.get(0) as? UnlitMaterial)?.setBaseColor(color.toColor4())
}

private fun androidx.compose.ui.graphics.Color.toColor4() = Color4(red, green, blue, alpha)

/** Attachment surfaces, roomy enough for their content; the empty margins are transparent. */
private val WELCOME_PANEL_SIZE = DpSize(880.dp, 760.dp)

// The list, story and facts share one surface height, so with their content bottom-aligned in it,
// their bottom edges line up exactly whatever the dp-to-meter scale.
// (In the volume it was kept below the volume's height, which capped a surface: 1400 came out 1300.)

/** Where a panel stands on the rig (meters from its origin), turned [yawDeg] about +Y. */
private class Place(val position: Vector3, val yawDeg: Float, val scale: Float = 1f)

/**
 * Moves this entity to [place]. Its fade measures its motion from the transform it rests at, so
 * that is reset to the new one.
 */
private fun Entity.place(place: Place) {
    components[TransformComponent::class.java]?.apply {
        setPosition(place.position)
        quaternion = Quat(Vector3.UP, Math.toRadians(place.yawDeg.toDouble()).toFloat())
        setScaleVector(Vector3(place.scale))
    }
    components[FadeComponent::class.java]?.let {
        it.basePosition = null
        it.baseScale = null
    }
}

/**
 * The list, the story and the facts, three across like a triptych: the story faces the user at
 * the centre, [z] deep, and the two either side are hinged to its edges, [gap] apart, each turned
 * [EXPLORE_ANGLE_DEG] towards the user. All are scaled by [EXPLORE_SCALE] and stand on
 * the line [bottom]: these places are on it, and each panel stands half its height above them.
 * [left], [middle] and [right] are (panel id, content width in meters).
 */
private fun threeAcross(
    bottom: Float,
    z: Float,
    left: Pair<String, Float>,
    middle: Pair<String, Float>,
    right: Pair<String, Float>,
    gap: Float,
): Map<String, Place> {
    val a = Math.toRadians(EXPLORE_ANGLE_DEG.toDouble())
    val cos = kotlin.math.cos(a).toFloat()
    val sin = kotlin.math.sin(a).toFloat()
    // On the line; each panel is raised off it by its own measured height (see [standing]).
    val y = bottom
    val hinge = middle.second * EXPLORE_SCALE / 2 + gap
    val l = left.second * EXPLORE_SCALE / 2
    val r = right.second * EXPLORE_SCALE / 2
    // Turned by +angle about +Y, a panel's own +X points along (cos, -sin) in x/z: its inner edge
    // lies further away, so the left panel faces in; the right panel is its mirror.
    return mapOf(
        left.first to Place(Vector3(-hinge - l * cos, y, z + l * sin), EXPLORE_ANGLE_DEG, EXPLORE_SCALE),
        middle.first to Place(Vector3(0f, y, z), 0f, EXPLORE_SCALE),
        right.first to Place(Vector3(hinge + r * cos, y, z + r * sin), -EXPLORE_ANGLE_DEG, EXPLORE_SCALE),
    )
}

/** The fourth panel at the end of the explorer's row, and its attachment; [None] when the row has three. */
private enum class SidePanel(val panelId: String?) {
    None(null),
    Settings(SETTINGS_PANEL_ID),
    Leave(LEAVE_PANEL_ID),
}

/** What tapping [panel]'s button does with this one open: opens it, or closes it if it is this one. */
private fun SidePanel.toggled(panel: SidePanel) = if (this == panel) SidePanel.None else panel

/** The next panel in the row: where it stands, and its outer edge's x. */
private class NextPanel(val place: Place, val outerX: Float)

/**
 * The panel after one whose outer bottom [corner] is given, the row curving on round the user: [gap]
 * beyond that corner along its plane (turned [yawDeg] about +Y), hinged there and folded as far
 * again. [width] is its content width, scaled; [y] its centre's height, as its neighbours'. Meters.
 */
private fun nextInRow(corner: Vector3, yawDeg: Float, gap: Float, width: Float, y: Float): NextPanel {
    val a = Math.toRadians(yawDeg.toDouble())
    val a2 = 2 * a
    // A panel turned by an angle about +Y has its own +X along (cos, -sin) in x/z (see [threeAcross]).
    val innerX = corner.x + gap * kotlin.math.cos(a).toFloat()
    val innerZ = corner.z - gap * kotlin.math.sin(a).toFloat()
    val cx = kotlin.math.cos(a2).toFloat()
    val cz = -kotlin.math.sin(a2).toFloat()
    return NextPanel(
        place = Place(Vector3(innerX + cx * width / 2, y, innerZ + cz * width / 2), 2 * yawDeg, EXPLORE_SCALE),
        outerX = innerX + cx * width,
    )
}

/** Room between the Settings and Leave buttons. */
private val ROUND_BUTTON_GAP = 14.dp

/** A round button's surface: the button and room for its lift. A fourth panel's: as the others'. */
private val ROUND_BUTTON_SURFACE = ROUND_BUTTON_SIZE + 32.dp

/** How long the row takes to slide over for a fourth panel, and back. */
private const val SLIDE_SECONDS = 0.6f

/** How much the side panels fold in towards the user, and the panels' size (1 is as designed). */
private const val EXPLORE_ANGLE_DEG = 8f
private const val EXPLORE_SCALE = 0.85f

/** Room between the panels' bottom edge and [ROW_FRAME_HEIGHT]'s bottom, and between neighbouring panels. */
private val EXPLORE_BOTTOM_MARGIN = 40.dp
private val EXPLORE_PANEL_GAP = 32.dp

/**
 * How far back the middle panel sits, so the side panels' outer edges, folded forward, stay
 * inside the depth of the volume they were first laid out in.
 */
private val EXPLORE_CENTRE_DEPTH = 60.dp

private const val WELCOME_PANEL_ID = "welcome_panel"
private const val LIST_PANEL_ID = "constellations_panel"
private const val STORY_PANEL_ID = "story_panel"
private const val FACTS_PANEL_ID = "facts_panel"
private const val SETTINGS_BUTTON_ID = "settings_button"
private const val LEAVE_BUTTON_ID = "leave_button"
private const val SETTINGS_PANEL_ID = "settings_panel"
private const val LEAVE_PANEL_ID = "leave_panel"

/** The explorer's row, which slides over to make room for a fourth panel. */
private val ROW_PANEL_IDS = listOf(LIST_PANEL_ID, STORY_PANEL_ID, FACTS_PANEL_ID)

/** The fourth panels, at the row's end. */
private val SIDE_PANEL_IDS = listOf(SETTINGS_PANEL_ID, LEAVE_PANEL_ID)

/** Every attachment, all hanging from the rig. */
private val ALL_PANEL_IDS =
    listOf(WELCOME_PANEL_ID) + ROW_PANEL_IDS + listOf(SETTINGS_BUTTON_ID, LEAVE_BUTTON_ID, SETTINGS_PANEL_ID, LEAVE_PANEL_ID)

/** The 3D title's width, as the 2D wordmark it replaces. */
private val TITLE_WIDTH = 1000.dp

/** Space between the title and the panel under it. */
private val TITLE_GAP = 24.dp

/** Extra lift for the title alone, above where it would rest on the panel. */
private val TITLE_LIFT = 130.dp

/** Height of the welcome panel's content (the glass panel), so the title can sit right on it. */
private val WELCOME_CONTENT_HEIGHT = 640.dp

/** The welcome panel's size (1 is as designed), and how far in front of the rig's origin it stands. */
private const val WELCOME_SCALE = 0.75f
private val WELCOME_FORWARD = 120.dp

/*
 * The transitions' timing, in seconds, and their motion. Everything appears by fading in, and
 * leaves the reverse way; the 3D pieces also settle into place as they do (the grab bar growing
 * [APPEAR_GROW], the title rising [APPEAR_RISE]). The panels only fade: see fadePanel.
 */
// The intro waits for the Stage to finish opening, and goes slower than the rest.
private const val INTRO_DELAY_SECONDS = 1.2f
private const val TITLE_APPEAR_SECONDS = 1.6f
private const val WELCOME_AFTER_TITLE_SECONDS = 1.0f
private const val WELCOME_APPEAR_SECONDS = 1.5f
private const val APPEAR_SECONDS = 0.8f
private const val LEAVE_SECONDS = 0.6f

/** The most the first welcome waits for the sky's dome to hide the room. */
private const val NIGHT_WAIT_MILLIS = 6000L

/** How long after a panel's fade should have ended it is set to its end state regardless. */
private const val SETTLE_MARGIN_MILLIS = 150L

/** The story follows the list by this much. */
private const val STAGGER_SECONDS = 0.2f

/** How much smaller the grab bar starts (a fraction), and how far below the title starts. */
private const val APPEAR_GROW = 0.04f
private val APPEAR_RISE = 24.dp

/** How far above the middle panel's top edge the drag lesson stands, as the panel is laid out. */
private val LESSON_GAP = 40.dp

private const val TAG = "StarStoriesPanels"

