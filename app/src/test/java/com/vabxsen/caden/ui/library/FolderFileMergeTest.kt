package com.vabxsen.caden.ui.library

import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.library.FolderFile
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderFileMergeTest {

    private fun known(uri: String, name: String, size: Long?) = LibraryFileUi(
        uri = uri, name = name, kind = FileKind.PDF, sizeBytes = size, lastOpenedAt = 1L,
        progressPage = null, pageCount = null, starred = false, inRecents = true,
    )

    private fun folder(uri: String, name: String, size: Long?) =
        FolderFile(uri, name, FileKind.PDF, size, lastModified = null, folderName = "p4")

    @Test
    fun sameUriIsHidden() {
        val files = listOf(folder("tree/a", "a.pdf", 10), folder("tree/b", "b.pdf", 20))
        assertEquals(listOf("tree/b"), files.notIn(listOf(known("tree/a", "a.pdf", 10))).map { it.uri })
    }

    @Test
    fun sameNameAndSizeFromAnotherAddressIsHidden() {
        // Opened earlier through the picker, so its library address is a media URI, not the folder's.
        val files = listOf(folder("tree/locked", "Locked.pdf", 1600))
        assertEquals(emptyList<FolderFile>(), files.notIn(listOf(known("media/60", "locked.pdf", 1600))))
    }

    @Test
    fun sameNameDifferentSizeIsKept() {
        val files = listOf(folder("tree/locked", "locked.pdf", 1700))
        assertEquals(1, files.notIn(listOf(known("media/60", "locked.pdf", 1600))).size)
    }

    @Test
    fun aPhoneFileAlsoInAFolderShowsOnceFromTheFolder() {
        val inFolder = folder("tree/work/a", "a.pdf", 10)
        val onPhone = listOf(folder("media/1", "A.pdf", 10), folder("media/2", "b.pdf", 20))
        assertEquals(listOf("tree/work/a", "media/2"), foundFiles(listOf(inFolder), onPhone).map { it.uri })
    }

    @Test
    fun withoutFoldersEveryPhoneFileShows() {
        val onPhone = listOf(folder("media/1", "a.pdf", 10), folder("media/2", "b.pdf", 20))
        assertEquals(onPhone, foundFiles(emptyList(), onPhone))
    }

    @Test
    fun unknownSizeOnlyMatchesByUri() {
        val files = listOf(folder("tree/x", "x.pdf", null))
        assertEquals(1, files.notIn(listOf(known("media/1", "x.pdf", null))).size)
    }
}
