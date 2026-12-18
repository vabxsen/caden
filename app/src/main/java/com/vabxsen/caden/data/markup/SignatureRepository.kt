package com.vabxsen.caden.data.markup

import android.content.Context
import androidx.compose.runtime.Immutable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A drawn signature, scaled to its own box: each stroke is a list of x, y pairs from 0 to 1 across and down the
 * box. [aspectRatio] is the box's width / height and [strokeWidth] the pen's width as a fraction of its height.
 */
@Immutable
@Serializable
data class Signature(
    val aspectRatio: Float,
    val strokeWidth: Float,
    val strokes: List<List<Float>>,
) {
    /** True if it has something to draw and sane proportions. */
    val isValid: Boolean
        get() = aspectRatio.isFinite() && aspectRatio > 0f && strokeWidth.isFinite() && strokeWidth > 0f &&
            strokes.any { it.size >= 2 }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** [signature] as the text kept on disk. */
        fun encode(signature: Signature): String = json.encodeToString(serializer(), signature)

        /** The signature kept in [text], or null if the text is damaged or holds nothing drawable. */
        fun decodeOrNull(text: String): Signature? = try {
            json.decodeFromString(serializer(), text).takeIf { it.isValid }
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

        /**
         * A signature from strokes drawn on a pad (x, y pairs in pixels) with a pen [pen] pixels wide: the box
         * around the ink, with half a pen's room on each side, and every point scaled into it. Null if nothing
         * was drawn.
         */
        fun fromPoints(strokes: List<List<Float>>, pen: Float): Signature? {
            val drawn = strokes.filter { it.size >= 2 }
            if (drawn.isEmpty() || pen <= 0f) return null
            var left = Float.MAX_VALUE
            var top = Float.MAX_VALUE
            var right = -Float.MAX_VALUE
            var bottom = -Float.MAX_VALUE
            drawn.forEach { stroke ->
                var i = 0
                while (i + 1 < stroke.size) {
                    left = minOf(left, stroke[i])
                    right = maxOf(right, stroke[i])
                    top = minOf(top, stroke[i + 1])
                    bottom = maxOf(bottom, stroke[i + 1])
                    i += 2
                }
            }
            left -= pen / 2f
            top -= pen / 2f
            right += pen / 2f
            bottom += pen / 2f
            val width = right - left
            val height = bottom - top
            val scaled = drawn.map { stroke ->
                List(stroke.size / 2 * 2) { i -> if (i % 2 == 0) (stroke[i] - left) / width else (stroke[i] - top) / height }
            }
            return Signature(aspectRatio = width / height, strokeWidth = pen / height, strokes = scaled)
                .takeIf { it.isValid }
        }
    }
}

/**
 * The user's signature, drawn once and kept only inside Caden: a small file in the app's private no-backup
 * folder, never in the database, never shared or backed up.
 */
@Singleton
class SignatureRepository @Inject constructor(@param:ApplicationContext private val context: Context) {

    private val file: File get() = File(context.noBackupFilesDir, FILE_NAME)
    private val lock = Mutex()
    private val current = MutableStateFlow<Signature?>(null)
    private var loaded = false

    /** The saved signature, or null; read from disk on first use. */
    val signature: Flow<Signature?> = current.asStateFlow().onStart { load() }

    suspend fun save(signature: Signature) = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val target = file
                val temp = File(target.parentFile, "$FILE_NAME.tmp")
                temp.writeText(Signature.encode(signature))
                if (!temp.renameTo(target)) {
                    temp.delete()
                    return@withLock
                }
                current.value = signature
                loaded = true
            } catch (_: IOException) {
                // Not saved; the user can draw it again next time.
            }
        }
    }

    suspend fun delete() = withContext(Dispatchers.IO) {
        lock.withLock {
            file.delete()
            current.value = null
            loaded = true
        }
    }

    private suspend fun load() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (loaded) return@withLock
            loaded = true
            current.value = try {
                file.takeIf { it.isFile && it.length() <= MAX_FILE_BYTES }?.readText()?.let(Signature::decodeOrNull)
            } catch (_: IOException) {
                null
            }
        }
    }

    private companion object {
        const val FILE_NAME = "signature.json"
        const val MAX_FILE_BYTES = 1_000_000L
    }
}
