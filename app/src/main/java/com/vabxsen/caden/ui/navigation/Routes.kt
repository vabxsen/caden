package com.vabxsen.caden.ui.navigation

import kotlinx.serialization.Serializable

// Type-safe Navigation Compose routes.

@Serializable
data object HomeRoute

@Serializable
data object BrowseRoute

@Serializable
data object StarredRoute

@Serializable
data object SearchRoute

@Serializable
data object SettingsRoute

@Serializable
data object LicencesRoute

/** A type list; [kind] is a `FileKind` name (PDF, DOCX or XLSX). */
@Serializable
data class TypeListRoute(val kind: String)

/** One level of a folder granted in Browse. [documentId] is null for the folder itself. */
@Serializable
data class FolderRoute(val treeUri: String, val name: String, val documentId: String? = null)
