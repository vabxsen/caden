package com.vabxsen.caden.data.settings

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.vabxsen.caden.data.ApplicationScope
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.plus
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** How PDF pages are drawn: as they are, or inverted so white paper turns near-black. */
enum class PdfPageMode { NORMAL, DARK_PAGE }

/** Vertical scrolling through all pages, or one page per screen, swiping sideways. */
enum class PdfScrollDirection { VERTICAL, HORIZONTAL }

/** Settings, Theme. Dark is the default (black and orange, Jan 2027); System and Light are the other choices. */
enum class ThemeMode { SYSTEM, DARK, LIGHT }

/** The reading settings from Settings, and the viewer options that are remembered for every file. */
@Immutable
data class ReaderSettings(
    val defaultPdfMode: PdfPageMode = PdfPageMode.NORMAL,
    val keepScreenOn: Boolean = false,
    val pdfScrollDirection: PdfScrollDirection = PdfScrollDirection.VERTICAL,
    /** PDF pages in pairs, where the screen is wide enough (the viewer's More menu). */
    val pdfTwoPages: Boolean = false,
    val theme: ThemeMode = ThemeMode.DARK,
)

/** Reading settings, kept in DataStore Preferences (the spec's keys). */
@Singleton
class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {

    val settings: Flow<ReaderSettings> = store.data
        // An unreadable file falls back to the defaults rather than crashing the screen that reads it.
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            ReaderSettings(
                defaultPdfMode = prefs[KEY_PDF_MODE].toEnum(PdfPageMode.NORMAL),
                keepScreenOn = prefs[KEY_KEEP_SCREEN_ON] ?: false,
                pdfScrollDirection = prefs[KEY_SCROLL_DIRECTION].toEnum(PdfScrollDirection.VERTICAL),
                pdfTwoPages = prefs[KEY_TWO_PAGES] ?: false,
                theme = prefs[KEY_THEME].toEnum(ThemeMode.DARK),
            )
        }
        .distinctUntilChanged()

    /** The Theme setting alone, for the screens' colours. */
    val theme: Flow<ThemeMode> = settings.map { it.theme }.distinctUntilChanged()

    /** The settings as they are now. */
    suspend fun current(): ReaderSettings = settings.first()

    suspend fun setDefaultPdfMode(mode: PdfPageMode) {
        store.edit { it[KEY_PDF_MODE] = mode.name }
    }

    suspend fun setKeepScreenOn(on: Boolean) {
        store.edit { it[KEY_KEEP_SCREEN_ON] = on }
    }

    suspend fun setPdfScrollDirection(direction: PdfScrollDirection) {
        store.edit { it[KEY_SCROLL_DIRECTION] = direction.name }
    }

    suspend fun setPdfTwoPages(on: Boolean) {
        store.edit { it[KEY_TWO_PAGES] = on }
    }

    suspend fun setTheme(theme: ThemeMode) {
        store.edit { it[KEY_THEME] = theme.name }
    }

    private companion object {
        val KEY_TWO_PAGES = booleanPreferencesKey("pdfTwoPages")
        val KEY_THEME = stringPreferencesKey("theme")
        val KEY_PDF_MODE = stringPreferencesKey("defaultPdfMode")
        val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keepScreenOn")
        val KEY_SCROLL_DIRECTION = stringPreferencesKey("pdfScrollDirection")

        inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
            enumValues<T>().firstOrNull { it.name == this } ?: default
    }
}

@Module
@InstallIn(SingletonComponent::class)
object SettingsModule {
    @Provides
    @Singleton
    fun dataStore(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = scope + Dispatchers.IO,
        produceFile = { context.preferencesDataStoreFile("settings") },
    )
}
