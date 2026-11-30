package dev.app8.engine.core.model

import kotlinx.serialization.json.JsonElement

@Suppress("EnumEntryName")
public enum class ActionTrigger {
    tap, longPress,
    onTextChange,
    onItemTap, onRefresh, onLoadMore, onSelectionChange,
    onAnnotationTap, onRegionChange, onUserLocationUpdate,
    onScrollThreshold,
    onVideoReady, onVideoStart, onVideoPause, onVideoComplete, onVideoLoop, onVideoStall, onVideoError, onTimeMark,
}

/**
 * One DSL action (iOS `DSL.Model.Action`). Expression strings (`"{{…}}"`) stay raw.
 * Free-form values (`params`, `value`, `updates`, `payload`) are kept as JSON.
 */
public data class Action(
    val type: Type,
    val target: String? = null,
    val function: String? = null,
    val destination: String? = null,
    val nextScreen: String? = null,
    val isFinal: Boolean? = null,
    val isBack: Boolean? = null,
    val toRoot: Boolean? = null,
    val params: Map<String, JsonElement>? = null,
    val presentation: PresentationStyle? = null,
    val detents: List<SheetDetent>? = null,
    val grabber: Boolean? = null,
    val transition: ScreenTransition? = null,
    val stateName: String? = null,
    val animated: Boolean? = null,
    val variableName: String? = null,
    val value: JsonElement? = null,
    val by: Double? = null,
    val matchBy: String? = null,
    val field: String? = null,
    /** updateVariable: with an object variable, set only this key (expression). */
    val key: String? = null,
    val updates: Map<String, JsonElement>? = null,
    val scope: VariableScope? = null,
    val tabIndex: Int? = null,
    val tabId: String? = null,
    val alertTitle: String? = null,
    val alertMessage: String? = null,
    val alertActions: List<AlertAction>? = null,
    val hapticStyle: HapticStyle? = null,
    val url: String? = null,
    val urlPresentation: URLPresentation? = null,
    val name: String? = null,
    val payload: Map<String, JsonElement>? = null,
    /** forEach: the array to walk (usually an expression). */
    val items: JsonElement? = null,
    /** forEach: the element's name in the nested actions (JSON `as`, default `item`). */
    val itemName: String? = null,
    /**
     * forEach: the index's name (a string). insertArrayItem / removeArrayItem: the position
     * (a number or an expression). Kept raw because the key means different things per type.
     */
    val index: JsonElement? = null,
    /** forEach / with: the nested actions. */
    val actions: List<Action>? = null,
    /** with: names bound for [actions], evaluated once. */
    val values: Map<String, JsonElement>? = null,
    /** if: the condition (usually an expression), evaluated once when the action runs. */
    val condition: JsonElement? = null,
    /** if: actions run when [condition] holds (JSON `then`). */
    val thenActions: List<Action>? = null,
    /** if: actions run when [condition] does not hold (JSON `else`, optional). */
    val elseActions: List<Action>? = null,
    /** The JSON `type` when this engine does not know it ([type] is [Type.unknown]). */
    val unknownType: String? = null,
    /** upsertArrayItem: `start` or `end` (default) for a new element. */
    val position: String? = null,
    /** request: `GET` (default), `POST`, `PUT`, `PATCH` or `DELETE`. */
    val method: String? = null,
    /** request: header values (expressions allowed). */
    val headers: Map<String, JsonElement>? = null,
    /** request: JSON body (expressions allowed), sent as `application/json`. */
    val body: JsonElement? = null,
    /** request: a variable that receives the `response` object. */
    val resultVariable: String? = null,
    /** request: runs on a 2xx response, with `response` in scope. */
    val onSuccess: List<Action>? = null,
    /** request: runs on any other status or a network failure (status 0), with `response` in scope. */
    val onError: List<Action>? = null,
    /** reloadDatasource: the datasource to refetch (e.g. `datasources/items`). */
    val source: String? = null,
    /** incrementVariable / incrementArrayItem: `by` given as an expression (evaluated when the action runs). */
    val byExpression: String? = null,
    /** requestNotificationPermission: runs once notifications are allowed (now or earlier). */
    val onGranted: List<Action>? = null,
    /** requestNotificationPermission: runs once the user declines (now or earlier). */
    val onDenied: List<Action>? = null,
    /** capturePhoto (photos.md): `back` (default) or `front`. `source` is camera | library | cameraOrLibrary. */
    val camera: String? = null,
    /** capturePhoto: width ÷ height center crop (number or expression). */
    val aspectRatio: JsonElement? = null,
    /** capturePhoto: longest side in pixels (default 1600, clamped 256…4096). */
    val maxDimension: JsonElement? = null,
    /** capturePhoto: JPEG quality (default 0.8, clamped 0.1…1). */
    val quality: JsonElement? = null,
    /** capturePhoto: chooser texts `camera`, `library`, `cancel` (expressions). */
    val labels: Map<String, JsonElement>? = null,
    /** capturePhoto: runs when the user closes the camera, the library or the chooser. */
    val onCancel: List<Action>? = null,
    /** deletePhoto: the `photo://` reference (expression). */
    val ref: String? = null,
    /** capturePhoto (0.7.21): `hands`, `faces` or `salient`; where it is comes back as `photo.focusX/Y`. */
    val subject: String? = null,
) {
    @Suppress("EnumEntryName")
    public enum class Type {
        navigation, dismiss, executeFunction, complete, completeFlow, setState, selectTab,
        updateVariable, incrementVariable, toggleArrayValue, appendToArray, incrementArrayItem,
        insertArrayItem, upsertArrayItem, removeArrayItem,
        updateMultipleVariables, resetVariables,
        forEach, with, `if`, request, reloadDatasource,
        focus, focusNext, focusPrevious, dismissKeyboard,
        showAlert, haptic, openURL, emit,
        requestNotificationPermission,
        /** Photos (photos.md): camera / library into a stored `photo://` reference; delete one. */
        capturePhoto, deletePhoto,
        /** A type this engine does not know (a newer DSL): runs nothing; the list and screen go on. */
        unknown,
    }

    @Suppress("EnumEntryName")
    public enum class HapticStyle { light, medium, heavy, success, warning, error, selection }

    @Suppress("EnumEntryName")
    public enum class URLPresentation { external, sheet, fullScreen }

    @Suppress("EnumEntryName")
    public enum class PresentationStyle { push, sheet, fullScreen, formSheet, pageSheet, crossDissolve }

    @Suppress("EnumEntryName")
    public enum class VariableScope { component, screen, app, all }

    public data class AlertAction(val title: String, val style: AlertActionStyle? = null, val action: Action? = null)

    @Suppress("EnumEntryName")
    public enum class AlertActionStyle { default, cancel, destructive }

    /** Native sheet resting height: `"medium"`, `"large"`, a number (points) or `"NN%"`. Never fails to decode. */
    public sealed interface SheetDetent {
        public data object Medium : SheetDetent
        public data object Large : SheetDetent
        public data class Fixed(val points: Double) : SheetDetent
        public data class Fraction(val fraction: Double) : SheetDetent
    }
}

internal fun decodeAction(c: Cursor): Action {
    c.obj()
    val rawType = c.req("type") { it.string() }
    val type = Action.Type.entries.firstOrNull { it.name == rawType && it != Action.Type.unknown }
    if (type == null) {
        c.options.errorCollector?.record("Action", "${c.path}.type", DslDecodingException("${c.path}.type", "unknown action type '$rawType': skipped"))
    }
    return Action(
        type = type ?: Action.Type.unknown,
        unknownType = if (type == null) rawType else null,
        target = c.optString("target"),
        function = c.optString("function"),
        destination = c.optString("destination"),
        nextScreen = c.optString("nextScreen"),
        isFinal = c.optBool("isFinal"),
        isBack = c.optBool("isBack"),
        toRoot = c.optBool("toRoot"),
        params = c.opt("params", ::decodeAnyMap),
        presentation = c.optEnum<Action.PresentationStyle>("presentation"),
        detents = c.opt("detents") { a -> a.list(::decodeSheetDetent) },
        grabber = c.optBool("grabber"),
        transition = c.opt("transition", ::decodeScreenTransition),
        stateName = c.optString("stateName"),
        animated = c.optBool("animated"),
        // `variable` is accepted as a short form of `variableName`.
        variableName = c.optString("variableName") ?: c.optString("variable"),
        value = c.opt("value") { it.element },
        by = c.opt("by") { it.doubleOrNull() },
        byExpression = c.opt("by") { it.stringOrNull() },
        matchBy = c.optString("matchBy"),
        field = c.optString("field"),
        key = c.attempt { it.optString("key") },
        updates = c.opt("updates", ::decodeAnyMap),
        scope = c.optEnum<Action.VariableScope>("scope"),
        tabIndex = c.optInt("tabIndex"),
        tabId = c.optString("tabId"),
        alertTitle = c.optString("alertTitle"),
        alertMessage = c.optString("alertMessage"),
        alertActions = c.opt("alertActions") { a -> a.list(::decodeAlertAction) },
        hapticStyle = c.optEnum<Action.HapticStyle>("hapticStyle"),
        url = c.optString("url"),
        urlPresentation = c.optEnum<Action.URLPresentation>("urlPresentation"),
        name = c.optString("name"),
        payload = c.opt("payload", ::decodeAnyMap),
        items = c.opt("items") { it.element },
        itemName = c.optString("as"),
        index = c.opt("index") { it.element },
        actions = c.opt("actions", ::decodeActionList),
        values = c.opt("values", ::decodeAnyMap),
        condition = c.opt("condition") { it.element },
        thenActions = c.opt("then", ::decodeActionList),
        elseActions = c.opt("else", ::decodeActionList),
        position = c.optString("position"),
        method = c.optString("method"),
        headers = c.opt("headers", ::decodeAnyMap),
        body = c.opt("body") { it.element },
        resultVariable = c.optString("resultVariable"),
        onSuccess = c.opt("onSuccess", ::decodeActionList),
        onError = c.opt("onError", ::decodeActionList),
        source = c.optString("source"),
        onGranted = c.opt("onGranted", ::decodeActionList),
        onDenied = c.opt("onDenied", ::decodeActionList),
        camera = c.optString("camera"),
        aspectRatio = c.opt("aspectRatio") { it.element },
        maxDimension = c.opt("maxDimension") { it.element },
        quality = c.opt("quality") { it.element },
        labels = c.opt("labels", ::decodeAnyMap),
        onCancel = c.opt("onCancel", ::decodeActionList),
        ref = c.optString("ref"),
        // New in 0.7.21: a mistyped value is ignored (no subject), never an error.
        subject = c.attempt { it.optString("subject") },
    )
}

/** `[String: AnyCodableValue]`: any JSON values, object required. */
internal fun decodeAnyMap(c: Cursor): Map<String, JsonElement> = LinkedHashMap(c.obj())

private fun decodeAlertAction(c: Cursor): Action.AlertAction {
    c.obj()
    return Action.AlertAction(
        title = c.reqString("title"),
        style = c.optEnum<Action.AlertActionStyle>("style"),
        action = c.opt("action", ::decodeAction),
    )
}

internal fun decodeSheetDetent(c: Cursor): Action.SheetDetent {
    c.doubleOrNull()?.let { return Action.SheetDetent.Fixed(it) }
    val s = (c.stringOrNull() ?: "large").trim(' ')
    return when (s.lowercase()) {
        "medium" -> Action.SheetDetent.Medium
        "large" -> Action.SheetDetent.Large
        else -> {
            val pct = if (s.endsWith("%")) s.dropLast(1).toDoubleOrNull() else null
            when {
                pct != null -> Action.SheetDetent.Fraction(pct / 100)
                s.toDoubleOrNull() != null -> Action.SheetDetent.Fixed(s.toDouble())
                else -> Action.SheetDetent.Large
            }
        }
    }
}

/** A single action or an array of actions under one trigger key. Every action must decode. */
internal fun decodeActionList(c: Cursor): List<Action> {
    // An array is a list; decoding it as a single action only reported "expected an object,
    // found array" at the list's path instead of the element that failed.
    if (c.element is kotlinx.serialization.json.JsonArray) return c.list(::decodeAction)
    return listOf(decodeAction(c))
}

/** Author-declared analytics binding: `"event_name"` or `{ "name": …, "properties": {…} }`. */
public data class AnalyticsBinding(val name: String, val properties: Map<String, JsonElement>? = null)

internal fun decodeAnalyticsBinding(c: Cursor): AnalyticsBinding {
    c.stringOrNull()?.let { return AnalyticsBinding(it) }
    c.obj()
    return AnalyticsBinding(name = c.reqString("name"), properties = c.opt("properties", ::decodeAnyMap))
}

/** `content.actions`: `[String: ActionList]`, unknown triggers dropped, empty → `null`. */
internal fun Cursor.decodeActionsField(key: String = "actions"): Map<ActionTrigger, List<Action>>? =
    opt(key) { m -> m.map(::decodeActionList) }?.keyedByEnum<ActionTrigger, List<Action>>()

internal fun Cursor.decodeAnalyticsField(key: String = "analytics"): Map<ActionTrigger, AnalyticsBinding>? =
    opt(key) { m -> m.map(::decodeAnalyticsBinding) }?.keyedByEnum<ActionTrigger, AnalyticsBinding>()

/** Event trigger in a component's `onEvent` array. */
public data class EventTrigger(
    val event: EventType,
    val delay: Double? = null,
    val interval: Double? = null,
    val repeats: Boolean? = null,
    val action: Action,
) {
    @Suppress("EnumEntryName")
    public enum class EventType { timer, appear, disappear }
}

internal fun decodeEventTrigger(c: Cursor): EventTrigger {
    c.obj()
    return EventTrigger(
        event = c.req("event") { it.strictEnum<EventTrigger.EventType>() },
        delay = c.optDouble("delay"),
        interval = c.optDouble("interval"),
        repeats = c.optBool("repeats"),
        action = c.req("action", ::decodeAction),
    )
}

/** Universal interaction overrides (`content.interaction`). Each field is a literal or `{{expression}}` string. */
public data class Interaction(
    val enabled: String? = null,
    val clipsToBounds: String? = null,
    val zIndex: String? = null,
) {
    public val hasBindings: Boolean get() = enabled != null || clipsToBounds != null || zIndex != null
}

internal fun decodeInteraction(c: Cursor): Interaction {
    c.obj()
    return Interaction(c.optString("enabled"), c.optString("clipsToBounds"), c.optString("zIndex"))
}

/** Universal accessibility metadata (`content.accessibility`). */
public data class Accessibility(
    val label: String? = null,
    val hint: String? = null,
    val value: String? = null,
    val traits: List<Trait>? = null,
    val isElement: String? = null,
    val hidden: String? = null,
) {
    public val hasBindings: Boolean
        get() = label != null || hint != null || value != null || traits != null || isElement != null || hidden != null

    public enum class Trait(public val raw: String) {
        BUTTON("button"), LINK("link"), HEADER("header"), IMAGE("image"), SELECTED("selected"),
        NOT_ENABLED("disabled"), ADJUSTABLE("adjustable"), SEARCH("searchField"), STATIC_TEXT("staticText"),
        SUMMARY_ELEMENT("summaryElement"), UPDATES_FREQUENTLY("updatesFrequently"),
        STARTS_MEDIA_SESSION("startsMediaSession"), ALLOWS_DIRECT_INTERACTION("allowsDirectInteraction"),
        /** An item of a custom tab bar (`barStyle.component`): a button with the tab role (Role.Tab). */
        TAB("tab"),
    }
}

internal fun decodeAccessibility(c: Cursor): Accessibility {
    c.obj()
    return Accessibility(
        label = c.optString("label"),
        hint = c.optString("hint"),
        value = c.optString("value"),
        // Unknown trait names are ignored (a newer DSL may add traits); they never fail the component.
        traits = c.opt("traits") { a -> a.list { t -> t.stringOrNull()?.let { raw -> Accessibility.Trait.entries.firstOrNull { it.raw == raw } } }.filterNotNull() },
        isElement = c.optScalar("isElement"),
        hidden = c.optScalar("hidden"),
    )
}

/** Continuous interaction → variable bindings (`content.gestures`). Values are bare variable names. */
public data class Gestures(val pan: Pan? = null) {
    public data class Pan(
        val translationX: String? = null,
        val translationY: String? = null,
        val velocityX: String? = null,
        val velocityY: String? = null,
        val locationX: String? = null,
        val locationY: String? = null,
    ) {
        public val hasBindings: Boolean
            get() = translationX != null || translationY != null || velocityX != null ||
                velocityY != null || locationX != null || locationY != null
    }
}

internal fun decodeGestures(c: Cursor): Gestures {
    c.obj()
    return Gestures(
        pan = c.opt("pan") { p ->
            p.obj()
            Gestures.Pan(
                p.optString("translationX"), p.optString("translationY"),
                p.optString("velocityX"), p.optString("velocityY"),
                p.optString("locationX"), p.optString("locationY"),
            )
        },
    )
}

/** A remote or bundled asset reference. */
public data class Asset(val id: String? = null, val name: String? = null, val url: String? = null)

internal fun decodeAsset(c: Cursor): Asset {
    c.obj()
    return Asset(c.optString("id"), c.optString("name"), c.optString("url"))
}

/**
 * Variable definitions are ported separately; here each entry is kept as raw JSON but validated
 * the way iOS `VariableDefinition` decoding would reject it (object with a known `type`), so a
 * component with a broken variable still fails like on iOS.
 * TODO: decode as `dev.app8.engine.core.vars.VariableDefinition` once that package lands.
 */
internal fun decodeVariables(c: Cursor): Map<String, JsonElement> = c.map { v ->
    v.obj()
    v.req("type") { t -> t.string().takeIf { it in VARIABLE_TYPES } ?: t.fail("unknown variable type") }
    v.element
}

private val VARIABLE_TYPES = setOf("boolean", "string", "number", "array", "object")
