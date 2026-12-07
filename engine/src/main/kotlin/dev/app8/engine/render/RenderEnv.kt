package dev.app8.engine.render

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import dev.app8.engine.core.layout.Size
import dev.app8.engine.core.model.style.Material
import dev.app8.engine.core.model.style.TextModel
import dev.app8.engine.core.model.style.ThemedColor
import dev.app8.engine.core.model.style.Wrapped
import dev.app8.engine.core.model.style.ColorHex
import dev.app8.engine.render.style.ColorBinder
import dev.app8.engine.render.style.StyleResolver
import dev.app8.engine.runtime.App8Runtime
import dev.app8.engine.style.App8Appearance
import dev.app8.engine.style.App8FontProvider
import dev.app8.engine.style.IosSystemColors
import dev.app8.engine.style.ResolvedText
import dev.app8.engine.style.TextSizer
import dev.app8.engine.style.colorOrNull
import dev.app8.engine.style.edgeLetterSpacing
import dev.app8.engine.style.hasSpacedDecoration
import dev.app8.engine.style.toResolvedText
import kotlin.math.ceil

/**
 * Everything rendering a screen depends on besides the node tree: the runtime, styles
 * resolved for the current appearance, and text measurement. Recreated when the appearance,
 * density or fonts change, which re-lays-out everything.
 */
@Stable
internal class RenderEnv(
    val runtime: App8Runtime,
    val appearance: App8Appearance,
    val density: Density,
    private val measurer: TextMeasurer,
    private val fonts: App8FontProvider,
    private val sizer: TextSizer,
    /** The host's layout direction: wrapping stacks and flow collections flow from its leading edge. */
    val layoutDirection: androidx.compose.ui.unit.LayoutDirection = androidx.compose.ui.unit.LayoutDirection.Ltr,
) {
    val isRtl: Boolean get() = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl

    val styles = StyleResolver(runtime.styles)

    /** This environment for [appearance] (a screen with its own `userInterfaceStyle`). */
    fun withAppearance(appearance: App8Appearance): RenderEnv =
        if (appearance == this.appearance) this else RenderEnv(runtime, appearance, density, measurer, fonts, sizer, layoutDirection)
    val isDark: Boolean get() = appearance.isDark

    /** UIColor.label. */
    val labelColor: Color get() = IosSystemColors.of("label", appearance)

    // [node]: the component the style draws, whose scope `{{…}}` colors resolve in (read
    // tracked, so a change of a variable they read redraws it). Null leaves them unset.

    fun material(w: Wrapped<Material>?, node: RenderNode? = null): Material? =
        (w?.value ?: w?.pointerId?.let { runtime.styles.content(it) as? Material })?.let { styles.material(it, binder(node)) }

    fun color(w: Wrapped<ThemedColor>?, node: RenderNode? = null): Color? = styles.color(w, binder(node))?.let { Wrapped.of(it).colorOrNull(appearance) }

    fun textModel(w: Wrapped<TextModel>?, node: RenderNode? = null): TextModel? =
        (w?.value ?: w?.pointerId?.let { runtime.styles.content(it) as? TextModel })?.let { styles.text(it, binder(node)) }

    private fun binder(node: RenderNode?): ColorBinder? = node?.colorBinder()

    /**
     * The text style of a label/button: the DSL's, or UIKit's default ([defaultSize] pt system
     * font, [defaultColor], [defaultLines] lines) when the DSL gives none.
     */
    fun text(model: TextModel?, defaultSize: Float, defaultColor: Color, defaultLines: Int): ResolvedText {
        if (model == null) {
            return ResolvedText(
                style = TextStyle(color = defaultColor, fontSize = sizer.size(defaultSize), fontFamily = FontFamily.Default),
                maxLines = if (defaultLines <= 0) Int.MAX_VALUE else defaultLines,
                overflow = TextOverflow.Ellipsis,
                softWrap = true,
            )
        }
        val r = model.toResolvedText(appearance, fonts, sizer, ::naturalLineHeightEm)
        return if (r.style.color == Color.Unspecified) r.copy(style = r.style.copy(color = defaultColor)) else r
    }

    /**
     * [text] for text that is drawn by `DslText` (labels, button titles): underlined or
     * struck-through text with letter spacing also gets its [ResolvedText.decorationEdgeTrim],
     * which [measure] takes off the width and `DslText` lays out around. Controls that draw
     * their text themselves (pickers, text fields) use [text]: their frame is the whole line.
     */
    fun labelText(model: TextModel?, defaultSize: Float, defaultColor: Color, defaultLines: Int): ResolvedText =
        text(model, defaultSize, defaultColor, defaultLines)
            .let { if (it.style.hasSpacedDecoration) it.copy(decorationEdgeTrim = edgeSpacing(it.style)) else it }

    /**
     * What the platform adds outside the first and the last glyph of a line in [style], in
     * pixels: half the spacing (negative for negative spacing) or nothing, decided by measuring one glyph with and without
     * the letter spacing, since it depends on the Android version. Cached per font, size and
     * spacing.
     */
    private fun edgeSpacing(style: TextStyle): Float =
        edgeCache.getOrPut(listOf(style.fontFamily, style.fontWeight, style.fontSize, style.letterSpacing)) {
            runCatching {
                val probe = TextStyle(fontFamily = style.fontFamily, fontWeight = style.fontWeight, fontSynthesis = style.fontSynthesis, fontSize = style.fontSize)
                fun width(s: TextStyle) = measurer.measure(AnnotatedString("H"), s, maxLines = 1, density = density).getLineRight(0)
                // Letter spacing is em of the font size (TextStyles), which Compose scales as sp.
                val spacingPx = with(density) { style.fontSize.toPx() } * style.letterSpacing.value
                edgeLetterSpacing(width(probe.copy(letterSpacing = style.letterSpacing)), width(probe), spacingPx)
            }.getOrDefault(0f)
        }

    private val edgeCache = HashMap<List<Any?>, Float>()

    fun textSize(points: Float) = sizer.size(points)

    /**
     * A bundle font's natural line height (UIFont.lineHeight: ascender + descender +
     * leading) as a multiple of its size: one line laid out with no line height, at 100 sp
     * without font scaling. Cached per family and weight.
     */
    private fun naturalLineHeightEm(family: FontFamily, weight: FontWeight): Float? =
        naturalCache.getOrPut(family to weight) {
            runCatching {
                val unscaled = Density(density.density, 1f)
                val r = measurer.measure(
                    AnnotatedString("Hg"), TextStyle(fontFamily = family, fontWeight = weight, fontSize = 100.sp),
                    maxLines = 1, density = unscaled,
                )
                (r.size.height / (100f * density.density)).takeIf { it in 0.5f..4f }
            }.getOrNull()
        }

    private val naturalCache = HashMap<Pair<FontFamily, FontWeight>, Float?>()

    private val fontResolver: FontFamily.Resolver by lazy { createFontFamilyResolver(runtime.appContext) }

    /**
     * The cap height of [style]'s font (the top of "H" above the baseline) as a multiple of its
     * size; 0.7 when the font cannot be resolved. Cached per family, weight and style.
     */
    fun capHeightEm(style: TextStyle): Float =
        capCache.getOrPut(listOf(style.fontFamily, style.fontWeight, style.fontStyle)) {
            runCatching {
                val typeface = fontResolver.resolve(
                    style.fontFamily, style.fontWeight ?: FontWeight.Normal,
                    style.fontStyle ?: FontStyle.Normal, style.fontSynthesis ?: FontSynthesis.All,
                ).value as Typeface
                val bounds = Rect()
                Paint().apply { this.typeface = typeface; textSize = 100f }.getTextBounds("H", 0, 1, bounds)
                (-bounds.top / 100f).takeIf { it in 0.3f..1.2f }
            }.getOrNull() ?: 0.7f
        }

    private val capCache = HashMap<List<Any?>, Float>()

    /**
     * UILabel `intrinsicContentSize` in points: the natural single-line size, or wrapped at
     * [maxWidth]. Rounded up to whole pixels so the solved frame never wraps the text again.
     */
    fun measure(
        text: AnnotatedString,
        style: ResolvedText,
        maxWidth: Double?,
        placeholders: List<AnnotatedString.Range<Placeholder>> = emptyList(),
    ): Size {
        if (text.isEmpty()) return Size(0.0, 0.0)
        val d = density.density
        // A trimmed decoration (ResolvedText.decorationEdgeTrim): the text is laid out that
        // much wider on each side than the label (narrower for negative letter spacing),
        // whose width is the text from its first glyph to the end of its last.
        val trim = 2 * style.decorationEdgeTrim
        val constraints = if (maxWidth == null || style.maxLines == 1) Constraints() else Constraints(maxWidth = ceil(maxWidth * d + trim - 0.01).toInt().coerceAtLeast(0))
        val r: TextLayoutResult = measurer.measure(
            text, style.style, overflow = style.overflow, softWrap = style.softWrap && style.maxLines != 1,
            maxLines = style.maxLines, placeholders = placeholders, constraints = constraints, density = density,
        )
        val hug = maxWidth != null && style.maxLines != 1
        val w: Float = if (!hug && trim == 0f) r.size.width.toFloat() else {
            // The widest line, not the constraint (UILabel hugs its text); for a trimmed label
            // always, unrounded, so that taking the trim off stays exact.
            var max = 0f
            for (i in 0 until r.lineCount) max = maxOf(max, r.getLineRight(i) - r.getLineLeft(i))
            // Never beyond the layout: a truncated line can report more than it draws.
            if (hug) minOf(ceil(max), r.size.width.toFloat()) else max
        }
        return Size(ceil((w - trim).coerceAtLeast(0f).toDouble() - 0.01) / d, ceil(r.size.height.toDouble()) / d)
    }
}

/**
 * Binds `{{…}}` style colors in this node's scope (tracked reads): a hex result is the color;
 * anything else leaves the field unset and logs `style.color.invalid` (once per value).
 */
internal fun RenderNode.colorBinder(): ColorBinder = ColorBinder { expression ->
    val text = string(expression)?.trim().orEmpty()
    if (ColorHex.isValidHexString(text)) {
        ThemedColor(ThemedColor.Source.SINGLE_HEX, light = ColorHex.parse(text))
    } else {
        if (runtime.warnedNames.add("color:$key:$expression=$text")) {
            runtime.diagnostics.warn("style.color.invalid", "'$expression' in $key gave '$text', not a hex color; left unset")
        }
        null
    }
}

internal val LocalRenderEnv = staticCompositionLocalOf<RenderEnv> { error("No App8 RenderEnv") }
