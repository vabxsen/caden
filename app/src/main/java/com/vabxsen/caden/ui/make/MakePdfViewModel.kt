package com.vabxsen.caden.ui.make

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.vabxsen.caden.data.ApplicationScope
import com.vabxsen.caden.data.make.AddResult
import com.vabxsen.caden.data.make.Crop
import com.vabxsen.caden.data.make.DraftPage
import com.vabxsen.caden.data.make.PdfDraftRepository
import com.vabxsen.caden.data.make.moved
import com.vabxsen.caden.ui.navigation.MakePdfRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** Work going on: page or picture [done] of [total]. */
data class Work(val kind: Kind, val done: Int, val total: Int) {
    enum class Kind { ADDING, SAVING }
}

data class MakePdfState(
    val pages: List<DraftPage> = emptyList(),
    val work: Work? = null,
    /** The file name of the page open in the editor, or null for the grid. */
    val editing: String? = null,
)

/** Something to tell the user once. */
sealed interface MakePdfEvent {
    data class Unreadable(val count: Int) : MakePdfEvent
    data object LimitReached : MakePdfEvent
    data object StorageFull : MakePdfEvent
    data object SaveFailed : MakePdfEvent
    data class Saved(val uri: Uri) : MakePdfEvent
}

/**
 * The New PDF screen: the pages, their order and edits, and saving. Everything needed to carry on is in
 * [savedState], because Android may close Caden while the camera or the photo picker is open.
 */
@HiltViewModel
class MakePdfViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val drafts: PdfDraftRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    val startWithCamera: Boolean = savedState.toRoute<MakePdfRoute>().camera

    // The pages are here from the start, because the answer from the camera, the picker or the save screen can come right
    // after Caden is brought back, and must not find an empty draft.
    private val _state = MutableStateFlow(
        MakePdfState(
            pages = savedState.get<String>(PAGES)?.let { Json.decodeFromString<List<DraftPage>>(it) }.orEmpty(),
            editing = savedState[EDITING],
        ),
    )
    val state: StateFlow<MakePdfState> = _state.asStateFlow()

    private val _events = Channel<MakePdfEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** The draft's id, once its folder is ready. */
    private val draft = CompletableDeferred<String>()
    private var saving: Job? = null

    init {
        viewModelScope.launch {
            val kept: String? = savedState[DRAFT]
            if (kept == null) {
                val started = drafts.start()
                savedState[DRAFT] = started
                draft.complete(started)
            } else {
                // New pictures wait for `draft`, so this only takes out pages whose pictures are gone.
                val there = drafts.existing(kept, _state.value.pages).map { it.file }.toSet()
                setPages(_state.value.pages.filter { it.file in there })
                if (_state.value.editing !in there) edit(null)
                draft.complete(kept)
            }
        }
    }

    /** True once: the picker or camera chosen on Home should open now. */
    fun takeFirstOpen(): Boolean {
        val first = savedState.get<Boolean>(OPENED) != true
        savedState[OPENED] = true
        return first
    }

    /** Whether another picture fits; says so if not. */
    fun hasRoom(): Boolean {
        val room = _state.value.pages.size < MAX_PAGES
        if (!room) _events.trySend(MakePdfEvent.LimitReached)
        return room
    }

    fun addPhotos(uris: List<Uri>) = add(uris) { draft, uri -> drafts.add(draft, uri) }

    /** A new file for the camera app to write to. Calls [open] with its address. */
    fun prepareCamera(open: (Uri) -> Unit) {
        viewModelScope.launch {
            val name = drafts.newCameraFile()
            savedState[CAMERA_FILE] = name
            open(drafts.cameraUri(draft.await(), name))
        }
    }

    /** The camera app is done; [taken] is false if the user went back without a picture. */
    fun onCameraResult(taken: Boolean) {
        val name: String = savedState.remove(CAMERA_FILE) ?: return
        if (taken) {
            add(listOf(name)) { draft, file -> drafts.addFromCamera(draft, file) }
        } else {
            viewModelScope.launch { drafts.deleteCameraFile(draft.await(), name) }
        }
    }

    private fun <T> add(items: List<T>, one: suspend (String, T) -> AddResult) {
        if (items.isEmpty() || _state.value.work != null) return
        _state.update { it.copy(work = Work(Work.Kind.ADDING, 0, items.size)) }
        viewModelScope.launch {
            val id = draft.await()
            val room = MAX_PAGES - _state.value.pages.size
            val taken = items.take(room)
            _state.update { it.copy(work = Work(Work.Kind.ADDING, 0, taken.size)) }
            var unreadable = 0
            var full = false
            for ((index, item) in taken.withIndex()) {
                when (val result = one(id, item)) {
                    is AddResult.Added -> setPages(_state.value.pages + result.page)
                    AddResult.Unreadable -> unreadable++
                    AddResult.StorageFull -> full = true
                }
                if (full) break
                _state.update { it.copy(work = Work(Work.Kind.ADDING, index + 1, taken.size)) }
            }
            _state.update { it.copy(work = null) }
            when {
                full -> _events.send(MakePdfEvent.StorageFull)
                unreadable > 0 -> _events.send(MakePdfEvent.Unreadable(unreadable))
                taken.size < items.size -> _events.send(MakePdfEvent.LimitReached)
            }
        }
    }

    fun edit(file: String?) {
        savedState[EDITING] = file
        _state.update { it.copy(editing = file) }
    }

    fun move(from: Int, to: Int) = setPages(_state.value.pages.moved(from, to))

    fun turn(file: String) = change(file) { it.turnedOnce() }

    fun crop(file: String, crop: Crop) = change(file) { it.copy(crop = crop) }

    private fun change(file: String, edit: (DraftPage) -> DraftPage) =
        setPages(_state.value.pages.map { if (it.file == file) edit(it) else it })

    /** Takes a page out. Its picture stays in the draft, so [putBack] can undo it. */
    fun remove(file: String) {
        if (_state.value.editing == file) edit(null)
        setPages(_state.value.pages.filter { it.file != file })
    }

    fun putBack(page: DraftPage, index: Int) {
        val pages = _state.value.pages
        if (pages.any { it.file == page.file }) return
        setPages(pages.toMutableList().apply { add(index.coerceIn(0, size), page) })
    }

    fun save(destination: Uri) {
        val pages = _state.value.pages
        if (pages.isEmpty() || _state.value.work != null) return
        _state.update { it.copy(work = Work(Work.Kind.SAVING, 0, pages.size)) }
        saving = viewModelScope.launch {
            try {
                val written = drafts.write(draft.await(), pages, destination) { done ->
                    _state.update { it.copy(work = Work(Work.Kind.SAVING, done, pages.size)) }
                }
                _events.send(if (written) MakePdfEvent.Saved(destination) else MakePdfEvent.SaveFailed)
            } finally {
                _state.update { it.copy(work = null) }
            }
        }
    }

    fun cancelSaving() {
        saving?.cancel()
    }

    /** The user is done with this draft: it was saved, discarded, or never got a page. */
    fun discard() {
        appScope.launch { drafts.discard(draft.await()) }
    }

    fun cachedPreview(page: DraftPage, longest: Int): Bitmap? = drafts.cachedPreview(page, longest)

    suspend fun preview(page: DraftPage, longest: Int): Bitmap? = drafts.preview(draft.await(), page, longest)

    private fun setPages(pages: List<DraftPage>) {
        savedState[PAGES] = Json.encodeToString(pages)
        _state.update { it.copy(pages = pages) }
    }

    companion object {
        /** Pages in one PDF, and photos picked in one go. */
        const val MAX_PAGES = 100
        const val MAX_PICK = 50

        private const val DRAFT = "draft"
        private const val PAGES = "pages"
        private const val EDITING = "editing"
        private const val OPENED = "opened"
        private const val CAMERA_FILE = "cameraFile"
    }
}
