package com.vabxsen.caden.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vabxsen.caden.data.files.FileKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecentFileDaoTest {

    private lateinit var database: CadenDatabase
    private lateinit var dao: RecentFileDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            CadenDatabase::class.java,
        ).build()
        dao = database.recentFiles()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun file(
        uri: String,
        openedAt: Long,
        type: FileKind = FileKind.PDF,
        name: String = "$uri.pdf",
        size: Long? = 100,
    ) = RecentFile(uri = uri, displayName = name, type = type, sizeBytes = size, lastOpenedAt = openedAt)

    @Test
    fun recents_newestFirstAndLimited() = runTest {
        (1..10).forEach { dao.upsert(file("f$it", openedAt = it.toLong())) }
        val recents = dao.recents(limit = 8).first()
        assertEquals(8, recents.size)
        assertEquals("f10", recents.first().uri)
        assertEquals("f3", recents.last().uri)
    }

    @Test
    fun recents_leaveOutFilesRemovedFromRecents() = runTest {
        dao.upsert(file("kept", 1))
        dao.upsert(file("hidden", 2).copy(starred = true))
        dao.hideFromRecents("hidden")
        assertEquals(listOf("kept"), dao.recents(8).first().map { it.uri })
        // Still starred.
        assertEquals(listOf("hidden"), dao.starred().first().map { it.uri })
    }

    @Test
    fun upsert_replacesTheSameUri() = runTest {
        dao.upsert(file("a", 1))
        dao.upsert(file("a", 5).copy(displayName = "renamed.pdf"))
        val all = dao.byTypes(listOf(FileKind.PDF)).first()
        assertEquals(1, all.size)
        assertEquals("renamed.pdf", all.single().displayName)
        assertEquals(5L, all.single().lastOpenedAt)
    }

    @Test
    fun byType_onlyThatType() = runTest {
        dao.upsert(file("pdf", 1))
        dao.upsert(file("doc", 2, type = FileKind.DOCX, name = "doc.docx"))
        dao.upsert(file("xls", 3, type = FileKind.XLSX, name = "xls.xlsx"))
        assertEquals(listOf("doc"), dao.byTypes(listOf(FileKind.DOCX)).first().map { it.uri })
    }

    @Test
    fun starred_onlyStarredNewestFirst() = runTest {
        dao.upsert(file("a", 1))
        dao.upsert(file("b", 2))
        dao.upsert(file("c", 3))
        dao.setStarred("a", true)
        dao.setStarred("c", true)
        assertEquals(listOf("c", "a"), dao.starred().first().map { it.uri })
        dao.setStarred("c", false)
        assertEquals(listOf("a"), dao.starred().first().map { it.uri })
    }

    @Test
    fun findByUri_matchesTheUriOrTheSourceOfACopy() = runTest {
        dao.upsert(file("content://inbox/1", 1).copy(isInboxCopy = true, sourceUri = "content://whatsapp/9"))
        assertEquals("content://inbox/1", dao.findByUri("content://inbox/1")?.uri)
        assertEquals("content://inbox/1", dao.findByUri("content://whatsapp/9")?.uri)
        assertNull(dao.findByUri("content://other"))
    }

    @Test
    fun findByNameAndSize_needsNameSizeAndType() = runTest {
        dao.upsert(file("a", 1, name = "report.pdf", size = 1234))
        assertEquals("a", dao.findByNameAndSize("report.pdf", 1234, FileKind.PDF)?.uri)
        assertNull(dao.findByNameAndSize("report.pdf", 999, FileKind.PDF))
        assertNull(dao.findByNameAndSize("report.pdf", 1234, FileKind.DOCX))
        assertNull(dao.findByNameAndSize("other.pdf", 1234, FileKind.PDF))
    }

    @Test
    fun updateProgress_savesPageAndZoom() = runTest {
        dao.upsert(file("a", 1).copy(pageCount = 82))
        dao.updateProgress("a", page = 33, zoom = null)
        val saved = dao.get("a")!!
        assertEquals(33, saved.lastPage)
        assertEquals(82, saved.pageCount)
        assertNull(saved.zoom)
    }

    @Test
    fun observe_followsChangesAndDeletion() = runTest {
        dao.upsert(file("a", 1))
        assertFalse(dao.observe("a").first()!!.starred)
        dao.setStarred("a", true)
        assertTrue(dao.observe("a").first()!!.starred)
        dao.delete("a")
        assertNull(dao.observe("a").first())
    }

    @Test
    fun inboxCopies_onlyCopies() = runTest {
        dao.upsert(file("persisted", 1))
        dao.upsert(file("copy", 2).copy(isInboxCopy = true))
        assertEquals(listOf("copy"), dao.inboxCopies().map { it.uri })
    }
}
