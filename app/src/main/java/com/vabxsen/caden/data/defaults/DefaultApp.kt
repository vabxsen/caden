package com.vabxsen.caden.data.defaults

/** Which app Android uses when a file of one type is opened from another app (a file manager, a chat). */
sealed interface DefaultApp {
    /** Caden opens it without asking: Caden is the default, or the only app that can open it. */
    data object Caden : DefaultApp

    /** Android asks every time, in its "Open with" box, where the user can pick Caden and "Always". */
    data object AskEveryTime : DefaultApp

    /** Another app is the default. Android only lets that app's own settings clear it. */
    data class OtherApp(val packageName: String, val label: String) : DefaultApp
}

/** An activity, by package and class name. */
data class ActivityKey(val packageName: String, val className: String)

/**
 * Works out the [DefaultApp] from what Android resolves a VIEW intent to ([resolved]) and the apps that can
 * open it ([candidates]). When there is no default, Android resolves to its own "Open with" box, which is not
 * one of the candidates.
 */
internal fun classifyDefault(
    resolved: ActivityKey?,
    candidates: List<ActivityKey>,
    ownPackage: String,
    label: () -> String,
): DefaultApp = when {
    resolved == null -> DefaultApp.AskEveryTime
    resolved.packageName == ownPackage -> DefaultApp.Caden
    resolved in candidates -> DefaultApp.OtherApp(resolved.packageName, label())
    else -> DefaultApp.AskEveryTime
}
