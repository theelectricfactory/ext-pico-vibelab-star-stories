package com.pico.theelectricfactory.vibelab.content

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.R as DesignR
import com.pico.spatial.ui.design.SearchField
import com.pico.spatial.ui.design.SearchFieldDefaults
import com.pico.spatial.ui.design.SegmentControl
import com.pico.spatial.ui.design.SegmentControlDefaults
import com.pico.spatial.ui.design.SegmentItem
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.SliderDefaults
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.haptic.controllerHapticFeedback
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.hover.spatialHoverEffectGroup
import com.pico.spatial.ui.foundation.layout.offset
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import com.pico.theelectricfactory.vibelab.R
import com.pico.theelectricfactory.vibelab.i18n.tr
import com.pico.theelectricfactory.vibelab.theme.CormorantGaramond
import com.pico.theelectricfactory.vibelab.theme.DmSans
import com.pico.theelectricfactory.vibelab.theme.forChinese
import com.pico.theelectricfactory.vibelab.theme.inAppLanguage

/*
 * The single place the panels' look is defined, from the Star Stories visual design.
 *
 * Panel files hold content and nothing else: every panel is a [GlassPanel], every tappable thing
 * on one goes through [tappable] (the PanelCard recipe), and all of it reads the tokens here.
 * Sizes are the design's pixels as dp.
 */

// ---------------------------------------------------------------------------------------------
// Tokens
// ---------------------------------------------------------------------------------------------

internal val PANEL_CORNER_RADIUS = 40.dp
internal val PANEL_PADDING = 44.dp
internal val PANEL_STROKE_WIDTH = 1.5.dp
internal val FLOATING_CARD_Z_OFFSET = 16.dp

/** How far a card comes forward under the pointer, on top of its resting lift, and how fast. */
private val HOVER_LIFT = 20.dp
private const val HOVER_LIFT_MILLIS = 180

/** Panel widths, per the design. */
internal val CHOOSE_SKY_PANEL_WIDTH = 792.dp
internal val CONSTELLATIONS_PANEL_WIDTH = 560.dp
internal val DETAIL_PANEL_WIDTH = 600.dp
/** The fourth panel at the end of the explorer's row: Settings, or the leave confirmation. */
internal val SIDE_PANEL_WIDTH = 520.dp

/**
 * The height the row's three panels (list, story, facts) share, so their tops line up as their
 * bottoms do: the list's, which always reaches its attachment's limit. A shorter story or set of
 * facts gets room to spare under its content.
 */
internal val ROW_PANEL_HEIGHT = 720.dp

/** The round buttons beside the row: Settings, Leave. */
internal val ROUND_BUTTON_SIZE = 70.dp

/** The icon in a round button: the same share of it as at the original 88 dp (40 dp). */
private val ROUND_BUTTON_ICON = ROUND_BUTTON_SIZE * 40 / 88

/**
 * The grab bar under the panels (a 3D pill: ExplorerPanels.kt): its size, and its look, the round
 * buttons' beside it ([RoundIconButton]) — their glass as it reads over the night sky, sampled
 * from a capture, with their rim ([PANEL_STROKE_WIDTH]) as an edge round it. A 3D entity cannot
 * have their blur, only their colour. A little lighter while held; the system's hover highlight
 * lights it for gaze, rays and hands alike.
 */
internal val GRAB_BAR_SIZE = DpSize(300.dp, 28.dp)
internal val GRAB_BAR_REST = Color(0xFF686A76) // round button glass as rendered over the sky
internal val GRAB_BAR_RIM = Color(0xFF848694) // round button rim as rendered
internal val GRAB_BAR_HELD = Color(0xFF8C8F9C) // round button glass, lighter while held

internal val PANEL_MATERIAL = Material.Thin

/**
 * The guide star's hint ([GuideHintBubble]): the label's height, which places it over the guide
 * (GuideHints.kt). Its attachment wraps it, with no margin round it.
 */
internal val GUIDE_HINT_HEIGHT = 72.dp
private val GUIDE_HINT_PADDING = 36.dp

/**
 * The hint's glass: the panels' navy, glossed and rimmed, but denser, since it has no material
 * behind it. Out in the sky the material would only blur stars, and it does not fade with the
 * label's alpha, which the hint's twinkle needs.
 */
private val GUIDE_HINT_FILL_TOP = Color(0xB3081348) // Glass Panel composite top, denser without material
private val GUIDE_HINT_FILL_BOTTOM = Color(0xB303071C) // Glass Panel composite bottom, denser without material

// Design colours with no PICO role: named tokens, verbatim from the design.

/**
 * Glass/Panel Fill as it reads in the design over the night sky: navy, lighter at the top — the
 * design's composite, sampled from its render. Only about half opaque, so the system material's
 * blur and sheen show through, as on the system's glass panels; more opaque reads closer to the
 * design's navy, less reads more glassy (the material alone is a light grey).
 */
private val PANEL_FILL_TOP = Color(0x4D081348) // Glass Panel composite top
private val PANEL_FILL_BOTTOM = Color(0x4D03071C) // Glass Panel composite bottom

/**
 * The gloss: a soft white sheen over the top of the glass fading out by mid-height, as the
 * design's inner highlight (Glass Panel inner shadow, white 22 %) and white-to-periwinkle wash.
 */
private val PANEL_GLOSS =
    Brush.verticalGradient(
        0f to Color(0x33FFFFFF), // Glass Panel inner highlight
        0.45f to Color(0x00FFFFFF), // transparent
    )

/** The rim: brighter along the top edge, where the light catches it. */
private val PANEL_RIM =
    Brush.verticalGradient(
        0f to Color(0x80FFFFFF), // Glass/Panel Stroke top
        1f to Color(0x33FFFFFF), // Glass/Panel Stroke bottom
    )

/** Cards are glass too, a step denser than the panel, with their own small sheen. */
private val CARD_MATERIAL = Material.Regular
private val CARD_GLOSS =
    Brush.verticalGradient(
        0f to Color(0x24FFFFFF), // card inner highlight
        0.5f to Color(0x00FFFFFF), // transparent
    )

/**
 * Glass/Inset Fill over its own blur material: the material lightens what is under it, so the
 * design's #070B1F goes on a little denser (40 % instead of 32 %) to keep the wells dark.
 */
private val INSET_GLASS_FILL = Color(0x80070C1A) // Glass/Inset Fill over material

/**
 * Deep Glass: the dark-blue wells sunk into a panel — the detail panel's art and key-star cards,
 * the hemisphere toggle's track, the count badge and the search box. The design's Glass/Inset Fill
 * (#070B1F at 32 %) turned bluer and denser, since on device the panel's own glass lightens what
 * is under it and the design's value reads grey. Always over the card blur material, so it stays
 * glassy, and only [INSET_Z_OFFSET] off the panel, so it reads as part of it rather than a button.
 */
private val DEEP_GLASS_FILL = Color(0xB8070C25) // Glass/Inset Fill, bluer and denser on device
private val DEEP_GLASS_FOCUSED = Color(0xC00F1530) // Deep Glass, focused search box: a shade lighter than at rest
private val DEEP_GLASS_STROKE = Color(0x1AFFFFFF) // inset stroke 10 %

/** How far the dark wells sit off their panel: just enough depth to be glass, not a button. */
private val INSET_Z_OFFSET = 4.dp

/** The dark well's surface: blur material, then [DEEP_GLASS_FILL] and its hairline edge. */
@Composable
private fun Modifier.deepGlass(shape: androidx.compose.ui.graphics.Shape): Modifier =
    this.clip(shape)
        .backgroundMaterial(true, CARD_MATERIAL)
        .background(DEEP_GLASS_FILL)
        .border(1.dp, DEEP_GLASS_STROKE, shape)

/**
 * Sky Option Card, Selected: a white → periwinkle wash and a bright inner edge
 * along the top. Default uses the inset fill; Hover is the system's own highlight.
 */
private val CARD_SELECTED_FILL_TOP = Color(0x42BCB7FF) // Sky Option Card selected top
private val CARD_SELECTED_FILL_BOTTOM = Color(0x1A7F9AFF) // Sky Option Card selected bottom
private val CARD_SELECTED_HIGHLIGHT =
    Brush.verticalGradient(
        0f to Color(0x99FFFFFF), // Sky Option Card inner highlight
        0.03f to Color(0x00FFFFFF), // transparent
    )

/** Strokes of selected, glowing surfaces. */
private val SELECTED_STROKE = Color(0xD9FFFFFF) // selected card stroke
private val SELECTED_FILL_TOP = Color(0x6179A9FF) // selected row fill top
private val SELECTED_FILL_BOTTOM = Color(0x612E3F60) // selected row fill bottom

/** Chrome: the silver gradient of segments and badges. */
private val CHROME =
    Brush.verticalGradient(
        0f to Color(0xFFFFFFFF), // Chrome top
        0.45f to Color(0xFFDCE3F2), // Chrome mid
        1f to Color(0xFF9AA6C4), // Chrome bottom
    )

/**
 * The chrome buttons at rest: the same silver, dimmed, so that [CHROME] (their hover) stands out.
 * The chrome is near white and opaque, so a hover that only lightens it would barely show. About a
 * third of the way from the old, darker rest (A9B1C2 / 8A93A8 / 5A6480, which read as disabled) to
 * the hover: lighter, with the hover still a clear step up.
 */
private val CHROME_REST =
    Brush.verticalGradient(
        0f to Color(0xFFC3C9D6), // Chrome rest top
        0.45f to Color(0xFFA9B1C4), // Chrome rest mid
        1f to Color(0xFF727D9B), // Chrome rest bottom
    )

/** Text/On Chrome. */
private val TEXT_ON_CHROME = Color(0xFF0E1430) // Text/On Chrome

/** Tints of the key-star sparkles, by star colour. */
internal enum class StarTint(val color: Color) {
    Orange(Color(0xFFFFC58A)), // Star Icon orange
    Blue(Color(0xFFC9DCFF)), // Star Icon blue
    White(Color(0xFFFFFFFF)), // Star Icon white
    Red(Color(0xFFFF9C8A)), // warm red, extends the star palette
    Yellow(Color(0xFFFFE7A3)), // pale yellow, extends the star palette
}

/** The tint for a key star's colour name in the texts ("orange", "blue", …); white if unknown. */
internal fun starTintOf(name: String): StarTint =
    StarTint.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: StarTint.White

// Typography, from the design's text styles. Each is used through its language-aware twin below,
// which sets it in the app's language (Chinese swaps the faces: see theme/VibeLabTheme.kt).

private val DisplayXLBase =
    TextStyle(fontFamily = CormorantGaramond, fontWeight = FontWeight.SemiBold, fontSize = 72.sp, lineHeight = 1.05.em, letterSpacing = (-0.01).em)
private val HeadingLBase =
    TextStyle(fontFamily = CormorantGaramond, fontWeight = FontWeight.SemiBold, fontSize = 48.sp, lineHeight = 1.15.em, letterSpacing = (-0.005).em)
private val HeadingMBase =
    TextStyle(fontFamily = CormorantGaramond, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 1.15.em)
private val SubtitleItalicBase =
    TextStyle(fontFamily = CormorantGaramond, fontWeight = FontWeight.Medium, fontStyle = FontStyle.Italic, fontSize = 34.sp, lineHeight = 1.2.em)
private val BodyBase = TextStyle(fontFamily = DmSans, fontWeight = FontWeight.Normal, fontSize = 24.sp, lineHeight = 1.5.em)
private val CaptionBase = TextStyle(fontFamily = DmSans, fontWeight = FontWeight.Normal, fontSize = 22.sp, lineHeight = 1.35.em)
private val LabelBase = TextStyle(fontFamily = DmSans, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 1.2.em)
private val LabelStrongBase = LabelBase.copy(fontWeight = FontWeight.SemiBold)
private val SegmentBase = TextStyle(fontFamily = DmSans, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 1.2.em)
private val ButtonLabelBase =
    TextStyle(fontFamily = DmSans, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 1.2.em, letterSpacing = 0.01.em)
private val BadgeBase = TextStyle(fontFamily = DmSans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 1.2.em)
private val KeyStarNameBase = TextStyle(fontFamily = DmSans, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 1.2.em)
private val GuideHintBase =
    TextStyle(fontFamily = DmSans, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 1.2.em, letterSpacing = 0.14.em)
private val EyebrowBase =
    TextStyle(fontFamily = DmSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 1.2.em, letterSpacing = 0.14.em)

private val DisplayXL: TextStyle @Composable @ReadOnlyComposable get() = DisplayXLBase.inAppLanguage()
private val HeadingL: TextStyle @Composable @ReadOnlyComposable get() = HeadingLBase.inAppLanguage()
private val HeadingM: TextStyle @Composable @ReadOnlyComposable get() = HeadingMBase.inAppLanguage()
private val SubtitleItalic: TextStyle @Composable @ReadOnlyComposable get() = SubtitleItalicBase.inAppLanguage()
private val Body: TextStyle @Composable @ReadOnlyComposable get() = BodyBase.inAppLanguage()
private val Caption: TextStyle @Composable @ReadOnlyComposable get() = CaptionBase.inAppLanguage()
private val Label: TextStyle @Composable @ReadOnlyComposable get() = LabelBase.inAppLanguage()
private val LabelStrong: TextStyle @Composable @ReadOnlyComposable get() = LabelStrongBase.inAppLanguage()
private val Segment: TextStyle @Composable @ReadOnlyComposable get() = SegmentBase.inAppLanguage()
private val ButtonLabel: TextStyle @Composable @ReadOnlyComposable get() = ButtonLabelBase.inAppLanguage()
private val Badge: TextStyle @Composable @ReadOnlyComposable get() = BadgeBase.inAppLanguage()
private val KeyStarName: TextStyle @Composable @ReadOnlyComposable get() = KeyStarNameBase.inAppLanguage()
private val Eyebrow: TextStyle @Composable @ReadOnlyComposable get() = EyebrowBase.inAppLanguage()
private val GuideHintText: TextStyle @Composable @ReadOnlyComposable get() = GuideHintBase.inAppLanguage()

// ---------------------------------------------------------------------------------------------
// Building blocks
// ---------------------------------------------------------------------------------------------

/**
 * The glass surface every panel is built on: `clip` → blur material → the design's fill wash →
 * stroke → padding. The order is load-bearing; the shape is set before the material so its
 * corners follow it.
 */
@Composable
internal fun GlassPanel(
    modifier: Modifier = Modifier,
    width: Dp,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    spacing: Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(PANEL_CORNER_RADIUS)
    Column(
        modifier =
            modifier
                .width(width)
                .clip(shape)
                .backgroundMaterial(true, PANEL_MATERIAL)
                .background(Brush.verticalGradient(listOf(PANEL_FILL_TOP, PANEL_FILL_BOTTOM)))
                .background(PANEL_GLOSS)
                .border(PANEL_STROKE_WIDTH, PANEL_RIM, shape)
                .holdsDrags()
                .padding(PANEL_PADDING),
        verticalArrangement = Arrangement.spacedBy(spacing),
        horizontalAlignment = horizontalAlignment,
        content = content,
    )
}

/**
 * Keeps the drags made on the glass, so they do not turn the sky behind it: the panels forward to
 * the sky any drag nobody takes (ExplorerPanels' forwardDragsToSky), and plain glass and text take
 * none. Children see the pointer first, so a list's scroll still keeps its own; and only a drag past
 * the touch slop is taken, because consuming the small wobble of a press would cancel its tap.
 */
private fun Modifier.holdsDrags(): Modifier = pointerInput(Unit) { detectDragGestures { change, _ -> change.consume() } }

/**
 * The PanelCard recipe, shared by every tappable thing: lifted off the glass for real depth,
 * clipped so material, sheen and hover highlight follow the shape, optionally its own [glass]
 * (blur material plus sheen), the system's hover highlight, SpatialUI's press indication, and
 * controller haptics.
 *
 * The highlight is `spatialHoverEffect`, as on SpatialUI's own SegmentControl and SearchField:
 * the system composites it, so it answers gaze as well as the ray and hands, which an app-drawn
 * highlight cannot (the app never learns where the user looks). The lift is the app's, so it
 * follows the ray and hands only. Without [systemHover] the caller brings its own (see [Chrome]).
 */
@Composable
private fun Modifier.tappable(
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
    glass: Boolean = false,
    raised: Boolean = true,
    systemHover: Boolean = true,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    // Under the pointer, the card comes forward. `clickable` reports hover on the shared
    // interactionSource; the lift (a real z offset) is animated here.
    val hovered by interactionSource.collectIsHoveredAsState()
    val lift by animateDpAsState(if (hovered) HOVER_LIFT else 0.dp, animationSpec = tween(HOVER_LIFT_MILLIS), label = "hoverLift")
    // A z offset is its own spatial layer, which the system takes a moment to create: in a
    // scrolling list, rows coming into view showed up late, leaving gaps. So a row that is not
    // [raised] sits flat, with no layer, until the pointer lifts it.
    val z = (if (raised) FLOATING_CARD_Z_OFFSET else 0.dp) + lift
    return this.then(if (z > 0.dp) Modifier.offset(z = z) else Modifier)
        .clip(shape)
        .then(
            if (glass) {
                Modifier.clip(shape)
                    .backgroundMaterial(true, CARD_MATERIAL)
                    .background(CARD_GLOSS)
            } else {
                Modifier
            }
        )
        // After `clip`, so the highlight follows the shape; before `clickable`, so it covers the
        // same area the click does.
        .then(if (systemHover) Modifier.spatialHoverEffect() else Modifier)
        .clickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
            role = Role.Button,
            onClick = {
                UiSounds.tap()
                onClick()
            },
        )
        .controllerHapticFeedback(interactionSource = interactionSource)
}

/**
 * The guide star's words, one short line on a pill of the panels' glass, spaced out like the
 * eyebrows. It is the whole of its attachment, which wraps it: any margin round it would be surface
 * too, hiding what lies behind it. [alpha] is read as it is drawn, so the label fades and twinkles
 * without recomposing.
 */
@Composable
internal fun GuideHintBubble(text: String, alpha: () -> Float) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier =
            Modifier.graphicsLayer { this.alpha = alpha() }
                .height(GUIDE_HINT_HEIGHT)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(GUIDE_HINT_FILL_TOP, GUIDE_HINT_FILL_BOTTOM)))
                .background(PANEL_GLOSS)
                .border(PANEL_STROKE_WIDTH, PANEL_RIM, shape)
                .padding(horizontal = GUIDE_HINT_PADDING),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text.uppercase(), style = GuideHintText, color = PicoTheme.colorScheme.labelPrimary)
    }
}

/**
 * The guide's words with no pill: the letters alone, out on the sky, with a soft dark shadow so
 * they read over bright stars too. For the drag lesson. As tall as [GuideHintBubble], so it is
 * placed the same way. [alpha] is read as it is drawn.
 */
@Composable
internal fun GuideHintLetters(text: String, alpha: () -> Float) {
    Box(
        modifier = Modifier.graphicsLayer { this.alpha = alpha() }.height(GUIDE_HINT_HEIGHT).padding(horizontal = GUIDE_HINT_PADDING),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text.uppercase(), style = GuideHintText.copy(shadow = GUIDE_HINT_LETTERS_SHADOW), color = PicoTheme.colorScheme.labelPrimary)
    }
}

/** The letters' shadow ([GuideHintLetters]): the night's navy, soft, straight under them. */
private val GUIDE_HINT_LETTERS_SHADOW =
    androidx.compose.ui.graphics.Shadow(color = Color(0xCC03071C), offset = androidx.compose.ui.geometry.Offset(0f, 2f), blurRadius = 12f) // Glass Panel composite bottom

/** A panel's centred question, with a line under it. */
@Composable
internal fun PanelHeader(title: String, subtitle: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text = title, style = HeadingL, color = PicoTheme.colorScheme.labelPrimary, textAlign = TextAlign.Center)
        Text(text = subtitle, style = Body, color = PicoTheme.colorScheme.labelSecondary, textAlign = TextAlign.Center)
    }
}

/** A panel's heading, left-aligned, with an optional trailing element (a count). */
@Composable
internal fun PanelTitle(text: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text = text, style = HeadingL, color = PicoTheme.colorScheme.labelPrimary, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** The small pill with a number in it. */
@Composable
internal fun CountBadge(count: Int) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier =
            Modifier.offset(z = INSET_Z_OFFSET)
                .deepGlass(shape)
                .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Text(text = count.toString(), style = Badge, color = PicoTheme.colorScheme.labelSecondary)
    }
}

/** Small caps over a section, quiet: "KEY STARS", or the eyebrow over a constellation's name. */
@Composable
internal fun SectionLabel(text: String) {
    Text(text = text.uppercase(), style = Eyebrow, color = PicoTheme.colorScheme.labelTertiary)
}

/** Small caps over a story section, in the constellation name's colour: "MEANING", "DID YOU KNOW?". */
@Composable
internal fun SectionHeading(text: String) {
    Text(text = text.uppercase(), style = Eyebrow, color = PicoTheme.colorScheme.labelPrimary)
}

/** A constellation's name, large, with its epithet under it. */
@Composable
internal fun DisplayName(name: String, epithet: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = name, style = DisplayXL, color = PicoTheme.colorScheme.labelPrimary)
        if (!epithet.isNullOrBlank()) {
            Text(text = epithet, style = SubtitleItalic, color = PicoTheme.colorScheme.labelSecondary)
        }
    }
}

/** A paragraph of panel text. */
@Composable
internal fun BodyText(text: String) {
    Text(text = text, style = Body, color = PicoTheme.colorScheme.labelSecondary)
}

/** One of the two sky choices on the welcome panel. */
@Composable
internal fun SkyOptionCard(
    glyph: Painter,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(32.dp)
    Box(
        modifier =
            Modifier.width(320.dp)
                .height(300.dp)
                .tappable(shape, onClick, glass = true)
                .then(
                    if (selected) {
                        Modifier.background(Brush.verticalGradient(listOf(CARD_SELECTED_FILL_TOP, CARD_SELECTED_FILL_BOTTOM)))
                            .background(CARD_SELECTED_HIGHLIGHT)
                            .border(2.dp, SELECTED_STROKE, shape)
                    } else {
                        Modifier.background(INSET_GLASS_FILL).border(1.5.dp, PicoTheme.colorScheme.dividerLine, shape)
                    }
                )
                .padding(horizontal = 28.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(painter = glyph, contentDescription = null, modifier = Modifier.width(132.dp).height(88.dp), tint = Color.Unspecified)
            Spacer(Modifier.height(6.dp))
            Text(text = title, style = HeadingM, color = PicoTheme.colorScheme.labelPrimary)
            Text(text = subtitle, style = Caption, color = PicoTheme.colorScheme.labelSecondary, textAlign = TextAlign.Center)
        }
    }
}

/** The silver pill button: "Explore". */
@Composable
internal fun ChromeButton(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(44.dp)
    Chrome(modifier = Modifier.width(320.dp).height(88.dp), shape = shape, onClick = onClick) {
        Text(text = text, style = ButtonLabel, color = TEXT_ON_CHROME)
    }
}

/**
 * The silver pill of [ChromeButton], sized to its label rather than to the welcome panel's
 * button row: "Show me".
 */
@Composable
internal fun PillButton(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(44.dp)
    Chrome(modifier = Modifier.height(68.dp), shape = shape, onClick = onClick) {
        Text(text = text, style = ButtonLabel, color = TEXT_ON_CHROME, modifier = Modifier.padding(horizontal = 40.dp))
    }
}

/**
 * The silver surface of [ChromeButton] and [PillButton], with its own hover: dimmed at rest
 * ([CHROME_REST]), with the full [CHROME] laid over it, hidden, and shown by the system's hover
 * effect, so gaze lights it up as well as the ray and hands. The group makes the whole button the
 * target, label included.
 */
@Composable
private fun Chrome(
    modifier: Modifier,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.tappable(shape, onClick, systemHover = false).spatialHoverEffectGroup().background(CHROME_REST),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.matchParentSize()
                .spatialHoverEffect { ctx -> alpha(if (ctx.isActive) 1f else 0f) }
                .background(CHROME)
        )
        content()
    }
}

/**
 * A heading with an [action] at its top right: the action shares a line with the small [eyebrow]
 * only, so the [heading] under them (a long name) has the panel's full width.
 */
@Composable
internal fun HeadingWithAction(
    action: @Composable () -> Unit,
    eyebrow: @Composable () -> Unit,
    heading: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) { eyebrow() }
            action()
        }
        heading()
    }
}

/** North / South, over the constellation list: a [TwoWayToggle]. */
@Composable
internal fun HemisphereToggle(northSelected: Boolean, onNorth: () -> Unit, onSouth: () -> Unit) =
    TwoWayToggle(first = tr(R.string.sky_north), second = tr(R.string.sky_south), firstSelected = northSelected, onFirst = onNorth, onSecond = onSouth)

/** Show / hide the key stars' flares on the sky, under the key stars: a [TwoWayToggle]. */
@Composable
internal fun KeyStarsToggle(shown: Boolean, onShow: () -> Unit, onHide: () -> Unit) =
    TwoWayToggle(first = tr(R.string.show_stars), second = tr(R.string.hide_stars), firstSelected = shown, onFirst = onShow, onSecond = onHide)

/**
 * English / 中文, in Settings: a [TwoWayToggle] whose options are each written in their own
 * language and face, whatever the app's language, as language pickers are — so a reader of either
 * finds theirs.
 */
@Composable
internal fun LanguageToggle(englishSelected: Boolean, onEnglish: () -> Unit, onChinese: () -> Unit) =
    TwoWayToggle(
        first = "English",
        second = "中文", // in the Chinese font, whose subset includes these characters
        firstSelected = englishSelected,
        onFirst = onEnglish,
        onSecond = onChinese,
        firstStyle = SegmentBase,
        secondStyle = SegmentBase.forChinese(),
    )

/**
 * A choice of two, full width: SpatialUI's own SegmentControl, as in pico-weather-companion, so it
 * brings the native look, hover and animation. Only its colours are set: the default unselected
 * label reads near-black on dark glass, and `colors()` replaces all four at once. Its track is
 * Deep Glass.
 */
@Composable
private fun TwoWayToggle(
    first: String,
    second: String,
    firstSelected: Boolean,
    onFirst: () -> Unit,
    onSecond: () -> Unit,
    firstStyle: TextStyle = Segment,
    secondStyle: TextStyle = Segment,
) {
    val colors =
        SegmentControlDefaults.colors(
            itemBackgroundColor = Color.Transparent,
            itemContentColor = PicoTheme.colorScheme.labelSecondary,
            // The selected pill is chrome, like the Explore button, drawn by [chrome] below.
            selectedItemBackgroundColor = Color.Transparent,
            selectedItemContentColor = TEXT_ON_CHROME,
        )
    // The track is Deep Glass; SegmentControl paints its own background over the modifier, so it
    // is made transparent there and the glass goes underneath. Sizes are the design's (776:378):
    // a 72 dp track with 6 dp all round and between the options, so each pill is 60 dp tall.
    SegmentControl(
        modifier =
            Modifier.fillMaxWidth()
                .height(TOGGLE_HEIGHT)
                .offset(z = INSET_Z_OFFSET)
                .deepGlass(RoundedCornerShape(TOGGLE_HEIGHT / 2)),
        backgroundColor = Color.Transparent,
        itemSpace = TOGGLE_PADDING,
        contentPadding = TOGGLE_PADDING,
        cornerRadius = TOGGLE_HEIGHT / 2 - TOGGLE_PADDING,
    ) {
        val pill = RoundedCornerShape(TOGGLE_HEIGHT / 2 - TOGGLE_PADDING)
        fun chrome(selected: Boolean) = if (selected) Modifier.background(CHROME, pill) else Modifier
        // SegmentItem (selected / unselected content colours above)
        // SpatialUI's own item, not [tappable], so the tap sound is played here.
        SegmentItem(selected = firstSelected, onClick = { UiSounds.tap(); onFirst() }, modifier = chrome(firstSelected), colors = colors, title = { Text(first, style = firstStyle) })
        // SegmentItem
        SegmentItem(selected = !firstSelected, onClick = { UiSounds.tap(); onSecond() }, modifier = chrome(!firstSelected), colors = colors, title = { Text(second, style = secondStyle) })
    }
}

/** The two-way toggle's track height, and the room around and between its options. */
private val TOGGLE_HEIGHT = 72.dp
private val TOGGLE_PADDING = 6.dp

/**
 * The search box over the constellation list: SpatialUI's own [SearchField] (search icon, clear
 * button, the keyboard's search key), full width, on Deep Glass with light text.
 */
@Composable
internal fun ConstellationSearch(query: String, onQuery: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    SearchField(
        value = query,
        onValueChange = onQuery,
        onSearch = { keyboard?.hide() },
        modifier = Modifier.fillMaxWidth().offset(z = INSET_Z_OFFSET).deepGlass(RoundedCornerShape(SEARCH_RADIUS)),
        placeholder = { Text(tr(R.string.search_constellations), style = Body, color = PicoTheme.colorScheme.labelTertiary) },
        // SpatialUI's own magnifier, light like the text: its default tint is a dark label role.
        leadingContent = {
            Icon(
                painter = painterResource(DesignR.drawable.ic_sui_search),
                contentDescription = null,
                tint = PicoTheme.colorScheme.labelSecondary,
            )
        },
        textStyle = Body,
        cornerRadius = SEARCH_RADIUS,
        colors =
            SearchFieldDefaults.searchFieldColors(
                textColor = PicoTheme.colorScheme.labelPrimary,
                backgroundColor = Color.Transparent,
                focusedColor = DEEP_GLASS_FOCUSED,
                placeholderColor = PicoTheme.colorScheme.labelTertiary,
            ),
    )
}

/**
 * A thin scroll bar beside a list, always showing, as in the design: SpatialUI's ScrollIndicator
 * hides itself a few seconds after scrolling stops. Hidden when everything fits.
 */
@Composable
internal fun ListScrollBar(state: LazyListState, modifier: Modifier = Modifier) {
    // (thumb length, thumb position) as fractions of the track; null when there is nothing to scroll.
    val thumb by
        remember(state) {
            derivedStateOf {
                val info = state.layoutInfo
                val visible = info.visibleItemsInfo
                if (info.totalItemsCount == 0 || visible.isEmpty()) return@derivedStateOf null
                val step = visible.sumOf { it.size }.toFloat() / visible.size + info.mainAxisItemSpacing
                val content = step * info.totalItemsCount - info.mainAxisItemSpacing
                val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
                if (content <= viewport) return@derivedStateOf null
                val scrolled = state.firstVisibleItemIndex * step + state.firstVisibleItemScrollOffset
                (viewport / content) to (scrolled / (content - viewport)).coerceIn(0f, 1f)
            }
        }
    Canvas(modifier = modifier.width(SCROLL_BAR_WIDTH)) {
        val (length, position) = thumb ?: return@Canvas
        val radius = CornerRadius(size.width / 2)
        drawRoundRect(color = SCROLL_TRACK, cornerRadius = radius)
        val thumbHeight = size.height * length
        drawRoundRect(
            color = SCROLL_THUMB,
            topLeft = Offset(0f, (size.height - thumbHeight) * position),
            size = Size(size.width, thumbHeight),
            cornerRadius = radius,
        )
    }
}

private val SCROLL_BAR_WIDTH = 6.dp
private val SCROLL_TRACK = Color(0x14FFFFFF) // scroll track 8 %
private val SCROLL_THUMB = Color(0x59FFFFFF) // scroll thumb 35 %

/** The search box's corners: fully round, as SearchField's own default. */
private val SEARCH_RADIUS = 100.dp

/** What the list says when a search finds nothing. */
@Composable
internal fun EmptyListNote(text: String) {
    Text(text = text, style = Body, color = PicoTheme.colorScheme.labelTertiary, modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp))
}

/**
 * One name in the constellation list. [tag] marks a search result from the other hemisphere's
 * sky ("From the South"): picking it switches the sky.
 */
@Composable
internal fun ConstellationRow(name: String, selected: Boolean, onClick: () -> Unit, tag: String? = null) {
    val shape = RoundedCornerShape(34.dp)
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .height(68.dp)
                .tappable(shape, onClick, glass = selected, raised = selected)
                .then(
                    if (selected) {
                        Modifier.background(Brush.verticalGradient(listOf(SELECTED_FILL_TOP, SELECTED_FILL_BOTTOM)))
                            .border(1.5.dp, SELECTED_STROKE, shape)
                    } else {
                        Modifier
                    }
                )
                .padding(start = 28.dp, end = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = name,
            style = if (selected) LabelStrong else Label,
            color = if (selected) PicoTheme.colorScheme.labelPrimary else PicoTheme.colorScheme.labelSecondary,
            modifier = Modifier.weight(1f),
        )
        if (tag != null) {
            Text(text = tag, style = Caption, color = PicoTheme.colorScheme.labelTertiary)
        }
        if (selected) {
            Icon(painter = painterResource(R.drawable.ic_sparkle), contentDescription = null, modifier = Modifier.size(24.dp), tint = PicoTheme.colorScheme.labelPrimary)
        }
    }
}

/** A dark rounded well of Deep Glass, for the constellation art. */
@Composable
internal fun InsetBox(height: Dp, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .offset(z = INSET_Z_OFFSET)
                .height(height)
                .deepGlass(shape),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * A constellation's stick figure drawn flat: [lines] are polylines of points already projected to
 * -1..1 (x right, y up), [sizes] the dot radius of each point in the same units' scale (0..1).
 * A faint dotted ring sits behind it, as in the design.
 */
@Composable
internal fun ConstellationArt(lines: List<List<Pair<Offset, Float>>>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(184.dp)) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            color = ART_RING,
            radius = r * 1.02f,
            center = c,
            style = Stroke(width = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 7f))),
        )
        fun toPx(p: Offset) = Offset(c.x + p.x * r * 0.86f, c.y - p.y * r * 0.86f)
        for (line in lines) {
            for ((a, b) in line.zipWithNext()) {
                drawLine(color = ART_LINE, start = toPx(a.first), end = toPx(b.first), strokeWidth = 1.6f)
            }
        }
        for (line in lines) {
            for ((p, s) in line) {
                drawCircle(color = ART_STAR, radius = 2.2f + 3.6f * s, center = toPx(p))
            }
        }
    }
}

private val ART_RING = Color(0x26FFFFFF) // Ring
private val ART_LINE = Color(0xB3FFFFFF) // Orion Art lines
private val ART_STAR = Color(0xFFFFFFFF) // Orion Art stars

/** One of a constellation's notable stars: a tinted sparkle, a name, a line about it. */
@Composable
internal fun KeyStarRow(name: String, note: String, tint: StarTint) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .offset(z = INSET_Z_OFFSET)
                .deepGlass(shape)
                .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Icon(painter = painterResource(R.drawable.ic_sparkle), contentDescription = null, modifier = Modifier.size(28.dp), tint = tint.color)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = name, style = KeyStarName, color = PicoTheme.colorScheme.labelPrimary)
            Text(text = note, style = Caption, color = PicoTheme.colorScheme.labelSecondary)
        }
    }
}

/**
 * A round glass button with an icon, standing on its own beside a panel: Settings, Leave. A card of
 * the PanelCard recipe, on the panel's own navy glass and rim, so it reads as a small piece of it.
 */
@Composable
internal fun RoundIconButton(icon: Painter, description: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(ROUND_BUTTON_SIZE / 2)
    Box(
        modifier =
            Modifier.size(ROUND_BUTTON_SIZE)
                .tappable(shape, onClick, glass = true)
                .background(Brush.verticalGradient(listOf(PANEL_FILL_TOP, PANEL_FILL_BOTTOM)))
                .border(PANEL_STROKE_WIDTH, PANEL_RIM, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painter = icon, contentDescription = description, modifier = Modifier.size(ROUND_BUTTON_ICON), tint = PicoTheme.colorScheme.labelPrimary)
    }
}

/**
 * The quiet pill beside a [PillButton], for the choice that changes nothing ("Cancel"): the same
 * size, in glass with a hairline rather than chrome, so the chrome one reads as the action.
 */
@Composable
internal fun GlassPillButton(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(44.dp)
    Box(
        modifier =
            Modifier.height(68.dp)
                .tappable(shape, onClick, glass = true)
                .background(INSET_GLASS_FILL)
                .border(1.5.dp, PicoTheme.colorScheme.dividerLine, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = ButtonLabel, color = PicoTheme.colorScheme.labelPrimary, modifier = Modifier.padding(horizontal = 40.dp))
    }
}

/**
 * A volume in Settings: its name, then SpatialUI's own [Slider] (native drag, hover and haptics)
 * across the rest of the row, in the panel's colours: a faint track, the chrome's silver for the
 * level, and a thumb in the chrome's ink, as on the toggles' selected pill. [onSet] runs when the
 * user lets go.
 *
 * Larger than SpatialUI's Regular, and spaced apart, so it is easy to land on by gaze; under the
 * pointer its thumb swells out of the track and lightens ([VOLUME_SLIDER_SPEC], [SLIDER_THUMB_HOVER]).
 */
@Composable
internal fun VolumeSlider(label: String, value: Float, onValueChange: (Float) -> Unit, onSet: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = VOLUME_ROW_GAP / 2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(text = label, style = Label, color = PicoTheme.colorScheme.labelSecondary, modifier = Modifier.width(VOLUME_LABEL_WIDTH))
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onSet,
            modifier = Modifier.weight(1f),
            sliderSpec = VOLUME_SLIDER_SPEC,
            colors =
                SliderDefaults.sliderColors(
                    trackColor = SLIDER_TRACK,
                    progressColor = SLIDER_LEVEL,
                    progressHighColor = SLIDER_LEVEL_HOVER,
                    thumbColor = TEXT_ON_CHROME,
                    thumbHighColor = SLIDER_THUMB_HOVER,
                ),
        )
    }
}

/** Room for a volume's name: the longest, "Effects", at [Label]. */
private val VOLUME_LABEL_WIDTH = 120.dp

/** Extra room between one volume and the next (half above, half below each), beyond the section's own. */
private val VOLUME_ROW_GAP = 20.dp

/**
 * The volumes' size: a thicker track than SpatialUI's Regular (24 dp), so the whole slider, its
 * hit area, is taller; and a thumb that grows from inside the track at rest to past its edges under
 * the pointer or the hand, inside the thumb area.
 */
private val VOLUME_SLIDER_SPEC =
    SliderDefaults.sliderSpec(
        thumbAreaSize = 52.dp,
        thumbSize = 28.dp,
        thumbHoverSize = 44.dp,
        thumbPressedSize = 44.dp,
        trackHeight = 40.dp,
        segmentDotSize = 6.dp,
    )

private val SLIDER_TRACK = Color(0x2EFFFFFF) // slider track, white 18 % on glass
private val SLIDER_LEVEL = Color(0xFFDCE3F2) // Chrome mid
private val SLIDER_LEVEL_HOVER = Color(0xFFFFFFFF) // Chrome top
private val SLIDER_THUMB_HOVER = Color(0xFF4A5A94) // chrome ink, lightened under the pointer; still dark on the white level

/** One setting in the Settings panel: its quiet label over its control. */
@Composable
internal fun SettingsSection(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionLabel(label)
        content()
    }
}
