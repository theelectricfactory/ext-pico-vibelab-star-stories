package com.pico.theelectricfactory.vibelab.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Typography
import com.pico.spatial.ui.design.systemColorScheme
import com.pico.theelectricfactory.vibelab.R
import com.pico.theelectricfactory.vibelab.i18n.AppLanguage
import com.pico.theelectricfactory.vibelab.i18n.AppLanguageSetting

/*
 * Star Stories' theme, from its visual design.
 *
 * Fonts: DM Sans (body, labels, buttons; optical size 14, as designed) and Cormorant Garamond
 * (headings, display, italic subtitles). In Chinese, Noto Sans SC and Noto Serif SC stand in for
 * them ([inAppLanguage]), cut down to the characters the texts use.
 * All SIL Open Font License; texts in assets/licenses.
 *
 * Colours: the design's text and stroke colours override their PICO roles; every other role is
 * inherited from the system scheme, written out explicitly. Design colours with no PICO role
 * (glass fills, chrome gradient, star tints) are named tokens in content/PanelStyle.kt.
 */

/** DM Sans, the body face. */
internal val DmSans =
    FontFamily(
        dmSans(FontWeight.Normal, 400),
        dmSans(FontWeight.Medium, 500),
        dmSans(FontWeight.SemiBold, 600),
        dmSans(FontWeight.Bold, 700),
    )

/** Cormorant Garamond, the heading face, upright and italic. */
internal val CormorantGaramond =
    FontFamily(
        cormorant(FontWeight.Medium, 500, FontStyle.Normal),
        cormorant(FontWeight.SemiBold, 600, FontStyle.Normal),
        cormorant(FontWeight.Medium, 500, FontStyle.Italic),
        cormorant(FontWeight.SemiBold, 600, FontStyle.Italic),
    )

/** Noto Sans SC, DM Sans's stand-in for Chinese: a subset, see the file header. */
internal val NotoSansSc =
    FontFamily(
        notoSc(R.font.noto_sans_sc, FontWeight.Normal, 400),
        notoSc(R.font.noto_sans_sc, FontWeight.Medium, 500),
        notoSc(R.font.noto_sans_sc, FontWeight.SemiBold, 600),
        notoSc(R.font.noto_sans_sc, FontWeight.Bold, 700),
    )

/** Noto Serif SC, Cormorant Garamond's stand-in for Chinese headings: a smaller subset still. */
internal val NotoSerifSc =
    FontFamily(
        notoSc(R.font.noto_serif_sc, FontWeight.Medium, 500),
        notoSc(R.font.noto_serif_sc, FontWeight.SemiBold, 600),
    )

@OptIn(ExperimentalTextApi::class)
private fun notoSc(resId: Int, weight: FontWeight, wght: Int): Font =
    Font(resId = resId, weight = weight, variationSettings = FontVariation.Settings(FontVariation.weight(wght)))

/** This style as it should be set in the app's current language (a state read: see i18n/AppLanguage.kt). */
@Composable
@ReadOnlyComposable
internal fun TextStyle.inAppLanguage(): TextStyle = if (AppLanguageSetting.current == AppLanguage.Chinese) forChinese() else this

/**
 * This style set in Chinese: the Noto SC face matching its Latin one (serif for Cormorant), and
 * the adjustments Chinese wants —
 * - upright: Chinese has no italic, and a slanted ideograph only looks broken;
 * - serif a little smaller: an ideograph fills the em, while Cormorant's small letters are low, so
 *   at the same size a Chinese heading would read much bigger than the English one;
 * - no tracking, except half of a positive one (eyebrows): ideographs are already evenly spaced;
 * - a little more leading in paragraphs, which Chinese, dense and tall, needs to stay readable.
 */
internal fun TextStyle.forChinese(): TextStyle {
    val serif = fontFamily == CormorantGaramond
    return copy(
        fontFamily = if (serif) NotoSerifSc else NotoSansSc,
        fontStyle = FontStyle.Normal,
        fontSize = if (serif) fontSize * SERIF_SIZE_IN_CHINESE else fontSize,
        letterSpacing = if (letterSpacing.isSpecified && letterSpacing.value > 0f) letterSpacing * 0.5f else 0.em,
        lineHeight = if (lineHeight.isParagraph()) lineHeight.value.plus(PARAGRAPH_LEADING_IN_CHINESE).em else lineHeight,
    )
}

/** Paragraph styles are those with generous leading (Body 1.5, Caption 1.35); headings sit tighter. */
private fun TextUnit.isParagraph(): Boolean = isSpecified && type == TextUnitType.Em && value >= 1.3f

private const val SERIF_SIZE_IN_CHINESE = 0.86f
private const val PARAGRAPH_LEADING_IN_CHINESE = 0.15f

@OptIn(ExperimentalTextApi::class)
private fun dmSans(weight: FontWeight, wght: Int): Font =
    Font(
        resId = R.font.dm_sans,
        weight = weight,
        variationSettings =
            FontVariation.Settings(FontVariation.weight(wght), FontVariation.Setting("opsz", 14f)),
    )

@OptIn(ExperimentalTextApi::class)
private fun cormorant(weight: FontWeight, wght: Int, style: FontStyle): Font =
    Font(
        resId = if (style == FontStyle.Italic) R.font.cormorant_garamond_italic else R.font.cormorant_garamond,
        weight = weight,
        style = style,
        variationSettings = FontVariation.Settings(FontVariation.weight(wght)),
    )

/** Star Stories/Text/Primary. */
private val TextPrimary = Color(0xFFFFFFFF) // Text/Primary

/** Star Stories/Text/Secondary: #E6ECFF at 72 %. */
private val TextSecondary = Color(0xB8E6ECFF) // Text/Secondary

/** Star Stories/Text/Muted: #E6ECFF at 50 % (eyebrows). */
private val TextMuted = Color(0x80E6ECFF) // Text/Muted

/** Hairline strokes on inset surfaces: white at 14 %. */
private val Divider = Color(0x24FFFFFF) // inset stroke

@Composable
fun VibeLabTheme(content: @Composable () -> Unit) {
    val system = systemColorScheme(LocalContext.current)
    val colors =
        system.copy(
            fillPrimary = system.fillPrimary,
            fillSecondary = system.fillSecondary,
            fillTertiary = system.fillTertiary,
            fillLight = system.fillLight,
            labelPrimaryLight = system.labelPrimaryLight,
            labelPrimary = TextPrimary,
            labelSecondary = TextSecondary,
            labelTertiary = TextMuted,
            labelQuaternary = system.labelQuaternary,
            lightenHover = system.lightenHover,
            lightenPressed = system.lightenPressed,
            error = system.error,
            interaction = system.interaction,
            passable = system.passable,
            alert = system.alert,
            dividerLine = Divider,
        )
    // SpatialUI's own components (where no style of ours is given) in the app's language's face.
    val body = if (AppLanguageSetting.current == AppLanguage.Chinese) NotoSansSc else DmSans
    PicoTheme(colorScheme = colors, typography = PicoTheme.typography.withFontFamily(body), content = content)
}

private fun Typography.withFontFamily(fontFamily: FontFamily): Typography =
    copy(
        bodyLarge = bodyLarge.copy(fontFamily = fontFamily),
        bodyLargeMultiline = bodyLargeMultiline.copy(fontFamily = fontFamily),
        bodyMedium = bodyMedium.copy(fontFamily = fontFamily),
        bodyMediumMultiline = bodyMediumMultiline.copy(fontFamily = fontFamily),
        bodySmall = bodySmall.copy(fontFamily = fontFamily),
        bodyTiny = bodyTiny.copy(fontFamily = fontFamily),
        displayLarge = displayLarge.copy(fontFamily = fontFamily),
        displayMedium = displayMedium.copy(fontFamily = fontFamily),
        displaySmall = displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = headlineSmall.copy(fontFamily = fontFamily),
        labelLarge = labelLarge.copy(fontFamily = fontFamily),
        labelMedium = labelMedium.copy(fontFamily = fontFamily),
        labelSmall = labelSmall.copy(fontFamily = fontFamily),
        titleLarge = titleLarge.copy(fontFamily = fontFamily),
        titleMedium = titleMedium.copy(fontFamily = fontFamily),
        titleSmall = titleSmall.copy(fontFamily = fontFamily),
    )
