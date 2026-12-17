package com.vabxsen.caden.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerPrintTest {

    @Test
    fun textPage_escapesMarkupAndKeepsTheText() {
        val page = ViewerPrint.textPage("a < b && c > d\n<script>alert(1)</script>", monospace = true)
        assertTrue(page.contains("<pre>a &lt; b &amp;&amp; c &gt; d\n&lt;script&gt;alert(1)&lt;/script&gt;</pre>"))
        assertFalse(page.contains("<script>"))
        assertTrue(page.contains("font-family:monospace"))
        // Nothing may load: the page allows only its own inline style.
        assertTrue(page.contains("default-src 'none'"))
    }

    @Test
    fun textPage_usesTheNormalFontUnlessMonospace() {
        assertTrue(ViewerPrint.textPage("x", monospace = false).contains("font-family:sans-serif"))
    }

    @Test
    fun jobName_dropsOnlyTheLastExtension() {
        assertEquals("sales-2026", ViewerPrint.jobName("sales-2026.xlsx"))
        assertEquals("notes.backup", ViewerPrint.jobName("notes.backup.txt"))
        assertEquals("README", ViewerPrint.jobName("README"))
        // A name that is only an extension stays whole.
        assertEquals(".profile", ViewerPrint.jobName(".profile"))
    }
}
