package com.vabxsen.caden.viewer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerIntentsTest {

    @Test
    fun likelyWebView_followsTheKindCadenGaveTheFile() {
        assertTrue(ViewerIntents.likelyWebView("DOCX", null))
        assertTrue(ViewerIntents.likelyWebView("XLSX", null))
        assertTrue(ViewerIntents.likelyWebView("XLS", null))
        assertTrue(ViewerIntents.likelyWebView("CSV", null))
        assertTrue(ViewerIntents.likelyWebView("PPTX", null))
        assertTrue(ViewerIntents.likelyWebView("EPUB", null))
        assertFalse(ViewerIntents.likelyWebView("PDF", null))
        assertFalse(ViewerIntents.likelyWebView("TXT", null))
        assertFalse(ViewerIntents.likelyWebView("DOC", null))
    }

    @Test
    fun likelyWebView_otherwiseGoesByTheSendersType() {
        val word = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        assertTrue(ViewerIntents.likelyWebView(null, word))
        assertTrue(ViewerIntents.likelyWebView(null, "application/epub+zip"))
        assertTrue(ViewerIntents.likelyWebView(null, "Text/CSV; charset=utf-8"))
        assertFalse(ViewerIntents.likelyWebView(null, "application/pdf"))
        assertFalse(ViewerIntents.likelyWebView(null, "text/plain"))
        // Types that say nothing about the file: the viewer waits to see what it is.
        assertFalse(ViewerIntents.likelyWebView(null, "application/octet-stream"))
        assertFalse(ViewerIntents.likelyWebView(null, "*/*"))
        assertFalse(ViewerIntents.likelyWebView(null, null))
    }

    @Test
    fun likelyWebView_trustsTheKindOverTheType() {
        assertFalse(ViewerIntents.likelyWebView("PDF", "application/epub+zip"))
        // An unknown kind name (an older or newer Caden) falls back to the type.
        assertTrue(ViewerIntents.likelyWebView("SOMETHING", "application/epub+zip"))
    }
}
