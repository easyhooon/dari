package com.easyhooon.dari.inspector.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WebHostLabelTest {
    @Test
    fun `only a WebContent page gets a label`() {
        assertEquals("WebContent", webHostLabel("WEB_CONTENT"))
        assertNull(webHostLabel("WEB_VIEW"))
        assertNull(webHostLabel(null))
        assertNull(webHostLabel("SOMETHING_NEWER"))
    }
}
