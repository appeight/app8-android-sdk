package dev.app8.engine.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Port of iOS DSLTextTests.swift: chrome text fields take `{"$i18n": "key"}` like a label's text. */
class ChromeTextTest {

    @Test
    fun tabLabelDecodesPlainAndKey() {
        val plain = DslDecoder().decode("""{"id":"a","label":"Home","icon":"house","screen":"s"}""", ::decodeTab)
        assertEquals("Home", plain.label)
        val keyed = DslDecoder().decode("""{"id":"a","label":{"${'$'}i18n":"tab.home"},"icon":"house","screen":"s"}""", ::decodeTab)
        assertEquals("{{i18n('tab.home')}}", keyed.label)
    }

    @Test
    fun navigationBarTextFieldsDecodeKeys() {
        val json = """{"title":{"${'$'}i18n":"nav.title"},"backLabel":{"${'$'}i18n":"nav.back"},"rightAction":{"label":{"${'$'}i18n":"nav.save"},"action":{"type":"dismiss"}},"search":{"placeholder":{"${'$'}i18n":"nav.search"}}}"""
        val nav = DslDecoder().decode(json, ::decodeNavigationBar)
        assertEquals("{{i18n('nav.title')}}", nav.title)
        assertEquals("{{i18n('nav.back')}}", nav.backLabel)
        assertEquals("{{i18n('nav.save')}}", nav.rightAction?.label)
        assertEquals("{{i18n('nav.search')}}", nav.search?.placeholder)
    }

    @Test
    fun absentOptionalFieldsStayNull() {
        val nav = DslDecoder().decode("""{"title":"Plain"}""", ::decodeNavigationBar)
        assertEquals("Plain", nav.title)
        assertNull(nav.backLabel)
    }

    @Test
    fun keyWithQuoteShowsAsItself() {
        assertEquals("it's", chromeKeyTemplate("it's"))
    }
}
