package com.vabxsen.caden.ui.settings

import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vabxsen.caden.data.ApplicationScope
import com.vabxsen.caden.data.defaults.DefaultApp
import com.vabxsen.caden.data.defaults.DefaultViewerRepository
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.library.LibraryRepository
import com.vabxsen.caden.data.markup.SignatureRepository
import com.vabxsen.caden.data.settings.PdfPageMode
import com.vabxsen.caden.data.settings.PdfScrollDirection
import com.vabxsen.caden.data.settings.ReaderSettings
import com.vabxsen.caden.data.settings.SettingsRepository
import com.vabxsen.caden.data.settings.ThemeMode
import com.vabxsen.caden.ui.theme.CadenMotion
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One-off messages for the Settings snackbar. */
enum class SettingsNotice { RECENTS_CLEARED, SIGNATURE_DELETED }

/** One file type and the app that opens it now. */
@Immutable
data class DefaultViewerRow(val kind: FileKind, val app: DefaultApp)

/** Help for a type Caden cannot become the default for on its own. */
@Immutable
sealed interface DefaultViewerSheet {
    val kind: FileKind

    /** Another app is the default for [kind]. Only that app's settings can clear it. */
    data class HeldByOtherApp(override val kind: FileKind, val app: DefaultApp.OtherApp) : DefaultViewerSheet

    /**
     * Android's "Open with" box keeps putting the app picked before ([appName], or unknown) first, and offers
     * "Always" only for that app. The way out is to give it "Always" and then clear that in its settings,
     * which also clears what Android remembers.
     */
    data class Stuck(override val kind: FileKind, val appName: String?) : DefaultViewerSheet
}

@Immutable
data class SettingsUiState(
    /** Empty until the first check has run. */
    val defaults: List<DefaultViewerRow> = emptyList(),
    val sheet: DefaultViewerSheet? = null,
    /** Null until read from DataStore. */
    val reader: ReaderSettings? = null,
    /** Clear recents is waiting for the user to confirm. */
    val confirmClearRecents: Boolean = false,
    /** A signature is saved in Caden (for signing PDFs). */
    val hasSignature: Boolean = false,
    /** Deleting the saved signature is waiting for the user to confirm. */
    val confirmDeleteSignature: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val defaults: DefaultViewerRepository,
    private val settings: SettingsRepository,
    private val library: LibraryRepository,
    private val signatures: SignatureRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _notices = Channel<SettingsNotice>(Channel.BUFFERED)

    /** One-off messages for the snackbar. */
    val notices: Flow<SettingsNotice> = _notices.receiveAsFlow()

    init {
        viewModelScope.launch {
            settings.settings.collect { reader -> _uiState.update { it.copy(reader = reader) } }
        }
        viewModelScope.launch {
            signatures.signature.collect { signature -> _uiState.update { it.copy(hasSignature = signature != null) } }
        }
    }

    /** Asks before deleting the saved signature. */
    fun askDeleteSignature() {
        _uiState.update { it.copy(confirmDeleteSignature = true) }
    }

    fun dismissDeleteSignature() {
        _uiState.update { it.copy(confirmDeleteSignature = false) }
    }

    fun deleteSignature() {
        _uiState.update { it.copy(confirmDeleteSignature = false) }
        viewModelScope.launch {
            appScope.async { signatures.delete() }.await()
            _notices.send(SettingsNotice.SIGNATURE_DELETED)
        }
    }

    fun setDefaultPdfMode(mode: PdfPageMode) {
        appScope.launch { settings.setDefaultPdfMode(mode) }
    }

    fun setKeepScreenOn(on: Boolean) {
        appScope.launch { settings.setKeepScreenOn(on) }
    }

    fun setPdfScrollDirection(direction: PdfScrollDirection) {
        appScope.launch { settings.setPdfScrollDirection(direction) }
    }

    /** Every open screen redraws in the new theme as soon as it is saved. */
    fun setTheme(theme: ThemeMode) {
        appScope.launch { settings.setTheme(theme) }
    }

    /** Asks before clearing Recents. */
    fun askClearRecents() {
        _uiState.update { it.copy(confirmClearRecents = true) }
    }

    fun dismissClearRecents() {
        _uiState.update { it.copy(confirmClearRecents = false) }
    }

    fun clearRecents() {
        _uiState.update { it.copy(confirmClearRecents = false) }
        viewModelScope.launch {
            appScope.async { library.clearRecents() }.await()
            _notices.send(SettingsNotice.RECENTS_CLEARED)
        }
    }

    private val _launches = Channel<Intent>(Channel.BUFFERED)

    /** Screens to start: Android's "Open with" box for a sample file, or another app's "App info". */
    val launches: Flow<Intent> = _launches.receiveAsFlow()

    /** The type whose "Open with" box is up, so the next [refresh] can see what the user chose. */
    private var asking: FileKind? = null

    /** True while "Make Caden the default" goes through the types one after another. */
    private var walkingThrough = false

    /** The type already shown "Open with" a second time (see [refresh]), so it is not shown again and again. */
    private var retried: FileKind? = null

    /** The type the user is getting unstuck (see [DefaultViewerSheet.Stuck]). */
    private var unsticking: FileKind? = null

    /** The type whose default the user went to clear in another app's settings. */
    private var clearing: FileKind? = null

    /**
     * Checks every type again. Runs each time Settings comes to the front, including on return from Android's
     * "Open with" box or another app's settings, and works out what the user did there:
     * - chose Caden and "Always": carry on with the next type if "Make Caden the default" is going through them;
     * - picked Caden, but Android did not keep it: when "Open with" remembers the app picked last time (say
     *   Drive), it offers "Always" only for that app, and Caden from the list below opens just once. Caden is
     *   usually remembered after that, so the box comes up once more; if it is still stuck, explain the way out;
     * - cleared another app's default: bring up the box right away;
     * - anything else (another app, back): stop.
     */
    fun refresh() {
        viewModelScope.launch {
            val current = defaults.current()
            _uiState.update { state -> state.copy(defaults = current.map { (kind, app) -> DefaultViewerRow(kind, app) }) }

            val cleared = clearing
            clearing = null
            if (cleared != null && current[cleared] == DefaultApp.AskEveryTime) {
                unsticking = null
                delay(CadenMotion.NEXT_STEP_PAUSE_MS)
                ask(cleared)
                return@launch
            }

            val asked = asking ?: return@launch
            asking = null
            val pickedCaden = defaults.takeSampleOpened(asked)
            val now = current[asked]
            when {
                now == DefaultApp.Caden -> {
                    unsticking = null
                    if (walkingThrough) {
                        delay(CadenMotion.NEXT_STEP_PAUSE_MS)
                        nextStep(current)
                    }
                }
                // Getting unstuck: the user gave the other app "Always" as the sheet said. Next, clear it.
                now is DefaultApp.OtherApp && unsticking == asked ->
                    _uiState.update { it.copy(sheet = DefaultViewerSheet.HeldByOtherApp(asked, now)) }
                now == DefaultApp.AskEveryTime && pickedCaden && retried != asked -> {
                    retried = asked
                    delay(CadenMotion.NEXT_STEP_PAUSE_MS)
                    ask(asked)
                }
                now == DefaultApp.AskEveryTime && pickedCaden -> {
                    walkingThrough = false
                    val appName = defaults.onlyOtherApp(asked)
                    _uiState.update { it.copy(sheet = DefaultViewerSheet.Stuck(asked, appName)) }
                }
                else -> walkingThrough = false
            }
        }
    }

    /** "Make Caden the default": every type that Android asks about, then help for any another app holds. */
    fun makeCadenDefault() {
        startOver()
        walkingThrough = true
        viewModelScope.launch { nextStep(defaults.current()) }
    }

    /** A tap on one type's row. */
    fun fix(kind: FileKind) {
        startOver()
        val row = _uiState.value.defaults.firstOrNull { it.kind == kind } ?: return
        when (val app = row.app) {
            DefaultApp.AskEveryTime -> viewModelScope.launch { ask(kind) }
            is DefaultApp.OtherApp -> _uiState.update { it.copy(sheet = DefaultViewerSheet.HeldByOtherApp(kind, app)) }
            DefaultApp.Caden -> Unit
        }
    }

    /** From [DefaultViewerSheet.HeldByOtherApp]: that app's "App info", where its defaults can be cleared. */
    fun openOtherAppSettings(sheet: DefaultViewerSheet.HeldByOtherApp) {
        _uiState.update { it.copy(sheet = null) }
        clearing = sheet.kind
        _launches.trySend(defaults.appSettingsIntent(sheet.app.packageName))
    }

    /** From [DefaultViewerSheet.Stuck]: "Open with" again, for the user to give the other app "Always". */
    fun tryAgain(sheet: DefaultViewerSheet.Stuck) {
        _uiState.update { it.copy(sheet = null) }
        unsticking = sheet.kind
        retried = sheet.kind
        viewModelScope.launch { ask(sheet.kind) }
    }

    fun dismissSheet() {
        _uiState.update { it.copy(sheet = null) }
    }

    /** The screen could not be started, so there is no answer to wait for. */
    fun onLaunchFailed() {
        asking = null
        clearing = null
        walkingThrough = false
    }

    private fun startOver() {
        walkingThrough = false
        retried = null
        unsticking = null
        clearing = null
    }

    private suspend fun nextStep(current: Map<FileKind, DefaultApp>) {
        val unset = current.entries.firstOrNull { it.value == DefaultApp.AskEveryTime }?.key
        if (unset != null) {
            ask(unset)
            return
        }
        walkingThrough = false
        val held = current.firstNotNullOfOrNull { (kind, app) ->
            (app as? DefaultApp.OtherApp)?.let { DefaultViewerSheet.HeldByOtherApp(kind, it) }
        }
        if (held != null) _uiState.update { it.copy(sheet = held) }
    }

    private suspend fun ask(kind: FileKind) {
        val intent = defaults.setupIntent(kind)
        asking = kind
        _launches.send(intent)
    }
}
