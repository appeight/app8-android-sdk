package dev.app8.engine.core.model

import dev.app8.engine.core.model.style.Font

// Per-component `properties` models (iOS `Components/<Name>/C<Name>Model.swift`). Expression strings stay raw.

/** `view` / `screen`. All fields accept `{{expressions}}`; animated fields accept `{ value, animation }`. */
public data class ViewProperties(
    val backgroundColor: AnimatedValue<String>? = null,
    val cornerRadius: Double? = null,
    val transformScale: AnimatedValue<String>? = null,
    val transformTranslateX: AnimatedValue<String>? = null,
    val transformTranslateY: AnimatedValue<String>? = null,
    val isHidden: String? = null,
    val alpha: AnimatedValue<String>? = null,
    /** Degrees, clockwise, about the centre; composes as translate, then rotate, then scale. */
    val transformRotation: AnimatedValue<String>? = null,
)

internal fun decodeViewProperties(c: Cursor): ViewProperties {
    c.obj()
    return ViewProperties(
        backgroundColor = c.opt("backgroundColor", ::decodeAnimatedString),
        cornerRadius = c.optDouble("cornerRadius"),
        transformScale = c.opt("transformScale", ::decodeAnimatedString),
        transformTranslateX = c.opt("transformTranslateX", ::decodeAnimatedString),
        transformTranslateY = c.opt("transformTranslateY", ::decodeAnimatedString),
        isHidden = c.optHidden(),
        alpha = c.opt("alpha", ::decodeAnimatedString),
        transformRotation = c.opt("transformRotation", ::decodeAnimatedString),
    )
}

public data class ButtonProperties(val text: String = "", val isEnabled: String? = null, val isSelected: String? = null)

internal fun decodeButtonProperties(c: Cursor): ButtonProperties {
    c.obj()
    return ButtonProperties(c.optString("text") ?: "", c.optScalar("isEnabled"), c.optScalar("isSelected"))
}

public data class ImageProperties(
    val type: Type,
    val model: Model,
    /** `focus` (0.7.21): the point a `scaleAspectFill` crop keeps in view. */
    val focus: Focus? = null,
) {
    /**
     * `focus.x` / `focus.y` as written: a number's JSON text or an expression; null when
     * missing or not a number/string. Resolved at render time (clamped 0…1, else 0.5).
     */
    public data class Focus(val x: String? = null, val y: String? = null)

    @Suppress("EnumEntryName")
    public enum class Type { localAsset, remoteAsset, none }

    public sealed interface Model {
        public data class LocalAsset(val name: String) : Model
        public data class RemoteAsset(val asset: Asset) : Model
        public data object None : Model
    }
}

internal fun decodeImageProperties(c: Cursor): ImageProperties {
    c.obj()
    // `type` is optional (image.md documents only `url` / `asset`): inferred from the keys present.
    val type = c.opt("type") { it.strictEnum<ImageProperties.Type>() } ?: when {
        c.hasNonNull("url") -> ImageProperties.Type.remoteAsset
        c.hasNonNull("asset") || c.hasNonNull("name") -> ImageProperties.Type.localAsset
        else -> ImageProperties.Type.none
    }
    val model = when (type) {
        ImageProperties.Type.localAsset -> ImageProperties.Model.LocalAsset(c.optString("name") ?: c.reqString("asset"))
        ImageProperties.Type.remoteAsset -> ImageProperties.Model.RemoteAsset(decodeAsset(c))
        ImageProperties.Type.none -> ImageProperties.Model.None
    }
    // New in 0.7.21: decoded leniently; a mistyped focus centres, never an error.
    val focus = c.attempt { cur ->
        cur.opt("focus") { f ->
            f.obj()
            ImageProperties.Focus(f.attempt { it.optScalar("x") }, f.attempt { it.optScalar("y") })
        }
    }
    return ImageProperties(type, model, focus)
}

public data class IconProperties(
    val type: Type,
    val model: Model,
    val backgroundColor: AnimatedValue<String>? = null,
    val tintColor: AnimatedValue<String>? = null,
    val isHidden: String? = null,
) {
    @Suppress("EnumEntryName")
    public enum class Type { symbol, asset, remote, none }

    public sealed interface Model {
        /** SF Symbol name; on Android mapped to a Material Symbol (or overridden via the node's `android` object). */
        public data class Symbol(val name: String) : Model
        public data class AssetModel(val name: String) : Model
        public data class Remote(val url: String) : Model
        public data object None : Model
    }
}

internal fun decodeIconProperties(c: Cursor): IconProperties {
    c.obj()
    val type = c.req("type") { it.strictEnum<IconProperties.Type>() }
    val backgroundColor = c.opt("backgroundColor", ::decodeAnimatedString)
    val tintColor = c.opt("tintColor", ::decodeAnimatedString)
    val isHidden = c.optHidden()
    val model = when (type) {
        IconProperties.Type.symbol -> IconProperties.Model.Symbol(c.reqString("name"))
        IconProperties.Type.asset -> IconProperties.Model.AssetModel(c.reqString("name"))
        IconProperties.Type.remote -> IconProperties.Model.Remote(
            c.req("url") { u -> u.string().also { if (it.isEmpty()) u.fail("invalid URL") } },
        )
        IconProperties.Type.none -> IconProperties.Model.None
    }
    return IconProperties(type, model, backgroundColor, tintColor, isHidden)
}

public data class LabelProperties(
    val text: LocalizedString = LocalizedString.Literal(""),
    val backgroundColor: AnimatedValue<String>? = null,
    val isHidden: String? = null,
    val numberOfLines: Int? = null,
    val spans: List<Span>? = null,
) {
    /**
     * A range span (`from`/`to`: a style over part of the text) or, with [symbol], a symbol
     * span: an SF Symbol drawn inside the text before the UTF-16 offset [at] (default: the end
     * of the text), [scale] × the font size, in [color] and [weight] when given, [spacing] em
     * from a character it touches (since 0.7.20).
     * Range spans have [from] and [to]; a symbol span ignores them.
     */
    public data class Span(
        val from: Int? = null,
        val to: Int? = null,
        val fontFamily: String? = null,
        val color: String? = null,
        /** SF Symbol name; may be a `{{expression}}` (kept raw). */
        val symbol: String? = null,
        val at: Int? = null,
        val scale: Double? = null,
        val weight: Font.Weight? = null,
        /** Symbol spans: em of the font size between the symbol and a character it touches (default 0.25). */
        val spacing: Double? = null,
    ) {
        val isSymbol: Boolean get() = symbol != null
    }
}

internal fun decodeLabelProperties(c: Cursor): LabelProperties {
    c.obj()
    return LabelProperties(
        text = c.opt("text", ::decodeLocalizedString) ?: LocalizedString.Literal(""),
        backgroundColor = c.opt("backgroundColor", ::decodeAnimatedString),
        isHidden = c.optHidden(),
        numberOfLines = c.optInt("numberOfLines"),
        spans = c.opt("spans") { a ->
            a.list { s ->
                s.obj()
                // A symbol span, a range span, or (neither) nothing.
                if (s.hasNonNull("symbol")) {
                    LabelProperties.Span(
                        fontFamily = s.optString("fontFamily"),
                        color = s.optString("color"),
                        symbol = s.reqString("symbol"),
                        at = s.optInt("at"),
                        scale = s.optDouble("scale"),
                        weight = s.optEnum<Font.Weight>("weight"),
                        spacing = s.optDouble("spacing"),
                    )
                } else if (s.hasNonNull("from") && s.hasNonNull("to")) {
                    LabelProperties.Span(s.req("from") { it.int() }, s.req("to") { it.int() }, s.optString("fontFamily"), s.optString("color"))
                } else {
                    null
                }
            }.filterNotNull()
        },
    )
}

public data class ScrollViewProperties(
    val direction: Direction? = null,
    val showsIndicator: Boolean? = null,
    val outputVariable: String? = null,
    val scrollThreshold: Double? = null,
    val contentInset: EdgeInsets? = null,
    val contentInsetAdjustment: ContentInsetAdjustment? = null,
    val bounces: Boolean? = null,
    val pagingEnabled: Boolean? = null,
    val keyboardDismissMode: KeyboardDismissMode? = null,
    val decelerationRate: DecelerationRate? = null,
    val autoScroll: AutoScroll? = null,
    val minimumZoomScale: Double? = null,
    /** Above 1 turns pinch zoom on. */
    val maximumZoomScale: Double? = null,
    /** Default: true when zoom is on. */
    val doubleTapZoom: Boolean? = null,
    /** Stretchy top (scroll-view.md): the pull-down at the top scales the hero about its bottom centre (0.7.11). */
    val stretchesTopChild: Boolean? = null,
) {
    /** True when `maximumZoomScale` > 1. */
    public val isZoomEnabled: Boolean get() = (maximumZoomScale ?: 1.0) > 1.0

    @Suppress("EnumEntryName")
    public enum class Direction { vertical, horizontal }

    @Suppress("EnumEntryName")
    public enum class ContentInsetAdjustment {
        never,
        automatic,
        /** Only the bottom edge follows the safe area; the content starts under the top bars (0.7.11). */
        bottom,
        ;

        /** Whether the top content inset follows the safe area. */
        public val adjustsTop: Boolean get() = this == automatic

        /** Whether the bottom content inset follows the safe area. */
        public val adjustsBottom: Boolean get() = this != never
    }

    @Suppress("EnumEntryName")
    public enum class KeyboardDismissMode { none, onDrag, interactive }

    @Suppress("EnumEntryName")
    public enum class DecelerationRate { normal, fast }

    public data class AutoScroll(val speed: Double, val infinite: Boolean? = null, val loopGap: Double? = null)
}

internal fun decodeScrollViewProperties(c: Cursor): ScrollViewProperties {
    c.obj()
    return ScrollViewProperties(
        direction = c.optEnum<ScrollViewProperties.Direction>("direction"),
        showsIndicator = c.optBool("showsIndicator"),
        outputVariable = c.optString("outputVariable"),
        scrollThreshold = c.optDouble("scrollThreshold"),
        contentInset = c.opt("contentInset", ::decodeEdgeInsets),
        // Lenient: an unknown value reads as `automatic` (as engines up to 0.7.10 read `bottom`).
        contentInsetAdjustment = c.attempt { it.optSafeEnum("contentInsetAdjustment", ScrollViewProperties.ContentInsetAdjustment.automatic) },
        bounces = c.optBool("bounces"),
        pagingEnabled = c.optBool("pagingEnabled"),
        keyboardDismissMode = c.optEnum<ScrollViewProperties.KeyboardDismissMode>("keyboardDismissMode"),
        decelerationRate = c.optEnum<ScrollViewProperties.DecelerationRate>("decelerationRate"),
        autoScroll = c.opt("autoScroll") { a ->
            a.obj()
            ScrollViewProperties.AutoScroll(a.reqDouble("speed"), a.optBool("infinite"), a.optDouble("loopGap"))
        },
        minimumZoomScale = c.optDouble("minimumZoomScale"),
        maximumZoomScale = c.optDouble("maximumZoomScale"),
        doubleTapZoom = c.optBool("doubleTapZoom"),
        stretchesTopChild = c.optBool("stretchesTopChild"),
    )
}

public data class StackViewProperties(
    val axis: String? = null,
    val spacing: Double? = null,
    val alignment: String? = null,
    val distribution: String? = null,
    val backgroundColor: String? = null,
    val cornerRadius: Double? = null,
)

internal fun decodeStackViewProperties(c: Cursor): StackViewProperties {
    c.obj()
    return StackViewProperties(
        c.optString("axis"), c.optDouble("spacing"), c.optString("alignment"),
        c.optString("distribution"), c.optString("backgroundColor"), c.optDouble("cornerRadius"),
    )
}

public data class ActivityIndicatorProperties(val isAnimating: String? = null, val hidesWhenStopped: Boolean? = null)

internal fun decodeActivityIndicatorProperties(c: Cursor): ActivityIndicatorProperties {
    c.obj()
    return ActivityIndicatorProperties(c.optScalar("isAnimating"), c.optBool("hidesWhenStopped"))
}

public data class DatePickerProperties(
    val selectedDate: String? = null,
    val bindVariable: String? = null,
    val datePickerMode: Mode? = null,
    val displayStyle: DisplayStyle? = null,
    val minimumDate: String? = null,
    val maximumDate: String? = null,
    val isEnabled: String? = null,
) {
    @Suppress("EnumEntryName")
    public enum class Mode { date, time, dateAndTime, countdownTimer }

    @Suppress("EnumEntryName")
    public enum class DisplayStyle { compact, inline, wheels }
}

internal fun decodeDatePickerProperties(c: Cursor): DatePickerProperties {
    c.obj()
    return DatePickerProperties(
        selectedDate = c.optString("selectedDate"),
        bindVariable = c.optString("bindVariable"),
        datePickerMode = c.optEnum<DatePickerProperties.Mode>("datePickerMode"),
        displayStyle = c.optEnum<DatePickerProperties.DisplayStyle>("displayStyle"),
        minimumDate = c.optString("minimumDate"),
        maximumDate = c.optString("maximumDate"),
        isEnabled = c.optScalar("isEnabled"),
    )
}

public data class PageControlProperties(
    val numberOfPages: String? = null,
    val currentPage: String? = null,
    val bindVariable: String? = null,
    val hidesForSinglePage: Boolean? = null,
    /** `style` (0.7.16): the capsule and default dot look. Missing or unknown: [Style.automatic]. */
    val style: Style = Style.automatic,
) {
    /**
     * `light`: light capsule, dark dots; `dark`: dark capsule, light dots; `automatic`: by the
     * appearance the control renders in (the screen's `userInterfaceStyle`, else the app's).
     */
    @Suppress("EnumEntryName")
    public enum class Style {
        automatic, light, dark;

        /** Whether the control draws dark (dark capsule, light dots) when the screen renders dark or not. */
        public fun isDark(screenDark: Boolean): Boolean = when (this) {
            light -> false
            dark -> true
            automatic -> screenDark
        }
    }
}

internal fun decodePageControlProperties(c: Cursor): PageControlProperties {
    c.obj()
    return PageControlProperties(
        c.optScalar("numberOfPages"), c.optScalar("currentPage"), c.optString("bindVariable"), c.optBool("hidesForSinglePage"),
        style = c.attempt { it.optSafeEnum("style", PageControlProperties.Style.automatic) } ?: PageControlProperties.Style.automatic,
    )
}

public data class PickerProperties(
    val options: List<Option>? = null,
    val selectedValue: String? = null,
    val bindVariable: String? = null,
    val displayMode: DisplayMode? = null,
    val placeholder: String? = null,
    val isEnabled: String? = null,
    /** With an `object` variable in [bindVariable]: the key the selection is written under (expression). */
    val bindKey: String? = null,
    /** `options` given as an expression (`"{{item.variants}}"`) resolving to `[{value, label}]`. */
    val optionsExpression: String? = null,
) {
    public data class Option(val value: String, val label: String, val icon: String? = null)

    @Suppress("EnumEntryName")
    public enum class DisplayMode { menu, segmented }
}

internal fun decodePickerProperties(c: Cursor): PickerProperties {
    c.obj()
    return PickerProperties(
        options = c.opt("options") { a ->
            if (a.stringOrNull() != null) return@opt null
            a.list { o -> o.obj(); PickerProperties.Option(o.reqString("value"), o.reqString("label"), o.optString("icon")) }
        },
        selectedValue = c.optString("selectedValue"),
        bindVariable = c.optString("bindVariable"),
        displayMode = c.optEnum<PickerProperties.DisplayMode>("displayMode"),
        placeholder = c.optString("placeholder"),
        isEnabled = c.optScalar("isEnabled"),
        bindKey = c.optString("bindKey"),
        optionsExpression = c.opt("options") { it.stringOrNull() },
    )
}

public data class ShapeProperties(
    val kind: Kind,
    val progress: AnimatedValue<String>? = null,
    val startAngle: Double? = null,
    val lineWidth: Double? = null,
    val lineCap: LineCap? = null,
    val strokeColor: String? = null,
    val trackColor: String? = null,
    val trackLineWidth: Double? = null,
    val animationDuration: Double? = null,
    val animationCurve: String? = null,
    val fillColor: String? = null,
    val points: List<Point>? = null,
    val smooth: Boolean? = null,
    val closed: Boolean? = null,
) {
    @Suppress("EnumEntryName")
    public enum class Kind { arc, bar, circle, line, polyline }

    @Suppress("EnumEntryName")
    public enum class LineCap { round, butt, square }

    /** Point coordinates; literals or expressions. */
    public data class Point(val x: String, val y: String)
}

internal fun decodeShapeProperties(c: Cursor): ShapeProperties {
    c.obj()
    return ShapeProperties(
        kind = c.req("kind") { it.strictEnum<ShapeProperties.Kind>() },
        progress = c.opt("progress", ::decodeAnimatedString),
        startAngle = c.optDouble("startAngle"),
        lineWidth = c.optDouble("lineWidth"),
        lineCap = c.optEnum<ShapeProperties.LineCap>("lineCap"),
        strokeColor = c.optString("strokeColor"),
        trackColor = c.optString("trackColor"),
        trackLineWidth = c.optDouble("trackLineWidth"),
        animationDuration = c.optDouble("animationDuration"),
        animationCurve = c.optString("animationCurve"),
        fillColor = c.optString("fillColor"),
        points = c.opt("points") { a -> a.list { p -> p.obj(); ShapeProperties.Point(p.reqString("x"), p.reqString("y")) } },
        smooth = c.optBool("smooth"),
        closed = c.optBool("closed"),
    )
}

public data class ShimmerProperties(val isAnimating: String? = null, val duration: Double? = null, val direction: Direction? = null) {
    @Suppress("EnumEntryName")
    public enum class Direction { leftToRight, rightToLeft, topToBottom }
}

internal fun decodeShimmerProperties(c: Cursor): ShimmerProperties {
    c.obj()
    return ShimmerProperties(c.optScalar("isAnimating"), c.optDouble("duration"), c.optEnum<ShimmerProperties.Direction>("direction"))
}

public data class SliderProperties(
    val value: String? = null,
    val minimumValue: Float? = null,
    val maximumValue: Float? = null,
    val step: Float? = null,
    val bindVariable: String? = null,
    val isEnabled: String? = null,
)

internal fun decodeSliderProperties(c: Cursor): SliderProperties {
    c.obj()
    return SliderProperties(
        c.optScalar("value"), c.optFloat("minimumValue"), c.optFloat("maximumValue"),
        c.optFloat("step"), c.optString("bindVariable"), c.optScalar("isEnabled"),
    )
}

public data class ToggleProperties(val isOn: String? = null, val bindVariable: String? = null, val isEnabled: String? = null)

internal fun decodeToggleProperties(c: Cursor): ToggleProperties {
    c.obj()
    return ToggleProperties(c.optScalar("isOn"), c.optString("bindVariable"), c.optScalar("isEnabled"))
}

@Suppress("EnumEntryName")
public enum class KeyboardType {
    default, asciiCapable, numbersAndPunctuation, URL, numberPad, phonePad, namePhonePad, emailAddress,
    decimalPad, twitter, webSearch, asciiCapableNumberPad,
}

/** Autofill hint. The DSL value `"name"` is [name_] (`name` clashes with `Enum.name`); match on [raw]. */
@Suppress("EnumEntryName")
public enum class TextContentType {
    username, password, newPassword, oneTimeCode,
    emailAddress, telephoneNumber, name_, givenName, familyName, middleName, nickname, namePrefix, nameSuffix,
    addressCity, addressState, addressCityAndState, countryName, fullStreetAddress, streetAddressLine1,
    streetAddressLine2, postalCode, sublocality,
    creditCardNumber, creditCardExpiration, creditCardExpirationMonth, creditCardExpirationYear,
    creditCardSecurityCode, creditCardName, creditCardGivenName, creditCardMiddleName, creditCardFamilyName, creditCardType,
    organizationName, jobTitle, URL, dateTime, birthdate, birthdateDay, birthdateMonth, birthdateYear,
    flightNumber, shipmentTrackingNumber;

    /** The DSL string. */
    public val raw: String get() = name.removeSuffix("_")
}

@Suppress("EnumEntryName")
public enum class ReturnKeyType { default, go, google, join, next, route, search, send, yahoo, done, emergencyCall, `continue` }

@Suppress("EnumEntryName")
public enum class AutocapitalizationType { none, words, sentences, allCharacters }

public data class TextFieldProperties(
    val placeholder: String? = null,
    val text: String? = null,
    val bindVariable: String? = null,
    val keyboardType: KeyboardType? = null,
    val textContentType: TextContentType? = null,
    val returnKeyType: ReturnKeyType? = null,
    val isSecure: Boolean? = null,
    val autocapitalization: AutocapitalizationType? = null,
    val autocorrection: Boolean? = null,
    val maxLength: Int? = null,
    val inputMask: String? = null,
    val allowedCharacters: String? = null,
    val isEnabled: Boolean? = null,
    val clearButtonMode: ClearButtonMode? = null,
) {
    @Suppress("EnumEntryName")
    public enum class ClearButtonMode { never, whileEditing, unlessEditing, always }
}

internal fun decodeTextFieldProperties(c: Cursor): TextFieldProperties {
    c.obj()
    return TextFieldProperties(
        placeholder = c.optString("placeholder"),
        text = c.optString("text"),
        bindVariable = c.optString("bindVariable"),
        keyboardType = c.optEnum<KeyboardType>("keyboardType"),
        textContentType = c.optEnum<TextContentType>("textContentType") { it.raw },
        returnKeyType = c.optEnum<ReturnKeyType>("returnKeyType"),
        isSecure = c.optBool("isSecure"),
        autocapitalization = c.optEnum<AutocapitalizationType>("autocapitalization"),
        autocorrection = c.optBool("autocorrection"),
        maxLength = c.optInt("maxLength"),
        inputMask = c.optString("inputMask"),
        allowedCharacters = c.optString("allowedCharacters"),
        isEnabled = c.optBool("isEnabled"),
        clearButtonMode = c.optEnum<TextFieldProperties.ClearButtonMode>("clearButtonMode"),
    )
}

public data class TextViewProperties(
    val placeholder: String? = null,
    val text: String? = null,
    val bindVariable: String? = null,
    val keyboardType: KeyboardType? = null,
    val textContentType: TextContentType? = null,
    val returnKeyType: ReturnKeyType? = null,
    val autocapitalization: AutocapitalizationType? = null,
    val autocorrection: Boolean? = null,
    val maxLength: Int? = null,
    val isEnabled: Boolean? = null,
    val scrollEnabled: Boolean? = null,
    val autoGrow: Boolean? = null,
    val maxHeight: Double? = null,
    val minHeight: Double? = null,
)

internal fun decodeTextViewProperties(c: Cursor): TextViewProperties {
    c.obj()
    return TextViewProperties(
        placeholder = c.optString("placeholder"),
        text = c.optString("text"),
        bindVariable = c.optString("bindVariable"),
        keyboardType = c.optEnum<KeyboardType>("keyboardType"),
        textContentType = c.optEnum<TextContentType>("textContentType") { it.raw },
        returnKeyType = c.optEnum<ReturnKeyType>("returnKeyType"),
        autocapitalization = c.optEnum<AutocapitalizationType>("autocapitalization"),
        autocorrection = c.optBool("autocorrection"),
        maxLength = c.optInt("maxLength"),
        isEnabled = c.optBool("isEnabled"),
        scrollEnabled = c.optBool("scrollEnabled"),
        autoGrow = c.optBool("autoGrow"),
        maxHeight = c.optDouble("maxHeight"),
        minHeight = c.optDouble("minHeight"),
    )
}

public data class VideoProperties(
    val type: Type,
    val model: Model,
    val autoplay: Boolean = true,
    val loop: Boolean = true,
    val muted: Boolean = true,
    val audioMix: AudioMix = AudioMix.auto,
    val endBehavior: EndBehavior = EndBehavior.freezeLastFrame,
    val poster: PosterSource? = null,
    val endPoster: PosterSource? = null,
    val startDelay: Double? = null,
    val startTime: Double? = null,
    val rate: Float? = null,
    val marks: List<Mark>? = null,
) {
    public val loops: Boolean get() = loop || endBehavior == EndBehavior.loop

    @Suppress("EnumEntryName")
    public enum class Type { localAsset, remoteAsset, none }

    public sealed interface Model {
        public data class LocalAsset(val name: String) : Model
        public data class RemoteAsset(val asset: Asset) : Model
        public data object None : Model
    }

    @Suppress("EnumEntryName")
    public enum class EndBehavior { freezeLastFrame, loop, hidePoster, showPoster }

    @Suppress("EnumEntryName")
    public enum class AudioMix { auto, mix, duck, interrupt }

    public data class PosterSource(
        val kind: Kind,
        val name: String? = null,
        val id: String? = null,
        val url: String? = null,
        val time: Double? = null,
    ) {
        @Suppress("EnumEntryName")
        public enum class Kind { firstFrame, localAsset, remoteAsset, url, frameAtTime }

        public val remoteAsset: Asset?
            get() = if (kind == Kind.remoteAsset || kind == Kind.url) Asset(id, name, url) else null
    }

    public data class Mark(val id: String, val time: Double)
}

internal fun decodeVideoProperties(c: Cursor): VideoProperties {
    c.obj()
    // `type` is optional (as on web and for images): a `name`, `id` or `url` is an
    // asset the host resolves (data source by id/name, then the URL).
    val type = c.opt("type") { it.strictEnum<VideoProperties.Type>() } ?: when {
        c.hasNonNull("name") || c.hasNonNull("id") || c.hasNonNull("url") -> VideoProperties.Type.remoteAsset
        else -> VideoProperties.Type.none
    }
    val model = when (type) {
        VideoProperties.Type.localAsset -> VideoProperties.Model.LocalAsset(c.reqString("name"))
        VideoProperties.Type.remoteAsset -> VideoProperties.Model.RemoteAsset(decodeAsset(c))
        VideoProperties.Type.none -> VideoProperties.Model.None
    }
    return VideoProperties(
        type = type,
        model = model,
        autoplay = c.optBool("autoplay") ?: true,
        loop = c.optBool("loop") ?: true,
        muted = c.optBool("muted") ?: true,
        audioMix = c.optEnum<VideoProperties.AudioMix>("audioMix") ?: VideoProperties.AudioMix.auto,
        endBehavior = c.optEnum<VideoProperties.EndBehavior>("endBehavior") ?: VideoProperties.EndBehavior.freezeLastFrame,
        poster = c.opt("poster", ::decodePosterSource),
        endPoster = c.opt("endPoster", ::decodePosterSource),
        startDelay = c.optDouble("startDelay"),
        startTime = c.optDouble("startTime"),
        rate = c.optFloat("rate"),
        marks = c.opt("marks") { a -> a.list { m -> m.obj(); VideoProperties.Mark(m.reqString("id"), m.reqDouble("time")) } },
    )
}

private fun decodePosterSource(c: Cursor): VideoProperties.PosterSource {
    c.obj()
    return VideoProperties.PosterSource(
        // `type` is optional: a `name`/`id` is a host asset, a bare `url` is loaded,
        // a `time` is that frame, nothing else is the first frame.
        kind = c.opt("type") { it.strictEnum<VideoProperties.PosterSource.Kind>() } ?: when {
            c.hasNonNull("name") || c.hasNonNull("id") -> VideoProperties.PosterSource.Kind.remoteAsset
            c.hasNonNull("url") -> VideoProperties.PosterSource.Kind.url
            c.hasNonNull("time") -> VideoProperties.PosterSource.Kind.frameAtTime
            else -> VideoProperties.PosterSource.Kind.firstFrame
        },
        name = c.optString("name"),
        id = c.optString("id"),
        url = c.optString("url"),
        time = c.optDouble("time"),
    )
}
