package dev.app8.engine.render.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import dev.app8.engine.core.model.LabelProperties
import dev.app8.engine.icons.MaterialSymbols
import dev.app8.engine.style.toFontWeight

/**
 * A symbol span of a label (app8-dsl `components/label.md` "Inline symbols"), resolved: the
 * Material Symbol drawn in the text. Sizes are multiples of the label's font size `F`.
 *
 * The symbol is an inline placeholder of the text, so that the label's measure
 * (`RenderEnv.measure`) and its drawing lay out the same string. Its box sits on the baseline
 * ([PlaceholderVerticalAlign.AboveBaseline]) and is only as tall as the symbol needs above it,
 * so the line keeps its height (a glyph of the symbol font would make it taller: Material
 * Symbols' line box is 1.2 em); the glyph is drawn in the box with its centre at half the
 * label font's cap height above the baseline. Horizontally the box is the glyph's live area
 * (`scale` wide, the 1.2 em overflowing it evenly), with the span's `spacing` outside it on
 * each side that touches a non-space character.
 */
@Immutable
internal data class InlineSymbol(
    val id: String,
    val glyph: MaterialSymbols.Glyph,
    /** Material Symbols `wght` axis, 100…700. */
    val weight: Int,
    val color: Color,
    /** The em of the Material glyph: `1.2 × scale`. */
    val em: Float,
    /** The symbol's box: the glyph's live area, `scale` wide; the em overflows it evenly. */
    val box: Float,
    /** Space before and after the box (span `spacing` on a side touching a non-space character). */
    val left: Float = 0f,
    val right: Float = 0f,
    /** The span's `spacing`, applied to the sides that touch. */
    val spacing: Float = 0f,
    /** Height of the placeholder box above the baseline. */
    val height: Float,
    /** Where the glyph's baseline is, from the top of the box. */
    val glyphBaseline: Float,
) {
    val placeholder: Placeholder get() = Placeholder((left + box + right).em, height.em, PlaceholderVerticalAlign.AboveBaseline)

    /** Where the glyph's centre is, from the left of the placeholder. */
    val centre: Float get() = left + box / 2f
}

/** A label's text with its inline symbols: [text] is drawn and measured, [plain] is what is read out. */
@Immutable
internal class LabelText(
    val text: AnnotatedString,
    val plain: String,
    val symbols: List<InlineSymbol>,
    val placeholders: List<AnnotatedString.Range<Placeholder>>,
) {
    override fun toString(): String = "$text${text.spanStyles}$symbols"
}

internal object InlineSymbols {
    /** U+2060: keeps a symbol on the line of the word it touches; zero width, never drawn. */
    const val WORD_JOINER: Char = '⁠'

    /** What an inline placeholder stands for in the string (Compose's default alternate text). */
    const val PLACEHOLDER: String = "�"

    /** The Material glyph's em per point of `scale` (the icon convention, `MediaKinds`). */
    const val EM_PER_POINT: Float = 1.2f

    /** A Material glyph's design box is its em, from the baseline up: its centre is half an em up. */
    private const val GLYPH_CENTRE_EM: Float = 0.5f

    /** The default `spacing`, em of the font size. */
    const val DEFAULT_SPACING: Float = 0.25f

    /** The part of its em a Material glyph's live area fills (20 of 24 dp). */
    private const val LIVE_AREA: Float = 5f / 6f

    /**
     * Builds [raw] with its [spans]: range spans' colors over their (mapped) ranges, symbol
     * spans as placeholders. [symbolName] resolves a span's `symbol` (expressions), [glyph] maps
     * a name to a Material glyph (null: nothing drawn), [color] parses a span color. [capHeight]
     * is the label font's cap height in em, [baseColor] / [baseWeight] its color and weight.
     */
    fun build(
        raw: String,
        spans: List<LabelProperties.Span>?,
        baseColor: Color,
        baseWeight: Int,
        capHeight: Float,
        symbolName: (String) -> String?,
        glyph: (String) -> MaterialSymbols.Glyph?,
        color: (String?) -> Color?,
    ): LabelText {
        if (spans.isNullOrEmpty()) return LabelText(AnnotatedString(raw), raw, emptyList(), emptyList())
        val ranges = spans.filter { !it.isSymbol && it.from != null && it.to != null }
        val colored = ranges.map { s ->
            val from = s.from!!.coerceIn(0, raw.length)
            Triple(from, s.to!!.coerceIn(from, raw.length), color(s.color))
        }.filter { it.second > it.first }

        // Symbols by offset, in spans order.
        val symbols = ArrayList<Pair<Int, InlineSymbol>>()
        for (s in spans) {
            if (!s.isSymbol) continue
            val name = symbolName(s.symbol!!)?.trim().orEmpty()
            if (name.isEmpty()) continue
            val g = glyph(name) ?: continue
            val at = (s.at ?: raw.length).coerceIn(0, raw.length)
            // The text color at the symbol: a range span over the character before it (the first
            // character at 0), the last such span winning as for drawn text.
            val probe = if (at > 0) at - 1 else 0
            val textColor = colored.lastOrNull { probe >= it.first && probe < it.second && it.third != null }?.third ?: baseColor
            val scale = s.scale?.toFloat()?.takeIf { it.isFinite() && it > 0f } ?: 1f
            val em = EM_PER_POINT * scale
            // The glyph (its live area, `scale` tall) centred at half the cap height: the box
            // reaches to its top, and at least to the cap height.
            val height = maxOf(capHeight, capHeight / 2f + LIVE_AREA * em / 2f)
            symbols += at to InlineSymbol(
                id = "a8.symbol.${symbols.size}",
                glyph = g,
                weight = (s.weight?.toFontWeight()?.weight ?: baseWeight).coerceIn(100, 700),
                color = color(s.color) ?: textColor,
                em = em,
                box = LIVE_AREA * em,
                spacing = s.spacing?.toFloat()?.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: DEFAULT_SPACING,
                height = height,
                glyphBaseline = height + GLYPH_CENTRE_EM * em - capHeight / 2f,
            )
        }
        if (symbols.isEmpty() && colored.isEmpty()) return LabelText(AnnotatedString(raw), raw, emptyList(), emptyList())

        val byOffset = symbols.groupBy({ it.first }, { it.second })
        val position = IntArray(raw.length + 1)
        val placeholders = ArrayList<AnnotatedString.Range<Placeholder>>()
        var lastChar: Char? = null
        val placed = ArrayList<InlineSymbol>()
        val text = buildAnnotatedString {
            for (i in 0..raw.length) {
                val here = byOffset[i].orEmpty()
                for ((k, unspaced) in here.withIndex()) {
                    val touchesBefore = lastChar.let { it != null && !it.isWhitespace() }
                    val touchesAfter = k < here.lastIndex || (i < raw.length && !raw[i].isWhitespace())
                    val sym = unspaced.copy(
                        left = if (touchesBefore) unspaced.spacing else 0f,
                        right = if (touchesAfter) unspaced.spacing else 0f,
                    )
                    placed += sym
                    // A symbol touching a non-space character stays with it at a line break.
                    if (touchesBefore && lastChar != WORD_JOINER) append(WORD_JOINER)
                    val start = length
                    appendInlineContent(sym.id, PLACEHOLDER)
                    placeholders += AnnotatedString.Range(sym.placeholder, start, length)
                    lastChar = PLACEHOLDER[0]
                    if (touchesAfter) {
                        append(WORD_JOINER)
                        lastChar = WORD_JOINER
                    }
                }
                position[i] = length
                if (i < raw.length) {
                    append(raw[i])
                    lastChar = raw[i]
                }
            }
            // Range offsets count the text alone.
            for ((from, to, c) in colored) {
                addStyle(SpanStyle(color = c ?: Color.Unspecified), position[from], position[to - 1] + 1)
            }
        }
        return LabelText(text, raw, placed, placeholders)
    }

    /** The [InlineTextContent] for [label]'s symbols in text of [fontSize]. */
    fun content(label: LabelText, fontSize: TextUnit): Map<String, InlineTextContent> =
        label.symbols.associate { s -> s.id to InlineTextContent(s.placeholder) { SymbolGlyph(s, fontSize) } }
}

@Composable
private fun SymbolGlyph(symbol: InlineSymbol, fontSize: TextUnit) {
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val size = if (fontSize.isSpecified) fontSize else androidx.compose.ui.unit.TextUnit(17f, androidx.compose.ui.unit.TextUnitType.Sp)
    val layout = remember(symbol, size, measurer) {
        measurer.measure(
            symbol.glyph.text,
            TextStyle(
                color = symbol.color,
                fontSize = size * symbol.em,
                fontFamily = MaterialSymbols.family(symbol.glyph.filled, symbol.weight, size.value * symbol.em),
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            val baseline = symbol.glyphBaseline * size.toPx()
            val centre = symbol.centre * size.toPx()
            drawText(layout, topLeft = Offset(centre - layout.size.width / 2f, baseline - layout.firstBaseline))
        },
    )
}
