package com.pico.theelectricfactory.vibelab.content.sky

import android.util.Log
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/*
 * The guide star's words: a small twinkling label just above it, in the user's view (the panel
 * is GuideHintPanel.kt, its look PanelStyle's GuideHintBubble).
 *
 * - "Follow me", once per session: on the guide's first flight, from a moment after it appears —
 *   while it still flutters in front of the user, before leading off (GuideStar.kt) — until it
 *   stops leading (it arrives, the constellation is found, it fades) or the drag hint below takes
 *   over.
 * - "Drag to rotate the sky", every time the guide has waited at the floor's edge for
 *   [DRAG_HINT_AFTER_SECONDS] with its constellation under the floor and the user has not dragged
 *   the sky meanwhile. A drag hides it and starts the count again.
 * - The same words as a lesson, out on the sky just over the explorer's middle panel rather than
 *   by the guide, as letters alone with no pill (PanelStyle's GuideHintLetters): from
 *   [LESSON_DELAY_SECONDS] after the explorer shows, whenever the guide is not leading, until the
 *   user has turned the sky by hand [LEARNED_DRAG_DEG] all told. Then it is gone for the rest of the
 *   session. It teaches that the sky turns, and so how to bring up a constellation lying low.
 *
 * Both are one label in one place; switching from one to the other fades the first out before the
 * second fades in. It is placed each frame by GuideStarSystem, from the guide's own state, along
 * the user's line of sight to the guide and lifted above it, out where the guide flies, so the two
 * are seen at about the same depth, and scaled up to read as a panel at [HINT_READING_DISTANCE].
 * It stands just *behind* the guide, never in front: a panel's surface hides what is drawn behind
 * it, even where it shows nothing, so in front it cut into the guide's head and trail. And it is
 * behind the sky's drag shell (20 m), so it never takes a ray meant for the sky.
 */

/** Which of the guide's words show; [None] when it has nothing to say. */
internal enum class GuideHint { None, FollowMe, DragSky }

/**
 * What the hint panel shows and how much of it, handed from the ECS, which writes it each frame,
 * to the panel's composition, which reads it on its own frames: plain volatile fields rather than
 * Compose state, whatever thread the systems run on.
 */
internal object GuideHintSignal {
    @Volatile var hint = GuideHint.None
    @Volatile var alpha = 0f

    /** Whether what shows is the drag lesson, drawn as letters alone rather than on a pill. */
    @Volatile var lesson = false

    // The other way round, from the app's panels to the ECS:

    /** Whether the explorer is showing. */
    @Volatile var explorable = false

    /** Where the drag lesson stands: over the explorer's middle panel; null until it is laid out. */
    @Volatile var lessonAnchor: LessonAnchor? = null

    fun clear() {
        hint = GuideHint.None
        alpha = 0f
    }
}

/** The point [lift] meters above the centre of [panel], in its own (unscaled) frame. */
internal class LessonAnchor(val panel: Entity, val lift: Float)

/** The hint's panel and state, on the sky's pivot beside its [GuideStarComponent]. */
internal class GuideHintComponent(
    /** The hint's attachment entity, a child of the pivot's parent (which does not turn with the sky). */
    val panel: Entity,
    /** Half the label's height, in meters, as laid out (unscaled). */
    val halfHeight: Float,
) : Component() {
    /** The hint showing, or fading out; and how much of it shows, 0..1, before its twinkle. */
    var showing = GuideHint.None
    var presence = 0f

    /** Seconds the guide has led on its first flight; and whether "Follow me" has had its turn. */
    var followFor = 0f
    var followDone = false

    /** Seconds the guide has waited at the floor's edge without the sky being dragged. */
    var belowFor = 0f

    /** Seconds the drag lesson has been due; and whether the user has turned the sky, ending it. */
    var lessonFor = 0f
    var learned = false

    /** Where the label showing stands: by the guide, or over the panels (the lesson). */
    var inView = false

    /** The twinkle's clock. */
    var clock = 0f
}

/**
 * Gives this pivot's guide its words, shown on [panel] (an attachment, hidden here until needed),
 * whose label is [halfHeight] meters tall by half. The panel is moved under the pivot's parent.
 */
internal fun Entity.attachGuideHints(panel: Entity, halfHeight: Float) {
    val frame =
        getParent()
            ?: run {
                Log.w(TAG, "the sky's pivot has no parent: no guide hints")
                return
            }
    panel.enabled = false
    frame.addChild(panel)
    components.set(GuideHintComponent(panel, halfHeight))
}

/** Decides what the guide says now, fades it, and keeps it over the guide: a step of [dt] seconds. */
internal fun GuideHintComponent.update(guide: GuideStarComponent, pivot: Entity, dt: Float) {
    clock += dt
    val rig = pivot.components[SkyRigComponent::class.java]
    val dragging = rig?.dragging == true
    if (!learned && (rig?.draggedDegrees ?: 0f) >= LEARNED_DRAG_DEG) learned = true
    val leading =
        guide.root.enabled &&
            (guide.phase == GuidePhase.Beckoning || guide.phase == GuidePhase.Guiding || guide.phase == GuidePhase.Returning)

    // "Follow me" has its turn on the first flight it shows on; a flight over before it showed does
    // not use it up.
    if (!followDone) {
        if (leading && !guide.waitingBelow) {
            followFor += dt
        } else if (followFor >= FOLLOW_HINT_DELAY_SECONDS) {
            followDone = true
        } else {
            followFor = 0f
        }
    }
    belowFor = if (guide.waitingBelow && !dragging) belowFor + dt else 0f
    val canTeach = GuideHintSignal.explorable && GuideHintSignal.lessonAnchor != null
    lessonFor = if (canTeach && !learned && !leading) lessonFor + dt else 0f

    // By the guide when it speaks for itself; the lesson otherwise.
    val (wanted, wantedInView) =
        when {
            belowFor >= DRAG_HINT_AFTER_SECONDS -> GuideHint.DragSky to false
            !followDone && followFor >= FOLLOW_HINT_DELAY_SECONDS -> GuideHint.FollowMe to false
            lessonFor >= LESSON_DELAY_SECONDS -> GuideHint.DragSky to true
            else -> GuideHint.None to inView
        }
    // The same words moving from one place to the other fade out first, as different words do.
    val same = showing == wanted && inView == wantedInView
    if (wanted != GuideHint.None && (showing == GuideHint.None || same)) {
        showing = wanted
        inView = wantedInView
        presence = (presence + dt / HINT_FADE_IN_SECONDS).coerceAtMost(1f)
    } else {
        presence = (presence - dt / HINT_FADE_OUT_SECONDS).coerceAtLeast(0f)
        if (presence <= 0f) showing = GuideHint.None
    }

    panel.enabled = presence > 0f
    if (panel.enabled) {
        if (inView) placeInView(pivot) else place(guide, pivot)
    }
    GuideHintSignal.lesson = inView
    GuideHintSignal.hint = showing
    // The lesson stands on its own; by the guide, the label comes and goes with it.
    val with = if (inView) 1f else guide.presence
    GuideHintSignal.alpha = presence * with * (HINT_TWINKLE_LOW + (1f - HINT_TWINKLE_LOW) * twinkle(clock))
}

/**
 * Puts the label [HINT_CLEARANCE_DEG] above the guide in the user's view (above in the room: the
 * label stays upright however the sky is turned), just behind it, facing the user, at the
 * size a panel [HINT_READING_DISTANCE] away would look. It follows the guide's path, not its float,
 * so it holds still while the guide bobs under it.
 */
private fun GuideHintComponent.place(guide: GuideStarComponent, pivot: Entity) {
    val frame = panel.getParent() ?: return
    val eye = pivot.convertPositionTo(guide.eye, frame)
    val toGuide = pivot.convertPositionTo(guide.base, frame) - eye
    placeAt(frame, eye, toGuide, HINT_CLEARANCE_DEG)
}

/**
 * Puts the lesson out on the sky, centred just over the explorer's middle panel as the user sees
 * it ([GuideHintSignal.lessonAnchor]): on the line from their eyes over the panel's top edge, as far
 * out as the guide flies. So it is always where they look to read the panels, and moves with the
 * row when they move it.
 */
private fun GuideHintComponent.placeInView(pivot: Entity) {
    val frame = panel.getParent() ?: return
    val anchor = GuideHintSignal.lessonAnchor ?: return
    val hmd = pivot.components[GazeTargetComponent::class.java]?.hmd ?: return
    val (eyeInPivot, _) = pivot.gazeRay(hmd) ?: return
    val eye = pivot.convertPositionTo(eyeInPivot, frame)
    val overPanel = anchor.panel.convertPositionTo(Vector3(0f, anchor.lift, 0f), frame) - eye
    if (overPanel.length() < 1e-3f) return
    placeAt(frame, eye, overPanel.normalize() * LESSON_DISTANCE, 0f)
}

/**
 * Places the label, in [frame] (the room's), on the line from [eye] along [toSpot], lifted
 * [clearanceDeg] above it in the user's view and just behind it, facing the user, at the size a
 * panel [HINT_READING_DISTANCE] away would look.
 */
private fun GuideHintComponent.placeAt(frame: Entity, eye: Vector3, toSpot: Vector3, clearanceDeg: Float) {
    val distance = toSpot.length() + HINT_BEHIND_METERS
    if (distance < 1f) return
    val ahead = toSpot.normalize()
    // Square to the line of sight, the room's up as near as it can be (any, looking straight up).
    var right = Vector3.cross(ahead, Vector3.UP)
    if (right.length() < 1e-4f) right = Vector3(1f, 0f, 0f)
    val lift = Vector3.cross(right.normalize(), ahead).normalize()
    val angle = Math.toRadians(clearanceDeg.toDouble()).toFloat() + halfHeight / HINT_READING_DISTANCE
    val look = (ahead * cos(angle) + lift * sin(angle)).normalize()

    val z = -look
    var x = Vector3.cross(Vector3.UP, z)
    if (x.length() < 1e-4f) x = right
    x = x.normalize()
    val y = Vector3.cross(z, x).normalize()
    panel.components[TransformComponent::class.java]?.apply {
        setPosition(eye + look * distance)
        quaternion = quatFromBasis(x, y, z)
        // Rescaled only when it really changes: scaling an attachment makes the system lay out
        // and redraw its panel again, and the label is placed on every frame it shows.
        val scale = distance / HINT_READING_DISTANCE
        if (abs(scaleVector.x - scale) > scale * RESCALE_TOLERANCE) setScaleVector(Vector3(scale))
    }
}

/**
 * A star's twinkle, 0..1 at [t] seconds: a slow swell with a quicker flicker over it, of unrelated
 * periods, so it never settles into a plain blink.
 */
private fun twinkle(t: Float): Float {
    val swell = sin(2f * PI.toFloat() * t / TWINKLE_SLOW_SECONDS)
    val flicker = sin(2f * PI.toFloat() * t / TWINKLE_FAST_SECONDS + 1.3f)
    return (0.5f + 0.32f * swell + 0.18f * flicker).coerceIn(0f, 1f)
}

/** "Follow me" shows once the guide has led this long, after growing in. */
private const val FOLLOW_HINT_DELAY_SECONDS = 0.6f

/** "Drag to rotate the sky" shows once the guide has waited at the floor's edge this long, undragged. */
private const val DRAG_HINT_AFTER_SECONDS = 2f

/** The drag lesson shows this long after the explorer appears (or the guide stops leading). */
private const val LESSON_DELAY_SECONDS = 2.5f

/** How far the user must have turned the sky by hand, all drags together, to end the lesson. */
private const val LEARNED_DRAG_DEG = 20f

/** How far out the lesson stands: as far as the guide flies, beyond the sky's drag shell. */
private const val LESSON_DISTANCE = 28.8f

/** A change of the label's scale smaller than this fraction is not applied. */
private const val RESCALE_TOLERANCE = 0.01f

private const val HINT_FADE_IN_SECONDS = 0.5f
private const val HINT_FADE_OUT_SECONDS = 0.4f

/**
 * The label's twinkle: never dimmer than [HINT_TWINKLE_LOW] of full, over a swell of
 * [TWINKLE_SLOW_SECONDS] and a flicker of [TWINKLE_FAST_SECONDS].
 */
private const val HINT_TWINKLE_LOW = 0.45f
private const val TWINKLE_SLOW_SECONDS = 1.7f
private const val TWINKLE_FAST_SECONDS = 0.63f

/**
 * How far above the guide's path, as an angle of sky, the label's bottom edge stands: the guide's
 * head (AURORA_HEAD_DEG 3.6 across), its float on the way (2°), and a gap.
 */
private const val HINT_CLEARANCE_DEG = 4.5f

/** How far the label reads as being, in meters: about as far as the panels (1.9 m at 0.85 scale). */
private const val HINT_READING_DISTANCE = 2.2f

/**
 * How far behind the guide (28.8 m out) the label stands, so the guide is always drawn over it;
 * it must stay well inside the star sphere (30 m), even with the user a step off its centre.
 */
private const val HINT_BEHIND_METERS = 0.4f

private const val TAG = "GuideHints"
