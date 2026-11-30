package dev.app8.engine.core.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * `content.contextMenu` (app8-dsl `docs/context-menu.md`): a long-press preview and a list of
 * actions on a `view`, `stackView`, `image` or `button`. String fields may be expressions,
 * evaluated in the owning component's scope when the menu opens.
 */
public data class ContextMenu(
    val preview: Preview? = null,
    val items: List<Item> = emptyList(),
    val onPreviewTap: List<Action>? = null,
    /** Boolean or expression; default `true`. */
    val isEnabled: String? = null,
) {
    public data class Preview(
        val component: Component,
        val width: Double? = null,
        val height: Double? = null,
        /** Platter corner radius in points (0.7.11); null: the platform's. Never negative. */
        val cornerRadius: Double? = null,
    )

    public data class Item(
        val id: String,
        val title: String,
        val subtitle: String? = null,
        val icon: String? = null,
        val destructive: Boolean = false,
        val isEnabled: String? = null,
        val hidden: String? = null,
        val actions: List<Action> = emptyList(),
    )
}

/** Bool-or-expression field as the string the property resolver takes. */
private fun Cursor.optBoolOrExpression(key: String): String? =
    opt(key) { v -> v.stringOrNull() ?: v.bool().toString() }

internal fun decodeContextMenu(c: Cursor): ContextMenu {
    c.obj()
    return ContextMenu(
        preview = c.opt("preview") { p ->
            p.obj()
            p.opt("component") { cc ->
                // A `templateId` preview usually has no `id`: give it one so it decodes.
                val o = cc.obj()
                val node = if (o.containsKey("id")) o else JsonObject(o + ("id" to JsonPrimitive("contextMenuPreview")))
                try {
                    decodeComponent(cc.with(node))
                } catch (e: PlatformExcludedException) {
                    null
                }
            }?.let { comp ->
                // Lenient: a non-number or negative `cornerRadius` keeps the platform corners.
                val corner = p.attempt { it.optDouble("cornerRadius") }?.takeIf { it.isFinite() && it >= 0.0 }
                ContextMenu.Preview(comp, p.optDouble("width"), p.optDouble("height"), corner)
            }
        },
        items = c.safeOptionalList("items", "ContextMenu.Item") { i ->
            i.obj()
            ContextMenu.Item(
                id = i.reqString("id"),
                title = i.reqString("title"),
                subtitle = i.optString("subtitle"),
                icon = i.optString("icon"),
                destructive = i.optBool("destructive") ?: false,
                isEnabled = i.optBoolOrExpression("isEnabled"),
                hidden = i.optBoolOrExpression("hidden"),
                actions = i.opt("actions", ::decodeActionList) ?: emptyList(),
            )
        } ?: emptyList(),
        onPreviewTap = c.opt("onPreviewTap", ::decodeActionList),
        isEnabled = c.optBoolOrExpression("isEnabled"),
    )
}

/**
 * `content.menu` (app8-dsl `docs/menu.md`, 0.7.21): a tap opens a menu anchored to the
 * component (`button`, `view`, `stackView`, `image`) instead of running its `tap` actions.
 * Items have the context menu's fields; strings may be expressions, evaluated in the
 * component's scope each time the menu opens.
 */
public data class TapMenu(
    /** A small header above the items (string or expression). */
    val title: String? = null,
    val items: List<ContextMenu.Item> = emptyList(),
    /** Boolean or expression; default `true`. `false`: a tap runs the `tap` actions. */
    val isEnabled: String? = null,
)

/**
 * Lenient: `items` is required (a menu without it is ignored, the tap runs as before); a bad
 * item is dropped; an item without `id` gets its index; a mistyped flag is unset.
 */
internal fun decodeTapMenu(c: Cursor): TapMenu {
    c.obj()
    if (!c.has("items")) c.fail("missing key 'items'")
    val raw = c.obj()["items"] as? kotlinx.serialization.json.JsonArray ?: c.fail("expected an array of items")
    val items = raw.mapIndexedNotNull { index, element ->
        val i = c.with(element, c.indexPath(index))
        try {
            i.obj()
            ContextMenu.Item(
                id = i.attempt { it.optScalar("id") } ?: index.toString(),
                title = i.reqString("title"),
                subtitle = i.attempt { it.optString("subtitle") },
                icon = i.attempt { it.optString("icon") },
                destructive = i.attempt { it.optBool("destructive") } ?: false,
                isEnabled = i.attempt { it.optBoolOrExpression("isEnabled") },
                hidden = i.attempt { it.optBoolOrExpression("hidden") },
                actions = i.attempt { it.opt("actions", ::decodeActionList) } ?: emptyList(),
            )
        } catch (e: Exception) {
            i.record("TapMenu.Item", e)
            null
        }
    }
    return TapMenu(
        title = c.attempt { it.optString("title") },
        items = items,
        isEnabled = c.attempt { it.optBoolOrExpression("isEnabled") },
    )
}
