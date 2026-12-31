package com.vabxsen.caden.ui.navigation

import kotlinx.serialization.Serializable

// Type-safe Navigation Compose routes.

@Serializable
data object HomeRoute

@Serializable
data object SearchRoute

@Serializable
data object SettingsRoute

@Serializable
data object LicencesRoute

/** Making a PDF from pictures, starting with the camera or else the photo picker. */
@Serializable
data class MakePdfRoute(val camera: Boolean)

/** A type list; [kind] is a `FileKind` name (PDF, DOCX or XLSX). */
@Serializable
data class TypeListRoute(val kind: String)

/** One level of a folder granted in Home's Folders tab. [documentId] is null for the folder itself. */
@Serializable
data class FolderRoute(val treeUri: String, val name: String, val documentId: String? = null)
