package dev.app8.engine.render.components

import androidx.compose.runtime.collectAsState
import dev.app8.engine.render.hexColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.text.style.TextAlign
import coil3.compose.AsyncImage
import dev.app8.engine.core.layout.IntrinsicMeasure
import dev.app8.engine.core.layout.Size
import dev.app8.engine.core.model.IconProperties
import dev.app8.engine.core.model.ImageProperties
import dev.app8.engine.core.model.style.ColorHex
import dev.app8.engine.core.model.style.ContentMode
import dev.app8.engine.core.model.style.IconStyle
import dev.app8.engine.core.model.style.ImageStyle
import dev.app8.engine.icons.MaterialSymbols
import dev.app8.engine.render.ChildrenLayout
import dev.app8.engine.render.LayoutTraits
import dev.app8.engine.render.LocalRenderEnv
import dev.app8.engine.render.RenderEnv
import dev.app8.engine.render.RenderNode
import dev.app8.engine.render.resolve
import dev.app8.engine.render.string
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import dev.app8.engine.runtime.AssetRef
import dev.app8.engine.style.DslCornerShape
import dev.app8.engine.style.IosSystemColors

/** UIView.ContentMode → Compose scale + alignment. */
internal fun ContentMode?.toScale(default: ContentMode): Pair<ContentScale, Alignment> = when (this ?: default) {
    ContentMode.scaleToFill, ContentMode.redraw -> ContentScale.FillBounds to Alignment.Center
    ContentMode.scaleAspectFit -> ContentScale.Fit to Alignment.Center
    ContentMode.scaleAspectFill -> ContentScale.Crop to Alignment.Center
    ContentMode.center -> ContentScale.None to Alignment.Center
    ContentMode.top -> ContentScale.None to Alignment.TopCenter
    ContentMode.bottom -> ContentScale.None to Alignment.BottomCenter
    ContentMode.left -> ContentScale.None to Alignment.CenterStart
    ContentMode.right -> ContentScale.None to Alignment.CenterEnd
    ContentMode.topLeft -> ContentScale.None to Alignment.TopStart
    ContentMode.topRight -> ContentScale.None to Alignment.TopEnd
    ContentMode.bottomLeft -> ContentScale.None to Alignment.BottomStart
    ContentMode.bottomRight -> ContentScale.None to Alignment.BottomEnd
}

/**
 * `focus` for `scaleAspectFill` (image.md#focus, 0.7.21): with [ContentScale.Crop], [size] is
 * the scaled image and [space] the frame. In an overflowing direction the image is offset by
 * `clamp(focus × scaled − frame / 2, 0, scaled − frame)`; otherwise it is centred. The focus
 * is in image coordinates (x from the left edge), whatever the layout direction.
 */
@androidx.compose.runtime.Immutable
internal data class FocusAlignment(val x: Float, val y: Float) : Alignment {
    override fun align(size: IntSize, space: IntSize, layoutDirection: LayoutDirection): IntOffset =
        IntOffset(focusOffset(x, size.width, space.width), focusOffset(y, size.height, space.height))
}

/** Where content [content] px long starts in a frame [frame] px long, keeping [focus] (0…1) in view. */
internal fun focusOffset(focus: Float, content: Int, frame: Int): Int =
    if (content <= frame) ((frame - content) / 2f).roundToInt()
    else -(focus * content - frame / 2f).coerceIn(0f, (content - frame).toFloat()).roundToInt()

/** A `focus.x` / `focus.y` value: a number (or numeric text) clamped to 0…1; anything else 0.5. */
internal fun focusValue(value: Any?): Float {
    val d = when (value) {
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        else -> null
    }
    return d?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)?.toFloat() ?: 0.5f
}

/** The image's `focus` alignment for `scaleAspectFill`, resolved in its scope; null without `focus`. */
internal fun RenderNode.focusAlignment(focus: ImageProperties.Focus?): FocusAlignment? {
    focus ?: return null
    fun axis(raw: String?): Float = when {
        raw == null -> 0.5f
        runtime.propertyResolver.containsExpression(raw) -> focusValue(resolve(raw))
        else -> focusValue(raw)
    }
    return FocusAlignment(axis(focus.x), axis(focus.y))
}

/** `image` (UIImageView, clipsToBounds, aspect fill by default), loaded with Coil. */
/** An `image` node's picture (asset or remote URL), or null for other nodes / no model. */
internal fun imageRef(node: RenderNode): AssetRef? = when (val m = (node.content.properties as? ImageProperties)?.model) {
    is ImageProperties.Model.LocalAsset -> AssetRef(null, node.string(m.name), null, local = true)
    is ImageProperties.Model.RemoteAsset -> {
        val url = m.asset.url?.let { node.string(it) }?.takeIf { it.isNotEmpty() }
        val name = m.asset.name?.let { node.string(it) }?.takeIf { it.isNotEmpty() }
        // A `url` that is not an absolute URL names a file in the bundle's assets (image.md).
        val relative = url != null && !url.contains("://") && !url.startsWith("data:")
        AssetRef(m.asset.id, name ?: url.takeIf { relative }, url.takeUnless { relative })
    }
    else -> null
}?.takeIf { it.id != null || it.name != null || it.url != null }

internal object ImageKind : ComponentKind {
    @Composable
    override fun Render(node: RenderNode, modifier: Modifier) {
        val env = LocalRenderEnv.current
        val style = node.content.style as? ImageStyle
        val ref: AssetRef? = imageRef(node)
        // A `photo://` reference (photos.md): the stored file, or nothing once it is deleted.
        val photoId = dev.app8.engine.runtime.PhotoStore.photoId(ref?.url) ?: dev.app8.engine.runtime.PhotoStore.photoId(ref?.name)
        val photoGeneration = if (photoId != null) dev.app8.engine.runtime.PhotoStore.generation.collectAsState().value else 0
        val (scale, centred) = style?.contentMode.toScale(ContentMode.scaleAspectFill)
        // `focus` moves an aspect-fill crop; other content modes ignore it.
        val alignment: Alignment = if ((style?.contentMode ?: ContentMode.scaleAspectFill) == ContentMode.scaleAspectFill) {
            node.focusAlignment((node.content.properties as? ImageProperties)?.focus) ?: centred
        } else {
            centred
        }
        val tint = env.color(style?.tintColor, node)
        val template = style?.renderingMode == ImageStyle.RenderingMode.alwaysTemplate
        var m = modifier.clipToBounds()
        style?.corner?.let { m = m.clip(DslCornerShape(it)) }
        Box(m) {
            if (photoId != null) {
                val file = dev.app8.engine.runtime.PhotoStore.file(LocalContext.current, node.runtime.persistenceId, photoId)
                // The generation in the key reloads after a delete; a missing file draws nothing.
                androidx.compose.runtime.key(photoGeneration) {
                    AsyncImage(
                        model = coil3.request.ImageRequest.Builder(LocalContext.current).data(file).memoryCacheKey("${file.path}#$photoGeneration").build(),
                        contentDescription = node.content.accessibility?.label,
                        imageLoader = node.runtime.imageLoader,
                        contentScale = scale,
                        alignment = alignment,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else if (ref != null && (ref.id != null || ref.name != null || ref.url != null)) {
                AsyncImage(
                    model = ref,
                    contentDescription = node.content.accessibility?.label,
                    imageLoader = node.runtime.imageLoader,
                    contentScale = scale,
                    alignment = alignment,
                    colorFilter = if (tint != null && template) ColorFilter.tint(tint) else null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            ChildrenLayout(node, Modifier.fillMaxSize())
        }
    }
}

/**
 * `icon`: SF Symbols map to Material Symbols glyphs (see [MaterialSymbols]); asset and remote
 * icons load like images. Symbol size follows `symbolFontSize` (UIImage.SymbolConfiguration
 * pointSize, 17 by default).
 */
internal object IconKind : ComponentKind {
    private val ICON_HUGGING = dev.app8.engine.core.layout.AxisValues(750f, 750f)
    private fun pointSize(node: RenderNode): Double = (node.content.style as? IconStyle)?.symbolFontSize ?: 17.0

    override fun traits(node: RenderNode, env: RenderEnv): LayoutTraits {
        val props = node.content.properties as? IconProperties ?: return LayoutTraits.NONE
        if (props.model !is IconProperties.Model.Symbol) return LayoutTraits.NONE
        val pt = pointSize(node)
        // An SF Symbol image at point size P is about 1.1P × 1.2P (web render.ts measures the same).
        // An icon hugs its glyph at defaultHigh (iOS CIconView), so a stack's extra space goes
        // to a label rather than pulling a row of icons apart (rating stars).
        return LayoutTraits(intrinsic = IntrinsicMeasure { Size(pt * 1.1, pt * 1.2) }, hugging = ICON_HUGGING, signature = "icon@$pt")
    }

    @Composable
    override fun Render(node: RenderNode, modifier: Modifier) {
        val env = LocalRenderEnv.current
        val props = node.content.properties as? IconProperties
        val style = node.content.style as? IconStyle
        val tint = node.hexColor(props?.tintColor?.value)
            ?: env.color(style?.color, node) ?: env.color(style?.tint, node)
            ?: IosSystemColors.of("systemBlue", env.appearance)
        Box(modifier, contentAlignment = Alignment.Center) {
            when (val model = props?.model) {
                is IconProperties.Model.Symbol -> {
                    val name = node.string(model.name) ?: model.name
                    val glyph = MaterialSymbols.resolve(LocalContext.current, name, node.runtime.diagnostics, node.id)
                    if (glyph != null) {
                        val pt = pointSize(node).toFloat()
                        // Material glyphs fill their em box; SF glyphs are ~1.2× the point size.
                        val size = env.textSize(pt * 1.2f)
                        BasicText(
                            glyph.text,
                            // Centred on the box and never clipped by it: one em tall, as the
                            // Material glyph fills its em box (an SF symbol overflows its frame too).
                            modifier = Modifier.wrapContentSize(Alignment.Center, unbounded = true),
                            style = TextStyle(
                                color = tint,
                                fontSize = size,
                                lineHeight = size,
                                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                                fontFamily = MaterialSymbols.family(glyph.filled, 400, pt * 1.2f),
                                textAlign = TextAlign.Center,
                            ),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                is IconProperties.Model.AssetModel -> AsyncImage(
                    model = AssetRef(null, node.string(model.name), null), contentDescription = null,
                    imageLoader = node.runtime.imageLoader, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                    colorFilter = if (style?.renderingMode == IconStyle.RenderingMode.template) ColorFilter.tint(tint) else null,
                )
                is IconProperties.Model.Remote -> AsyncImage(
                    model = AssetRef(null, null, node.string(model.url)), contentDescription = null,
                    imageLoader = node.runtime.imageLoader, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                )
                else -> Unit
            }
            ChildrenLayout(node, Modifier.fillMaxSize())
        }
    }
}
