package dev.app8.engine.render

import dev.app8.engine.actions.ActionDispatcher
import dev.app8.engine.actions.AlertRequest
import dev.app8.engine.actions.HostEffects
import dev.app8.engine.actions.PhotoCaptureRequest
import dev.app8.engine.actions.PhotoPick
import dev.app8.engine.core.model.Action
import dev.app8.engine.core.model.ComponentContent
import dev.app8.engine.core.model.ActionTrigger
import dev.app8.engine.events.App8AnalyticsEvent
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `content.menu` and the anchored `capturePhoto` chooser (app8-dsl docs/menu.md, photos.md#the-chooser). */
class TapMenuTest {
    private class PhotoHost : HostEffects {
        val requests = mutableListOf<PhotoCaptureRequest>()
        override fun openUrl(url: String, presentation: Action.URLPresentation) = Unit
        override fun haptic(style: Action.HapticStyle) = Unit
        override fun alert(request: AlertRequest) = Unit
        override fun requestNotificationPermission(onResult: (Boolean) -> Unit) = onResult(false)
        override fun capturePhoto(request: PhotoCaptureRequest, onResult: (PhotoPick) -> Unit) { requests += request; onResult(PhotoPick.Cancel) }
    }

    private val app = """{"title":"T","navigation":{"startFlow":"f","flows":[{"id":"f","startScreen":"s"}]}}"""
    private val screen = """{"type":"screen","id":"s","content":{
      "variables":{"last":{"type":"string","initialValue":"none"},"photo":{"type":"string","initialValue":null},
        "n":{"type":"number","initialValue":3},"locked":{"type":"boolean","initialValue":true},"menuOn":{"type":"boolean","initialValue":true}},
      "children":[
        {"type":"button","id":"opts","content":{"properties":{"text":"Options"},
          "actions":{"tap":{"type":"updateVariable","variableName":"last","value":"tap ran"}},
          "menu":{"title":"{{n}} choices","isEnabled":"{{menuOn}}","items":[
            {"id":"share","title":"Share {{n}}","icon":"square.and.arrow.up","actions":{"type":"updateVariable","variableName":"last","value":"share"}},
            {"title":"Duplicate","subtitle":"Makes a copy","isEnabled":"{{locked == false}}","actions":[]},
            {"id":"remove","title":"Remove","destructive":true,"hidden":"{{photo == null}}","actions":{"type":"updateVariable","variableName":"last","value":"remove"}}
          ]}}},
        {"type":"view","id":"allHidden","content":{"menu":{"items":[{"title":"X","hidden":true,"actions":[]}]}}},
        {"type":"label","id":"lbl","content":{"properties":{"text":"L"},"menu":{"items":[{"title":"X","actions":[]}]}}},
        {"type":"button","id":"add","content":{"properties":{"text":"Add"},"actions":{"tap":[
          {"type":"updateVariable","variableName":"last","value":"before"},
          {"type":"capturePhoto","labels":{"camera":"Shoot {{n}}"},"onCancel":{"type":"updateVariable","variableName":"last","value":"cancel"}},
          {"type":"capturePhoto","source":"library"}
        ]}}}
      ]}}"""

    private val rt = runtime(MemoryDataSource(app, mapOf("s" to screen)))
    private val session = session(rt)
    private val host = PhotoHost()
    private val dispatcher = ActionDispatcher(rt, RecordingNavigator(), host)
    private val analytics = mutableListOf<App8AnalyticsEvent>()

    init {
        rt.analyticsBus.observe { analytics += it }
    }

    private fun node(id: String) = session.root.find(id)!!
    private fun value(name: String) = session.scope.store.getValue(name)
    private fun menuOf(id: String) = assertNotNull((node(id).content as ComponentContent<*, *>).menu)

    @Test
    fun `items are evaluated when the menu opens, hidden ones left out`() {
        val content = assertNotNull(TapMenus.content(node("opts"), menuOf("opts"), dispatcher))
        assertEquals("3 choices", content.title)
        assertEquals(listOf("share", "1"), content.entries.map { it.id })
        assertEquals("Share 3", content.entries[0].title)
        assertEquals("square.and.arrow.up", content.entries[0].icon)
        assertEquals("Makes a copy", content.entries[1].subtitle)
        assertEquals(false, content.entries[1].enabled)

        // Opened again after a change: evaluated again.
        session.scope.store.setValue("photo", "photo://x")
        session.scope.store.setValue("n", 4)
        session.scope.store.setValue("locked", false)
        val again = assertNotNull(TapMenus.content(node("opts"), menuOf("opts"), dispatcher))
        assertEquals(listOf("share", "1", "remove"), again.entries.map { it.id })
        assertEquals("Share 4", again.entries[0].title)
        assertEquals(true, again.entries[1].enabled)
        assertTrue(again.entries[2].destructive)
    }

    @Test
    fun `choosing closes the menu, then runs the item's actions`() {
        val h = TapMenuHost(node("opts").key)
        val content = assertNotNull(TapMenus.content(node("opts"), menuOf("opts"), dispatcher))
        h.open(content)
        assertNotNull(h.shown)
        h.choose(content.entries[0])
        assertNull(h.shown)
        assertEquals("share", value("last"))
        // A disabled row does nothing; a dismiss runs nothing for a plain menu.
        h.open(content)
        h.choose(content.entries[1])
        assertNotNull(h.shown)
        h.dismiss()
        assertNull(h.shown)
        assertEquals("share", value("last"))
    }

    @Test
    fun `a menu that is off, unsupported or all hidden`() {
        assertNotNull(TapMenus.active(node("opts"), node("opts").content))
        session.scope.store.setValue("menuOn", false)
        assertNull(TapMenus.active(node("opts"), node("opts").content))
        assertNull(TapMenus.active(node("lbl"), node("lbl").content))
        assertNull(TapMenus.content(node("allHidden"), menuOf("allHidden"), dispatcher))
    }

    @Test
    fun `tap analytics fire without running the tap actions`() {
        dispatcher.dispatchTapAnalytics(node("opts"))
        assertEquals(listOf("app8.component.tapped"), analytics.map { it.name })
        assertEquals("none", value("last"))
    }

    @Test
    fun `the anchored chooser is decided from the top level of the tap list`() {
        fun capture(source: String?) = Action(Action.Type.capturePhoto, source = source)
        val update = Action(Action.Type.updateVariable)
        assertEquals(0, TapMenus.anchoredCapture(listOf(capture(null))))
        assertEquals(1, TapMenus.anchoredCapture(listOf(update, capture("cameraOrLibrary"), capture(null))))
        assertNull(TapMenus.anchoredCapture(listOf(capture("camera"), capture("library"))))
        assertNull(TapMenus.anchoredCapture(listOf(Action(Action.Type.`if`, thenActions = listOf(capture(null))))))
        assertNull(TapMenus.anchoredCapture(emptyList()))
        assertNull(TapMenus.anchoredCapture(null))
        assertEquals(1, TapMenus.anchoredCapture(node("add").content.actions?.get(ActionTrigger.tap)))
    }

    @Test
    fun `choosing in the chooser runs the whole tap list with that source`() {
        val actions = node("add").content.actions!![ActionTrigger.tap]!!
        val chooser = TapMenus.chooser(node("add"), dispatcher, actions, 1)
        assertEquals(listOf("Shoot 3", "Choose from Library"), chooser.entries.map { it.title })
        assertEquals(listOf(TapMenus.CAMERA_ICON, TapMenus.LIBRARY_ICON), chooser.entries.map { it.icon })
        assertEquals("none", value("last"))

        val h = TapMenuHost(node("add").key)
        h.open(chooser)
        h.choose(chooser.entries[0])
        // The capture answered Cancel: its onCancel ran after the action before it.
        assertEquals(listOf(PhotoCaptureRequest.Source.camera, PhotoCaptureRequest.Source.library), host.requests.map { it.source })
        assertEquals("cancel", value("last"))

        host.requests.clear()
        session.scope.store.setValue("last", "none")
        h.open(chooser)
        h.choose(chooser.entries[1])
        assertEquals(listOf(PhotoCaptureRequest.Source.library, PhotoCaptureRequest.Source.library), host.requests.map { it.source })
    }

    @Test
    fun `closing the chooser runs only the capture's onCancel`() {
        val actions = node("add").content.actions!![ActionTrigger.tap]!!
        val h = TapMenuHost(node("add").key)
        h.open(TapMenus.chooser(node("add"), dispatcher, actions, 1))
        h.dismiss()
        assertEquals("cancel", value("last"))
        assertTrue(host.requests.isEmpty())
    }
}
