package com.vabxsen.caden.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.TrafficStats
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import com.vabxsen.caden.BuildConfig
import com.vabxsen.caden.data.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

/** Where an update is, from the tap on "Check for updates" to Android's installer. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Downloading(val version: String, val doneBytes: Long, val totalBytes: Long) : UpdateState

    /** Downloaded and checked. [startNow] is true until the installer has been opened once. */
    data class Ready(val version: String, val file: File, val startNow: Boolean) : UpdateState

    /** Android doesn't let Caden install apps yet. */
    data class NeedsPermission(val version: String, val file: File) : UpdateState

    /** Android's installer is open. If the update goes through, Android closes Caden. */
    data class Installing(val version: String, val file: File) : UpdateState
    data class Failed(val reason: UpdateFailure) : UpdateState
}

enum class UpdateFailure { OFFLINE, GITHUB, BAD_FILE, STORAGE, INSTALLER }

private class UpdateException(val reason: UpdateFailure, message: String) : Exception(message)

/**
 * Finds, downloads and checks Caden's newest version on GitHub, and hands it to Android's installer.
 *
 * This is the only code in Caden that goes online, and only after [start], which only the "Check for updates" button
 * calls. It sends nothing about the phone, the user or their files: two plain GET requests to GitHub.
 */
@Singleton
class UpdateRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var job: Job? = null
    private val folder = File(context.cacheDir, FOLDER)

    init {
        // The APK of a version that is installed by now is of no more use.
        scope.launch(Dispatchers.IO) {
            folder.listFiles()?.forEach { file ->
                if (!isNewer(file.name.removeSuffix(APK), BuildConfig.VERSION_NAME)) file.delete()
            }
        }
    }

    /** Checks for a newer version and downloads it. Call from the main thread. */
    fun start() {
        val previous = job
        _state.value = UpdateState.Checking
        job = scope.launch(Dispatchers.IO) {
            previous?.cancelAndJoin()
            val result = try {
                run()
            } catch (e: UpdateException) {
                Log.w(TAG, "Update failed", e)
                UpdateState.Failed(e.reason)
            }
            show(result)
        }
    }

    /** Stops whatever is going on. A finished download is kept, so the next try doesn't need it again. */
    fun cancel() {
        job?.cancel()
        _state.value = UpdateState.Idle
    }

    /**
     * The next screen to open for a finished download: Android's installer. Null if Caden may not install apps yet
     * (the state then says so) or there is nothing to install.
     */
    fun install(): Intent? {
        val (version, file) = when (val now = _state.value) {
            is UpdateState.Ready -> now.version to now.file
            is UpdateState.NeedsPermission -> now.version to now.file
            else -> return null
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedsPermission(version, file)
            return null
        }
        _state.value = UpdateState.Installing(version, file)
        // Android's own installer asks, installs and offers "Open". It has to be a task of its own, because
        // installing closes Caden. ACTION_VIEW would also bring up other apps that say they open APKs.
        @Suppress("DEPRECATION")
        return Intent(Intent.ACTION_INSTALL_PACKAGE)
            .setData(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Android's "Install unknown apps" switch for Caden. */
    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())

    /** The user is back in Caden: an installer that was open was cancelled, or the permission may be on now. */
    fun onReturn() {
        when (val now = _state.value) {
            is UpdateState.Installing -> _state.value = UpdateState.Ready(now.version, now.file, startNow = false)
            is UpdateState.NeedsPermission -> if (context.packageManager.canRequestPackageInstalls()) {
                _state.value = UpdateState.Ready(now.version, now.file, startNow = true)
            }
            else -> Unit
        }
    }

    fun onInstallerMissing() {
        _state.value = UpdateState.Failed(UpdateFailure.INSTALLER)
    }

    private suspend fun run(): UpdateState {
        val coroutine = coroutineContext
        val text = online {
            get(LATEST_RELEASE) { connection ->
                connection.inputStream.use { input ->
                    val bytes = input.readAtMost(MAX_ANSWER_BYTES)
                        ?: throw UpdateException(UpdateFailure.GITHUB, "Answer too long")
                    bytes.decodeToString()
                }
            }
        }
        val release = parseRelease(text) ?: throw UpdateException(UpdateFailure.GITHUB, "No release to install")
        if (!isNewer(release.version, BuildConfig.VERSION_NAME)) return UpdateState.UpToDate

        val file = File(folder, release.version + APK)
        show(UpdateState.Downloading(release.version, 0, release.sizeBytes))
        val downloaded = try {
            file.length() == release.sizeBytes && sha256(file) == release.sha256
        } catch (_: IOException) {
            false
        }
        if (!downloaded) download(release, file, coroutine)
        coroutine.ensureActive()
        if (!isCadenUpdate(file)) {
            file.delete()
            throw UpdateException(UpdateFailure.BAD_FILE, "Not an update for this Caden")
        }
        return UpdateState.Ready(release.version, file, startNow = true)
    }

    private suspend fun show(state: UpdateState) {
        // Cancelled work must not bring its progress back over a newer state.
        coroutineContext.ensureActive()
        _state.value = state
    }

    private suspend fun download(release: Release, file: File, coroutine: CoroutineContext) {
        folder.deleteRecursively()
        if (!folder.mkdirs()) throw UpdateException(UpdateFailure.STORAGE, "No cache folder")
        val part = File(folder, PART)
        val digest = MessageDigest.getInstance("SHA-256")
        online {
            get(release.url) { connection ->
                connection.inputStream.use { input ->
                    storing { part.outputStream() }.use { output ->
                        val buffer = ByteArray(BUFFER_BYTES)
                        var done = 0L
                        var shown = 0L
                        while (true) {
                            val read = input.read(buffer)
                            coroutine.ensureActive()
                            if (read < 0) break
                            done += read
                            if (done > release.sizeBytes) {
                                throw UpdateException(UpdateFailure.BAD_FILE, "Longer than announced")
                            }
                            storing { output.write(buffer, 0, read) }
                            digest.update(buffer, 0, read)
                            // About a hundred steps, however fast it goes.
                            if (done - shown >= release.sizeBytes / PROGRESS_STEPS || done == release.sizeBytes) {
                                shown = done
                                _state.compareAndSetDownloading(release, done)
                            }
                        }
                        if (done < release.sizeBytes) throw IOException("Connection closed early")
                    }
                }
            }
        }
        if (digest.digest().toHex() != release.sha256 || !part.renameTo(file)) {
            part.delete()
            throw UpdateException(UpdateFailure.BAD_FILE, "Checksum doesn't match")
        }
    }

    /** Only moves the bar on while a download is showing, so a cancelled one can't come back. */
    private fun MutableStateFlow<UpdateState>.compareAndSetDownloading(release: Release, done: Long) {
        val now = value
        if (now is UpdateState.Downloading) compareAndSet(now, now.copy(doneBytes = done, totalBytes = release.sizeBytes))
    }

    /** Runs file code, so a full phone isn't taken for a lost connection. */
    private inline fun <T> storing(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        Log.w(TAG, "Can't store the update", e)
        throw UpdateException(UpdateFailure.STORAGE, "Can't store the update")
    }

    /** Runs blocking network code, turning its errors into [UpdateException]. */
    private inline fun <T> online(block: () -> T): T {
        TrafficStats.setThreadStatsTag(TRAFFIC_TAG)
        return try {
            block()
        } catch (e: IOException) {
            Log.w(TAG, "No answer from GitHub", e)
            throw UpdateException(UpdateFailure.OFFLINE, "No connection")
        } finally {
            TrafficStats.clearThreadStatsTag()
        }
    }

    /** A GET that follows redirects itself, so that every hop is checked to be GitHub over HTTPS. */
    private inline fun <T> get(address: String, read: (HttpURLConnection) -> T): T {
        var next = address
        repeat(MAX_HOPS) {
            if (!isGitHubAddress(next)) throw UpdateException(UpdateFailure.GITHUB, "Address outside GitHub")
            val connection = URL(next).openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                // Android's own User-Agent names the phone model.
                connection.setRequestProperty("User-Agent", "Caden")
                when (val code = connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> return read(connection)
                    in REDIRECTS -> next = URL(URL(next), connection.getHeaderField("Location").orEmpty()).toString()
                    else -> throw UpdateException(UpdateFailure.GITHUB, "GitHub answered $code")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw UpdateException(UpdateFailure.GITHUB, "Too many redirects")
    }

    /**
     * Whether [file] is a newer Caden signed with the same key. Android refuses any other key itself; checking here
     * says so before its installer opens. Android 8 can't read the key from a file, so there it is left to Android.
     */
    private fun isCadenUpdate(file: File): Boolean {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else 0
        val update = manager.getPackageArchiveInfo(file.path, flags) ?: return false
        val installed = manager.getPackageInfo(context.packageName, flags)
        if (update.packageName != installed.packageName) return false
        if (PackageInfoCompat.getLongVersionCode(update) <= PackageInfoCompat.getLongVersionCode(installed)) return false
        val key = update.signers() ?: return true
        return key == installed.signers()
    }

    private fun PackageInfo.signers(): Set<String>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()?.takeIf { it.isNotEmpty() }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun InputStream.readAtMost(limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        while (true) {
            val read = read(buffer)
            if (read < 0) return out.toByteArray()
            if (out.size() + read > limit) return null
            out.write(buffer, 0, read)
        }
    }

    private companion object {
        const val TAG = "CadenUpdate"
        const val LATEST_RELEASE = "https://api.github.com/repos/vabxsen/caden/releases/latest"

        /** Folder in `cacheDir`; also in `res/xml/file_paths.xml`. */
        const val FOLDER = "updates"
        const val APK = ".apk"
        const val PART = "0.part"
        const val TIMEOUT_MS = 15_000
        const val MAX_HOPS = 5
        const val MAX_ANSWER_BYTES = 1024 * 1024
        const val BUFFER_BYTES = 32 * 1024
        const val PROGRESS_STEPS = 100
        const val TRAFFIC_TAG = 1
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}
