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

/** A type list; [kind] is a `FileKind` name (PDF, DOCX or XLSX). */
@Serializable
data class TypeListRoute(val kind: String)
