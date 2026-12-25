package com.vabxsen.caden.data.library

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import android.util.Log
import androidx.compose.runtime.Immutable
import com.vabxsen.caden.data.ApplicationScope
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.files.StorageAccess
import com.vabxsen.caden.data.files.TypeDetector
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Every file on the phone that Caden can open, newest change first. Empty without [access]. [scanned] is false
 * until the first read is done.
 */
@Immutable
data class PhoneIndex(
    val access: Boolean,
    val files: List<FolderFile> = emptyList(),
    val scanned: Boolean = false,
)

/**
 * The files on the phone and its memory cards, for the type lists and Search, once the user allows access (see
 * [StorageAccess]). They come from Android's own index of files (`MediaStore`), so nothing is walked or opened:
 * thousands of files take one query. While a list is on screen it follows that index, so a file that was just
 * downloaded or deleted comes and goes by itself.
 */
@Singleton
class PhoneFileRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val appScope: CoroutineScope,
) {
    private val _index = MutableStateFlow(PhoneIndex(access = StorageAccess.isGranted(context)))

    /** Updated by [refresh]. */
    val index: StateFlow<PhoneIndex> = _index.asStateFlow()

    // Both guarded by this object's lock.
    private var scan: Job? = null
    private var scannedAt = 0L

    init {
        appScope.launch {
            _index.subscriptionCount.map { it > 0 }.distinctUntilChanged().collectLatest { watched ->
                if (!watched) return@collectLatest
                changes().collect {
                    // Many files arriving at once (an unzip, a sync) make one read a second, not one each.
                    delay(CHANGE_PAUSE_MS)
                    if (_index.value.access) refresh(changed = true)
                }
            }
        }
    }

    /** Something in Android's index changed. Conflated: only the latest unread change is kept. */
    private fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(MediaStore.Files.getContentUri(VOLUME), true, observer)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    /**
     * Reads the list again in the background, and notices access being turned on or off. Skipped if a read is
     * running or one just finished, unless access or the phone's files [changed].
     */
    fun refresh(changed: Boolean = false) {
        val access = StorageAccess.isGranted(context)
        synchronized(this) {
            val running = scan?.isActive == true
            val fresh = _index.value.scanned && SystemClock.elapsedRealtime() - scannedAt < FRESH_MS
            if (access == _index.value.access && (!access || (!changed && (running || fresh)))) return
            scan?.cancel()
            if (!access) {
                _index.value = PhoneIndex(access = false)
                return
            }
            _index.update { it.copy(access = true) }
            scan = appScope.launch(Dispatchers.IO) {
                val files = readAll()
                synchronized(this@PhoneFileRepository) {
                    // Access may have been turned off, or a newer read started, in the meantime.
                    ensureActive()
                    // A failed read keeps the last good list.
                    _index.update { PhoneIndex(access = true, files = files ?: it.files, scanned = true) }
                    scannedAt = SystemClock.elapsedRealtime()
                }
            }
        }
    }

    private fun readAll(): List<FolderFile>? {
        val collection = MediaStore.Files.getContentUri(VOLUME)
        // Android 8 and 9 have no RELATIVE_PATH, and no display name for documents: both come from the path.
        val hasFolder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        @Suppress("DEPRECATION")
        val pathColumn = if (hasFolder) FileColumns.RELATIVE_PATH else FileColumns.DATA
        val nameColumn = if (hasFolder) FileColumns.DISPLAY_NAME else pathColumn
        val columns = arrayOf(
            FileColumns._ID, nameColumn, pathColumn, FileColumns.MIME_TYPE, FileColumns.SIZE, FileColumns.DATE_MODIFIED,
            FileColumns.DATE_ADDED,
        )
        val types = FileKind.allMimeTypes
        val endings = FileKind.entries.flatMap { it.extensions }.map { "%.$it" }
        var selection = "(${FileColumns.MIME_TYPE} IN (${types.joinToString { "?" }})" +
            endings.joinToString("") { " OR $nameColumn LIKE ?" } + ")"
        val query = Bundle()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Android marks a file "pending" when an app writes it without telling the index, and hides it until its
            // next full scan, which can take days. Those are finished files. Real pending ones (a download still
            // running) have a date they expire on.
            query.putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
            selection += " AND ${FileColumns.DATE_EXPIRES} IS NULL"
        }
        query.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
        query.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, (types + endings).toTypedArray())
        val cursor = try {
            context.contentResolver.query(collection, columns, query, null)
        } catch (e: SecurityException) {
            Log.w(TAG, "Phone files can't be read", e)
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Phone files can't be read", e)
            null
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Phone files can't be read", e)
            null
        } ?: return null
        val found = ArrayList<FolderFile>(cursor.count)
        cursor.use {
            while (it.moveToNext()) {
                val name = it.getString(1)?.substringAfterLast('/')?.takeIf { n -> n.isNotBlank() } ?: continue
                val folder = it.getString(2).orEmpty().let { path -> if (hasFolder) path else PhonePaths.relativeFolder(path) }
                if (name.startsWith(".") || !PhonePaths.isListed(folder)) continue
                val kind = TypeDetector.combine(TypeDetector.kindForMime(it.getString(3)), TypeDetector.kindForName(name))
                    ?: continue
                found += FolderFile(
                    uri = ContentUris.withAppendedId(collection, it.getLong(0)).toString(),
                    name = name,
                    kind = kind,
                    sizeBytes = if (it.isNull(4)) null else it.getLong(4),
                    // MediaStore counts in seconds. A file it hasn't scanned yet only has the time it was added.
                    lastModified = (it.getLong(5).takeIf { time -> time > 0 } ?: it.getLong(6).takeIf { time -> time > 0 })
                        ?.times(1_000L),
                    folderName = PhonePaths.folderName(folder),
                )
            }
        }
        found.sortByDescending { it.lastModified ?: 0L }
        return found
    }

    private companion object {
        const val TAG = "PhoneFiles"

        /** Phone storage and every memory card together. */
        const val VOLUME = "external"

        /** Opening a list asks twice (as it is made and as it appears); the second time reuses the first answer. */
        const val FRESH_MS = 1_000L

        const val CHANGE_PAUSE_MS = 1_000L
    }
}

/** Folders as the phone's index names them: relative to the storage they are on, such as `Download/Work/`. */
internal object PhonePaths {

    /** The folder of a full path, the way Android 10+ gives it: `/storage/emulated/0/Download/a.pdf` is `Download/`. */
    fun relativeFolder(path: String): String = path.substringBeforeLast('/', "").plus('/').replace(STORAGE_ROOT, "")

    /** False for hidden folders and for other apps' private ones, which hold no documents of the user's. */
    fun isListed(folder: String): Boolean =
        folder.split('/').none { it.startsWith(".") } && APP_PRIVATE.none { folder.startsWith(it, ignoreCase = true) }

    /** The folder's own name, or null at the top of the storage. */
    fun folderName(folder: String): String? = folder.trim('/').substringAfterLast('/').takeIf { it.isNotEmpty() }

    private val STORAGE_ROOT = Regex("^/storage/(emulated/\\d+|[^/]+)/")
    private val APP_PRIVATE = listOf("Android/data/", "Android/obb/")
}
