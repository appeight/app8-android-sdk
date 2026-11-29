package dev.app8.engine.render.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import dev.app8.engine.icons.MaterialSymbols
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.app8.engine.core.layout.AxisValues
import dev.app8.engine.core.layout.IntrinsicMeasure
import dev.app8.engine.core.layout.Size
import dev.app8.engine.core.model.ButtonProperties
import dev.app8.engine.core.model.LabelProperties
import dev.app8.engine.core.model.style.ButtonStyle
import dev.app8.engine.core.model.style.ColorHex
import dev.app8.engine.core.model.style.LabelStyle
import dev.app8.engine.core.model.style.SystemButtonStyle
import dev.app8.engine.render.ChildrenLayout
import dev.app8.engine.render.LayoutTraits
import dev.app8.engine.render.LocalInteractionEnabled
import dev.app8.engine.render.LocalRenderEnv
import dev.app8.engine.render.RenderEnv
import dev.app8.engine.render.RenderNode
import dev.app8.engine.render.bool
import dev.app8.engine.render.hexColor
import dev.app8.engine.render.localized
import dev.app8.engine.render.string
import dev.app8.engine.render.tapModifier
import dev.app8.engine.style.IosSystemColors
import dev.app8.engine.style.ResolvedText
import dev.app8.engine.style.isDecorated
import kotlin.math.roundToInt

/** `label` (UILabel): system 17pt, one line, unless the DSL gives a text style. */
internal object LabelKind : ComponentKind {
    private val LABEL_HUGGING = AxisValues(251f, 251f)

    private class Resolved(val label: LabelText, val style: ResolvedText) {
        val text: AnnotatedString get() = label.text
    }

    private fun resolve(node: RenderNode, env: RenderEnv): Resolved {
        val props = node.content.properties as? LabelProperties ?: LabelProperties()
        val model = env.textModel((node.content.style as? LabelStyle)?.text, node)
        var style = env.labelText(model, 17f, env.labelColor, defaultLines = 1)
        props.numberOfLines?.let { n -> style = style.copy(maxLines = if (n <= 0) Int.MAX_VALUE else n) }
        // A one-line UILabel draws only the first line of multi-line text, without an ellipsis.
        val raw = node.localized(props.text).let { if (style.maxLines == 1) it.substringBefore('\n') else it }
        val spans = props.spans
        val hasSymbols = spans?.any { it.isSymbol } == true
        val label = InlineSymbols.build(
            raw = raw,
            spans = spans,
            baseColor = style.style.color,
            baseWeight = style.style.fontWeight?.weight ?: 400,
            capHeight = if (hasSymbols) env.capHeightEm(style.style) else 0f,
            symbolName = { node.string(it) },
            glyph = { MaterialSymbols.resolve(node.runtime.appContext, it, node.runtime.diagnostics, node.id) },
            color = { node.hexColor(it) },
        )
        return Resolved(label, style)
    }

    override fun traits(node: RenderNode, env: RenderEnv): LayoutTraits {
        val r = resolve(node, env)
        return LayoutTraits(
            intrinsic = IntrinsicMeasure { maxWidth -> env.measure(r.text, r.style, maxWidth, r.label.placeholders) },
            signature = "${r.label}${r.style}",
            hugging = LABEL_HUGGING,
        )
    }

    @Composable
    override fun Render(node: RenderNode, modifier: Modifier) {
        val props = node.content.properties as? LabelProperties
        val bg = node.hexColor(props?.backgroundColor?.value)
        Box(if (bg != null) modifier.background(bg) else modifier, contentAlignment = Alignment.CenterStart) {
            Text(node)
            ChildrenLayout(node, Modifier.fillMaxSize())
        }
    }

    /** The label's text, as wide as the label. */
    @Composable
    fun Text(node: RenderNode) {
        val r = resolve(node, LocalRenderEnv.current)
        if (r.label.symbols.isEmpty()) {
            DslText(r.text, r.style, Modifier.fillMaxWidth())
            return
        }
        // Symbols are decorative: TalkBack reads the text alone.
        val plain = r.label.plain
        Box(Modifier.fillMaxWidth().clearAndSetSemantics { text = AnnotatedString(plain) }) {
            DslText(r.text, r.style, Modifier.fillMaxWidth(), InlineSymbols.content(r.label, r.style.style.fontSize))
        }
    }
}

/**
 * Draws a label's or a button title's text. Underlined or struck-through text gets its
 * decoration from [decorationSegments] instead of the platform, so that it ends with the last
 * glyph of every line; with [ResolvedText.decorationEdgeTrim] the text is also laid out that
 * much wider than the label on each side (see `RenderEnv.labelText`). The glyphs are drawn by
 * the platform, unclipped, in both cases.
 */
@Composable
internal fun DslText(
    text: AnnotatedString,
    style: ResolvedText,
    modifier: Modifier = Modifier,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
) {
    if (!style.style.isDecorated) {
        BasicText(
            text = text,
            modifier = modifier.then(PixelSlack),
            style = style.style,
            overflow = style.overflow,
            softWrap = style.softWrap && style.maxLines != 1,
            maxLines = style.maxLines,
            inlineContent = inlineContent,
        )
        return
    }
    val trim = style.decorationEdgeTrim
    val pad = trim.roundToInt()
    val fonts = LocalFontFamilyResolver.current
    val density = LocalDensity.current
    val plain = remember(style.style) { style.style.copy(textDecoration = TextDecoration.None) }
    val metrics = remember(fonts, density, plain) { decorationMetrics(fonts, plain, density) }
    val slack = if (pad == 0) PixelSlack else remember(pad) { Modifier.pixelSlack(pad) }
    // Segments of the current layout: computed once per layout, read when drawing.
    val laidOut = remember { DecorationLayout() }
    val decoration = style.style.textDecoration ?: TextDecoration.None
    val clipX = style.overflow == TextOverflow.Clip
    BasicText(
        text = text,
        modifier = modifier.then(slack).drawWithContent {
            if (!laidOut.overflows) {
                drawContent()
                drawDecorations(laidOut.segments, metrics, decoration, plain.color)
                return@drawWithContent
            }
            // Text that does not fit is clipped to its bounds; with a trim they differ from
            // the label's, and the decoration is not part of the text any more.
            val from = if (clipX) pad.toFloat() else -1e5f
            val to = if (clipX) size.width - pad else 1e5f
            if (clipX && pad != 0) clipRect(left = from, top = -1e5f, right = to, bottom = 1e5f) { this@drawWithContent.drawContent() } else drawContent()
            clipRect(left = from, top = 0f, right = to, bottom = size.height) { drawDecorations(laidOut.segments, metrics, decoration, plain.color) }
        },
        style = plain,
        onTextLayout = {
            laidOut.segments = decorationSegments(it, text, trim)
            laidOut.overflows = it.hasVisualOverflow
        },
        overflow = style.overflow,
        softWrap = style.softWrap && style.maxLines != 1,
        maxLines = style.maxLines,
        inlineContent = inlineContent,
    )
}

private class DecorationLayout {
    var segments: List<DecorationSegment> = emptyList()
    var overflows: Boolean = false
}

/**
 * The solver snaps both edges of a frame to the pixel grid, so a frame can be one pixel
 * narrower than the text's measured width; lay text out 2px wider (centered on the frame)
 * so that rounding never truncates or wraps it.
 */
private val PixelSlack = Modifier.pixelSlack(0)

/**
 * [PixelSlack], with the text also [extra] px wider than its frame on each side (a trimmed
 * decoration; narrower for a negative trim).
 */
private fun Modifier.pixelSlack(extra: Int): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val p = measurable.measure(constraints)
        return@layout layout((p.width - 2 * extra).coerceAtLeast(0), p.height) { p.place(-extra, 0) }
    }
    val w = constraints.maxWidth
    val inner = slackWidth(w, extra)
    val p = measurable.measure(constraints.copy(minWidth = inner, maxWidth = inner))
    layout(w, p.height.coerceIn(constraints.minHeight, constraints.maxHeight)) { p.place(-1 - extra, 0) }
}

/** The width text is laid out at in a frame [frame] px wide: [PixelSlack] plus [extra] px on each side. */
internal fun slackWidth(frame: Int, extra: Int): Int = (frame + 2 + 2 * extra).coerceAtLeast(0)

/**
 * `button`. Without `style.system`: UIButton with a title (15pt, tint color, ripple instead
 * of iOS's dimming). With `style.system`: a native-looking filled / tinted / bordered /
 * plain button in the DSL tint, sized like `UIButton.Configuration`.
 */
internal object ButtonKind : ComponentKind {
    override val handlesTaps: Boolean get() = true

    private class Resolved(val title: String, val text: ResolvedText, val system: SystemButtonStyle?, val padH: Double, val padV: Double)

    private fun systemInsets(size: SystemButtonStyle.Size?): Pair<Double, Double> = when (size) {
        SystemButtonStyle.Size.mini -> 8.0 to 3.0
        SystemButtonStyle.Size.small -> 10.0 to 5.0
        SystemButtonStyle.Size.large -> 20.0 to 14.0
        else -> 12.0 to 7.0
    }

    private fun systemFontSize(size: SystemButtonStyle.Size?): Float = when (size) {
        SystemButtonStyle.Size.mini -> 12f
        SystemButtonStyle.Size.small -> 15f
        else -> 17f
    }

    private fun tint(system: SystemButtonStyle, env: RenderEnv, node: RenderNode? = null): Color = env.color(system.tint, node) ?: when (system.role) {
        SystemButtonStyle.Role.destructive -> IosSystemColors.of("systemRed", env.appearance)
        else -> IosSystemColors.of("systemBlue", env.appearance)
    }

    private fun foreground(system: SystemButtonStyle, env: RenderEnv, node: RenderNode? = null): Color {
        env.color(system.foreground, node)?.let { return it }
        return when (system.variant) {
            SystemButtonStyle.Variant.filled, SystemButtonStyle.Variant.borderedProminent, SystemButtonStyle.Variant.prominentGlass, null -> Color.White
            // iOS 26 `.gray()`, `.bordered()` and `.glass()` draw their title in `label`, not the
            // tint (conformance screens/ButtonExamples, apps/SystemButtonCatalog).
            SystemButtonStyle.Variant.gray, SystemButtonStyle.Variant.bordered, SystemButtonStyle.Variant.glass ->
                IosSystemColors.of("label", env.appearance)
            else -> tint(system, env, node)
        }
    }

    private fun resolve(node: RenderNode, env: RenderEnv): Resolved {
        val props = node.content.properties as? ButtonProperties ?: ButtonProperties()
        val style = node.content.style as? ButtonStyle
        val system = env.styles.let { style?.system?.value ?: style?.system?.pointerId?.let { id -> node.runtime.styles.content(id) as? SystemButtonStyle } }
        val model = env.textModel(style?.text, node)
        val title = node.string(props.text) ?: ""
        return if (system == null) {
            Resolved(title, env.labelText(model, 15f, IosSystemColors.of("systemBlue", env.appearance), 1).copy(maxLines = 1), null, 0.0, 6.0)
        } else {
            val (h, v) = systemInsets(system.size)
            val t = env.labelText(model, systemFontSize(system.size), foreground(system, env, node), 1).copy(maxLines = 1)
            Resolved(title, t, system, h, v)
        }
    }

    override fun traits(node: RenderNode, env: RenderEnv): LayoutTraits {
        val r = resolve(node, env)
        val text = AnnotatedString(r.title)
        return LayoutTraits(
            intrinsic = IntrinsicMeasure {
                val s = env.measure(text, r.text, null)
                // `style.system.image`: a symbol as tall as the title font, beside the title.
                val img = r.system?.image?.let { r.text.style.fontSize.value.toDouble() * 1.2 } ?: 0.0
                val gap = if (img > 0.0 && r.title.isNotEmpty()) (r.system?.imagePadding ?: 6.0) else 0.0
                Size(s.width + img + gap + r.padH * 2, maxOf(s.height, img) + r.padV * 2)
            },
            signature = "${r.title}${r.text}${r.system}",
        )
    }

    @Composable
    override fun Render(node: RenderNode, modifier: Modifier) {
        val env = LocalRenderEnv.current
        val r = resolve(node, env)
        val props = node.content.properties as? ButtonProperties
        val enabled = (props?.isEnabled?.let { node.bool(it) } ?: true) && LocalInteractionEnabled.current
        val system = r.system
        var m = modifier
        val shape: Shape
        if (system != null) {
            shape = when (system.cornerStyle) {
                SystemButtonStyle.CornerStyle.fixed, SystemButtonStyle.CornerStyle.small -> RoundedCornerShape(6.dp)
                SystemButtonStyle.CornerStyle.medium -> RoundedCornerShape(8.dp)
                SystemButtonStyle.CornerStyle.large -> RoundedCornerShape(12.dp)
                else -> RoundedCornerShape(percent = 50)
            }
            val tint = tint(system, env, node)
            val fill: Color? = when (system.variant) {
                SystemButtonStyle.Variant.plain -> null
                SystemButtonStyle.Variant.gray -> IosSystemColors.of("secondarySystemFill", env.appearance)
                SystemButtonStyle.Variant.tinted, SystemButtonStyle.Variant.borderedTinted -> tint.copy(alpha = 0.15f)
                // Clear glass over the backdrop reads as a neutral fill, whatever the tint.
                SystemButtonStyle.Variant.bordered, SystemButtonStyle.Variant.glass -> IosSystemColors.of("tertiarySystemFill", env.appearance)
                else -> tint
            }
            m = m.clip(shape)
            if (fill != null) m = m.background(fill)
        } else {
            shape = RectangleShape
        }
        if (!enabled) m = m.graphicsLayer { alpha = 0.4f }
        else m = m.clip(shape).then(tapModifier(node, node.content, ripple(), always = true))
        val image = system?.image
        Box(m, contentAlignment = Alignment.Center) {
            if (image == null) {
                DslText(AnnotatedString(r.title), r.text.copy(style = r.text.style.copy(textAlign = r.text.style.textAlign.takeUnless { it == TextAlign.Unspecified } ?: TextAlign.Center)))
            } else {
                SystemButtonContent(node, r.title, r.text, system, image)
            }
            ChildrenLayout(node, Modifier.fillMaxSize())
        }
    }
}

/** A system button's image (Material for an SF Symbol, or an asset) beside its title, per `imagePlacement`. */
@Composable
private fun SystemButtonContent(
    node: RenderNode,
    title: String,
    text: dev.app8.engine.style.ResolvedText,
    system: SystemButtonStyle,
    image: SystemButtonStyle.Image,
) {
    val env = LocalRenderEnv.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val size = text.style.fontSize.value * 1.2f
    val icon: @Composable () -> Unit = {
        when (image.type) {
            SystemButtonStyle.Image.Kind.symbol -> {
                val name = node.string(image.name) ?: image.name
                val glyph = dev.app8.engine.icons.MaterialSymbols.resolve(context, name, env.runtime.diagnostics, node.id)
                if (glyph != null) {
                    androidx.compose.foundation.text.BasicText(
                        glyph.text,
                        style = androidx.compose.ui.text.TextStyle(
                            color = text.style.color,
                            fontSize = env.textSize(size),
                            fontFamily = dev.app8.engine.icons.MaterialSymbols.family(glyph.filled, 500, size),
                        ),
                    )
                }
            }
            SystemButtonStyle.Image.Kind.asset -> Unit
        }
    }
    val label: @Composable () -> Unit = { if (title.isNotEmpty()) DslText(AnnotatedString(title), text) }
    val gap = androidx.compose.ui.unit.Dp(if (title.isNotEmpty()) (system.imagePadding ?: 6.0).toFloat() else 0f)
    when (system.imagePlacement) {
        SystemButtonStyle.ImagePlacement.top, SystemButtonStyle.ImagePlacement.bottom ->
            androidx.compose.foundation.layout.Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(gap),
            ) {
                if (system.imagePlacement == SystemButtonStyle.ImagePlacement.top) { icon(); label() } else { label(); icon() }
            }
        else -> androidx.compose.foundation.layout.Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(gap),
        ) {
            if (system.imagePlacement == SystemButtonStyle.ImagePlacement.trailing) { label(); icon() } else { icon(); label() }
        }
    }
}
