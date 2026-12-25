package com.vabxsen.caden.data.files

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Whether Caden may see every file on the phone, which the type lists and Search need to list files by themselves.
 *
 * On Android 11+ that is "All files access", a switch in the system settings: since Android 13 no smaller
 * permission covers documents. Android 8 to 10 have no such switch and ask for [LEGACY_PERMISSION] instead.
 * Caden only ever reads with it, and through `ContentResolver`, never raw paths.
 */
object StorageAccess {

    /** The permission to ask for on Android 8 to 10 ([usesSettings] is false). */
    const val LEGACY_PERMISSION = Manifest.permission.READ_EXTERNAL_STORAGE

    /** True where access is a switch in the system settings, not a permission box. */
    val usesSettings: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun isGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, LEGACY_PERMISSION) == PackageManager.PERMISSION_GRANTED
        }

    /** The settings screens where access can be turned on, the most direct first (not every phone has them all). */
    fun settingsIntents(context: Context): List<Intent> {
        val caden = Uri.fromParts("package", context.packageName, null)
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, caden)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return listOf(appDetails)
        return listOf(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, caden),
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
            appDetails,
        )
    }

    /**
     * True for the address of a file in the phone's own index (`content://media/<volume>/file/<id>`), which can be
     * read for as long as [isGranted] is true, with no grant for the file itself.
     */
    fun isPhoneFile(uri: Uri): Boolean {
        val segments = uri.pathSegments
        return uri.scheme == ContentResolver.SCHEME_CONTENT && uri.authority == MediaStore.AUTHORITY &&
            segments.size == 3 && segments[1] == "file" && segments[2].toLongOrNull() != null
    }
}
