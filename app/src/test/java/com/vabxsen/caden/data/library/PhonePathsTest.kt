package com.vabxsen.caden.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhonePathsTest {

    @Test
    fun oldFullPathsBecomeFolders() {
        assertEquals("Download/", PhonePaths.relativeFolder("/storage/emulated/0/Download/a.pdf"))
        assertEquals("Download/Work/", PhonePaths.relativeFolder("/storage/12AB-34CD/Download/Work/a.pdf"))
        assertEquals("", PhonePaths.relativeFolder("/storage/emulated/0/a.pdf"))
    }

    @Test
    fun folderNameIsTheLastPart() {
        assertEquals("Work", PhonePaths.folderName("Download/Work/"))
        assertEquals("Download", PhonePaths.folderName("Download/"))
        assertNull(PhonePaths.folderName("/"))
        assertNull(PhonePaths.folderName(""))
    }

    @Test
    fun hiddenAndPrivateFoldersAreLeftOut() {
        assertTrue(PhonePaths.isListed(""))
        assertTrue(PhonePaths.isListed("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/"))
        assertFalse(PhonePaths.isListed("Download/.cache/"))
        assertFalse(PhonePaths.isListed("Android/data/com.example/files/"))
        assertFalse(PhonePaths.isListed("Android/obb/com.example/"))
    }
}
