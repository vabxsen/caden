package com.vabxsen.caden.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The Theme setting: Light unless someone picked another (direction C · Gallery). */
class SettingsDefaultsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val store by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { folder.root.resolve("settings.preferences_pb") }
    }

    private val repository by lazy { SettingsRepository(store) }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun noChoiceMeansDark() = runBlocking {
        assertEquals(ThemeMode.DARK, repository.current().theme)
        assertEquals(ThemeMode.DARK, ReaderSettings().theme)
    }

    @Test
    fun aChosenThemeIsKept() = runBlocking {
        repository.setTheme(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, repository.theme.first())
        repository.setTheme(ThemeMode.SYSTEM)
        assertEquals(ThemeMode.SYSTEM, repository.theme.first())
    }

    @Test
    fun anUnknownValueFallsBackToDark() = runBlocking {
        store.edit { it[stringPreferencesKey("theme")] = "SEPIA" }
        assertEquals(ThemeMode.DARK, repository.theme.first())
    }
}
