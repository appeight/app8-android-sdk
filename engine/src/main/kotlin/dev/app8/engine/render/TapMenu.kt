package dev.app8.engine.render

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.app8.engine.actions.ActionDispatcher
import dev.app8.engine.core.model.Action
import dev.app8.engine.core.model.ComponentContent
import dev.app8.engine.core.model.ComponentType
import dev.app8.engine.core.model.EntityContent
import dev.app8.engine.core.model.TapMenu
import dev.app8.engine.icons.MaterialSymbols

/** One row of an open tap menu, evaluated when the menu opened. */
@Immutable
internal data class TapMenuEntry(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    /** SF Symbol name (drawn with its Material equivalent). */
    val icon: String? = null,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val run: () -> Unit = {},
)

/** What an open tap menu shows, and what closing it without a choice runs. */
@Immutable
internal class TapMenuContent(val title: String?, val entries: List<TapMenuEntry>, val onDismiss: () -> Unit = {})

/**
 * The tap menu of one component (`content.menu`, or the anchored `capturePhoto` chooser).
 * [ChildrenLayout] draws it inside the component, so the [DropdownMenu] is anchored to it.
 */
@Stable
internal class TapMenuHost(val key: String) {
    /** The open menu, or null. */
    var shown: TapMenuContent? by mutableStateOf(null)
        private set

    /** The last menu opened: still drawn while the closing animation runs. */
    var last: TapMenuContent? by mutableStateOf(null)
        private set

    fun open(content: TapMenuContent) {
        last = content
        shown = content
    }

    /** Closes the menu, then runs the item's actions (menu.md: they run after it closes). */
    fun choose(entry: TapMenuEntry) {
        if (!entry.enabled) return
        shown = null
        entry.run()
    }

    /** A tap outside, the back gesture or Escape: closes without a choice. */
    fun dismiss() {
        val content = shown ?: return
        shown = null
        content.onDismiss()
    }
}

/** The tap menu host of the component being rendered (set by [NodeView] for menu-capable types). */
internal val LocalTapMenuHost = staticCompositionLocalOf<TapMenuHost?> { null }

/** Layout id of the menu anchor [ChildrenLayout] places over the whole component. */
internal const val TAP_MENU_ANCHOR: String = "\u0000tapMenu"

/** `content.menu` and the anchored photo chooser (app8-dsl `docs/menu.md`, `docs/photos.md#the-chooser`). */
internal object TapMenus {
    /** Component types that take a `menu`. */
    val TYPES: Set<ComponentType.Key> = setOf(
        ComponentType.Key.view, ComponentType.Key.stackView, ComponentType.Key.image, ComponentType.Key.button,
    )

    const val CAMERA_ICON: String = "camera"
    const val LIBRARY_ICON: String = "photo.on.rectangle"

    /** The node's enabled `menu`, or null (no menu, an unsupported type, `isEnabled` false). */
    fun active(node: RenderNode, content: EntityContent): TapMenu? {
        val menu = (content as? ComponentContent<*, *>)?.menu ?: return null
        if (node.typeKey !in TYPES) {
            if (node.runtime.warnedNames.add("menu.unsupported:${node.key}")) {
                node.runtime.diagnostics.warn("menu.unsupported", "menu on '${node.id}' (${node.type}) is ignored")
            }
            return null
        }
        return menu.takeIf { node.bool(it.isEnabled) ?: true }
    }

    /**
     * The menu's rows, evaluated now in [node]'s scope (titles, `hidden`, `isEnabled`); null
     * when every item is hidden (the tap then does nothing). Choosing a row runs its actions
     * in the component's scope.
     */
    fun content(node: RenderNode, menu: TapMenu, dispatcher: ActionDispatcher): TapMenuContent? {
        val ctx = node.scope.untracked
        val entries = menu.items.mapNotNull { item ->
            if (node.bool(item.hidden, ctx) == true) return@mapNotNull null
            TapMenuEntry(
                id = item.id,
                title = node.string(item.title, ctx).orEmpty(),
                subtitle = item.subtitle?.let { node.string(it, ctx) }?.takeIf { it.isNotEmpty() },
                icon = item.icon?.let { node.string(it, ctx) }?.takeIf { it.isNotEmpty() },
                destructive = item.destructive,
                enabled = node.bool(item.isEnabled, ctx) ?: true,
                run = { runMenuActions(dispatcher, node, item.actions) },
            )
        }
        if (entries.isEmpty()) return null
        return TapMenuContent(menu.title?.let { node.string(it, ctx) }?.takeIf { it.isNotEmpty() }, entries)
    }

    /**
     * The anchored chooser's capture: the index of the first top-level `capturePhoto` in a tap
     * list whose `source` is `cameraOrLibrary` or missing; null when there is none.
     */
    fun anchoredCapture(actions: List<Action>?): Int? =
        actions?.indexOfFirst { it.type == Action.Type.capturePhoto && (it.source == null || it.source == "cameraOrLibrary") }
            ?.takeIf { it >= 0 }

    /** [actions] with the capture at [index] set to [source] (`camera` or `library`). */
    fun withSource(actions: List<Action>, index: Int, source: String): List<Action> =
        actions.toMutableList().also { it[index] = it[index].copy(source = source) }

    /**
     * The anchored chooser: "Take Photo" and "Choose from Library" (the capture's `labels`,
     * evaluated now). Choosing runs the whole tap list with the capture set to that source;
     * closing without a choice runs the capture's `onCancel`.
     */
    fun chooser(node: RenderNode, dispatcher: ActionDispatcher, actions: List<Action>, index: Int): TapMenuContent {
        val capture = actions[index]
        val ctx = node.scope.untracked
        return TapMenuContent(
            title = null,
            entries = listOf(
                TapMenuEntry("camera", dispatcher.photoLabel(node, capture, "camera", "Take Photo", ctx), icon = CAMERA_ICON) {
                    dispatcher.run(node, withSource(actions, index, "camera"))
                },
                TapMenuEntry("library", dispatcher.photoLabel(node, capture, "library", "Choose from Library", ctx), icon = LIBRARY_ICON) {
                    dispatcher.run(node, withSource(actions, index, "library"))
                },
            ),
            onDismiss = { dispatcher.run(node, capture.onCancel.orEmpty()) },
        )
    }
}

/**
 * The open menu as a Material 3 [DropdownMenu] anchored to the component: a box over the
 * whole component (placed by [ChildrenLayout]) holds it, so it opens below the component when
 * it fits, above otherwise, aligned to its start edge. Rows have a leading Material icon;
 * destructive rows use the error color; `title` is a header row that cannot be chosen.
 */
@Composable
internal fun TapMenuAnchor(node: RenderNode, host: TapMenuHost) {
    val content = host.last ?: return
    val env = LocalRenderEnv.current
    val context = LocalContext.current
    Box(Modifier.layoutId(TAP_MENU_ANCHOR)) {
        DropdownMenu(expanded = host.shown != null, onDismissRequest = host::dismiss) {
            content.title?.let { title ->
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() },
                )
            }
            for (entry in content.entries) {
                val color = if (entry.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                val glyph = entry.icon?.let { MaterialSymbols.resolve(context, it, env.runtime.diagnostics, node.id) }
                DropdownMenuItem(
                    text = {
                        if (entry.subtitle == null) {
                            Text(entry.title)
                        } else {
                            Column {
                                Text(entry.title)
                                Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    onClick = { host.choose(entry) },
                    leadingIcon = glyph?.let { g -> { Text(g.text, fontFamily = MaterialSymbols.family(g.filled), fontSize = env.textSize(24f)) } },
                    enabled = entry.enabled,
                    colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = color),
                )
            }
        }
    }
}
