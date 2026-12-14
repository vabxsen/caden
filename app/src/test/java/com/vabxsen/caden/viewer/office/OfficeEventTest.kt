package com.vabxsen.caden.viewer.office

import com.vabxsen.caden.data.files.FileError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfficeEventTest {

    @Test
    fun loaded_word() {
        assertEquals(OfficeEvent.Loaded(12, emptyList(), 0), OfficeEvent.parse("""{"type":"loaded","pages":12}"""))
    }

    @Test
    fun loaded_sheets() {
        assertEquals(
            OfficeEvent.Loaded(null, listOf("Sales", "Costs"), 1),
            OfficeEvent.parse("""{"type":"loaded","sheets":["Sales","Costs"],"active":1}"""),
        )
    }

    @Test
    fun scroll_clampsFraction() {
        assertEquals(OfficeEvent.Scrolled(3, 2, 1f), OfficeEvent.parse("""{"type":"scroll","page":3,"top":2,"fraction":1.7}"""))
        assertEquals(OfficeEvent.Scrolled(3, 3, 0f), OfficeEvent.parse("""{"type":"scroll","page":3}"""))
        assertNull(OfficeEvent.parse("""{"type":"scroll"}"""))
    }

    @Test
    fun search_tapAndSheet() {
        assertEquals(OfficeEvent.SearchResult(4, 20, true), OfficeEvent.parse("""{"type":"search","current":4,"total":20,"capped":true}"""))
        assertEquals(OfficeEvent.Tapped, OfficeEvent.parse("""{"type":"tap"}"""))
        assertEquals(OfficeEvent.SheetShown(2), OfficeEvent.parse("""{"type":"sheet","index":2}"""))
    }

    @Test
    fun errors_mapToFileErrors() {
        assertEquals(OfficeEvent.Failed(FileError.PasswordProtected), OfficeEvent.parse("""{"type":"error","reason":"password"}"""))
        assertEquals(FileError.NotFound, OfficeEvent.errorFor("notfound"))
        assertEquals(FileError.PermissionLost, OfficeEvent.errorFor("permission"))
        assertEquals(FileError.Corrupt, OfficeEvent.errorFor("corrupt"))
        assertEquals(FileError.Unsupported, OfficeEvent.errorFor("unsupported"))
        assertEquals(FileError.TooLarge, OfficeEvent.errorFor("toolarge"))
        assertEquals(FileError.DisplayFailed, OfficeEvent.errorFor("something else"))
        assertEquals(FileError.DisplayFailed, OfficeEvent.errorFor(null))
    }

    @Test
    fun badMessages_areIgnored() {
        assertNull(OfficeEvent.parse("not json"))
        assertNull(OfficeEvent.parse("[1,2]"))
        assertNull(OfficeEvent.parse("""{"type":"unknown"}"""))
        assertNull(OfficeEvent.parse("""{"type":7}"""))
        assertNull(OfficeEvent.parse("""{"type":"sheet","index":"x"}"""))
    }
}
