package com.vabxsen.caden.data.files

import android.net.Uri
import android.provider.DocumentsContract

/**
 * Helpers for Storage Access Framework folder URIs. A folder granted in Browse is a tree URI
 * (`content://authority/tree/<id>`); a file reached through it is a document URI under that tree
 * (`content://authority/tree/<id>/document/<docId>`), readable for as long as Caden holds the tree.
 */
object FolderUris {

    /** The tree URI that [uri] was reached through, or null if it isn't a document inside a tree. */
    fun treeOf(uri: Uri): Uri? {
        val segments = uri.pathSegments
        if (segments.size < 4 || segments[0] != PATH_TREE || segments[2] != PATH_DOCUMENT) return null
        val authority = uri.authority ?: return null
        return DocumentsContract.buildTreeDocumentUri(authority, segments[1])
    }

    /** What URIs of documents inside [treeUri] start with. */
    fun documentPrefix(treeUri: String): String = "$treeUri/$PATH_DOCUMENT/"

    private const val PATH_TREE = "tree"
    private const val PATH_DOCUMENT = "document"
}
