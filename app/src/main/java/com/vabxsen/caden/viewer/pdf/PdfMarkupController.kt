package com.vabxsen.caden.viewer.pdf

import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.vabxsen.caden.data.db.MarkBoxes
import com.vabxsen.caden.data.db.MarkColor
import com.vabxsen.caden.data.db.PdfMark
import com.vabxsen.caden.data.files.FileRepository
import com.vabxsen.caden.data.files.FileResult
import com.vabxsen.caden.data.markup.MarkRepository
import com.vabxsen.caden.data.markup.Signature
import com.vabxsen.caden.data.markup.SignatureRepository
import com.vabxsen.caden.ui.theme.CadenDarkPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The open PDF's mark-up. Highlights and notes ([marks]) are kept in Room for this file. Form entries and placed
 * [signatures] live in the open document until "Save a copy" writes them out; [unsaved] while there are some that
 * haven't been. [placing] is a signature being placed.
 */
@Immutable
data class PdfMarkupState(
    val marks: List<PdfMark> = emptyList(),
    val pageMarks: Map<Int, List<PageMark>> = emptyMap(),
    val signatures: List<PlacedSignature> = emptyList(),
    val pageSignatures: Map<Int, List<PlacedSignature>> = emptyMap(),
    val formEdited: Boolean = false,
    val unsaved: Boolean = false,
    val savedSignature: Signature? = null,
    val placing: SignaturePlacementState? = null,
    val saving: Boolean = false,
    /** There is a change to highlights, notes or signatures that Undo can take back. */
    val canUndo: Boolean = false,
    /**
     * The PDF has text to select (so highlights and notes can be made): null until [PdfMarkupController.checkText]
     * has looked, false for a scan or drawing.
     */
    val hasText: Boolean? = null,
)

/** What came of "Save a copy". */
sealed interface SaveCopyResult {
    data class Saved(val uri: Uri) : SaveCopyResult

    data object Failed : SaveCopyResult
}

/**
 * Highlights, notes, form filling and signatures for one open PDF, and "Save a copy". [fileKey] gives the key the
 * file's marks are kept under (its Recents entry, else the address it was opened from); marks made before it is
 * known wait for it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PdfMarkupController(
    private val loader: PdfPageLoader,
    private val scope: CoroutineScope,
    private val markRepository: MarkRepository,
    private val signatureRepository: SignatureRepository,
    private val files: FileRepository,
    fileKey: Flow<String>,
) {
    private val document: PdfDocumentRenderer get() = loader.document

    /** Text can be selected, so highlights and notes can be added. */
    val canMark: Boolean = document.canSearch

    /** The PDF has a form this device can fill in. */
    val canFillForms: Boolean = document.canFillForms

    /** Signatures can be placed, and highlights and notes written into a saved copy. */
    val canWriteMarkup: Boolean = document.canWriteMarkup

    private val _state = MutableStateFlow(PdfMarkupState())
    val state: StateFlow<PdfMarkupState> = _state.asStateFlow()

    private val _saved = Channel<SaveCopyResult>(Channel.BUFFERED)

    /** Each "Save a copy" as it finishes. */
    val saved: Flow<SaveCopyResult> = _saved.receiveAsFlow()

    private val key = MutableStateFlow<String?>(null)
    private var nextSignatureId = 1

    /** Changes made while the file is open, for Undo. */
    private val history = UndoStack<MarkupStep>()
    private var textChecked = false

    init {
        scope.launch { fileKey.collect { key.value = it } }
        scope.launch {
            key.filterNotNull().distinctUntilChanged().flatMapLatest { markRepository.marks(it) }.collect { marks ->
                _state.update { it.copy(marks = marks, pageMarks = pageMarks(marks)) }
            }
        }
        scope.launch {
            signatureRepository.signature.collect { signature -> _state.update { it.copy(savedSignature = signature) } }
        }
    }

    /**
     * Looks once for text to select: on page [page] (the one on show) and the first [TEXT_CHECK_PAGES] pages, so a
     * long scan isn't read page by page. Sets [PdfMarkupState.hasText].
     */
    fun checkText(page: Int) {
        if (textChecked) return
        textChecked = true
        if (!canMark) {
            _state.update { it.copy(hasText = false) }
            return
        }
        scope.launch {
            val pages = (sequenceOf(page) + (0 until minOf(loader.pageCount, TEXT_CHECK_PAGES)).asSequence()).distinct()
            val found = pages.any { document.text(it).isNotBlank() }
            _state.update { it.copy(hasText = found) }
        }
    }

    /** "Save a copy" is offered: there are form entries or signatures, or marks this device can write. */
    val canSaveCopy: Boolean
        get() = _state.value.let { it.formEdited || it.signatures.isNotEmpty() || (canWriteMarkup && it.marks.isNotEmpty()) }

    fun highlight(selection: PdfTextSelection, color: MarkColor, note: String? = null) {
        if (!canMark || selection.boxes.isEmpty()) return
        scope.launch {
            val fileKey = key.filterNotNull().first()
            val id = withContext(NonCancellable) {
                markRepository.add(fileKey, selection.page, selection.boxes, selection.text, color, note)
            }
            record(MarkupStep.MarkAdded(id))
        }
    }

    fun setColor(id: Long, color: MarkColor) {
        MarkupUndo.recolor(mark(id), color)?.let(::record)
        scope.launch { markRepository.setColor(id, color) }
    }

    fun setNote(id: Long, note: String) {
        MarkupUndo.renote(mark(id), note)?.let(::record)
        scope.launch { markRepository.setNote(id, note) }
    }

    fun delete(id: Long) {
        mark(id)?.let { record(MarkupStep.MarkDeleted(it)) }
        scope.launch { markRepository.delete(id) }
    }

    /** Takes back the newest change to highlights, notes or placed signatures. */
    fun undo() {
        val step = history.pop() ?: return
        _state.update { it.copy(canUndo = history.canUndo) }
        when (step) {
            is MarkupStep.MarkAdded -> scope.launch { markRepository.delete(step.id) }
            is MarkupStep.MarkDeleted -> scope.launch { withContext(NonCancellable) { markRepository.restore(step.mark) } }
            is MarkupStep.MarkRecolored -> scope.launch { markRepository.setColor(step.id, step.before) }
            is MarkupStep.NoteChanged -> scope.launch { markRepository.setNote(step.id, step.before) }
            is MarkupStep.SignatureAdded -> updateSignatures { MarkupUndo.remove(it, step.id, PlacedSignature::id) }
            is MarkupStep.SignatureChanged -> updateSignatures { MarkupUndo.restore(it, step.before, PlacedSignature::id) }
        }
    }

    private fun record(step: MarkupStep) {
        history.push(step)
        _state.update { it.copy(canUndo = true) }
    }

    private fun updateSignatures(change: (List<PlacedSignature>) -> List<PlacedSignature>) {
        _state.update { state ->
            val signatures = change(state.signatures)
            state.copy(
                signatures = signatures,
                pageSignatures = signatures.groupBy { it.page },
                unsaved = state.formEdited || signatures.isNotEmpty(),
            )
        }
    }

    fun mark(id: Long): PdfMark? = _state.value.marks.firstOrNull { it.id == id }

    /** Fills in or clicks a form field; the pages then draw again. */
    fun editForm(edit: PdfFormEdit) {
        if (!canFillForms) return
        scope.launch {
            if (document.applyFormEdit(edit)) {
                _state.update { it.copy(formEdited = true, unsaved = true) }
                loader.invalidate()
            }
        }
    }

    /** Keeps [signature] in Caden for next time. */
    fun saveSignature(signature: Signature) {
        _state.update { it.copy(savedSignature = signature) }
        scope.launch { withContext(NonCancellable) { signatureRepository.save(signature) } }
    }

    /** Starts placing the saved signature on page [page], fitted to [field] if it is for a signature box. */
    fun startPlacing(page: Int, field: RectF? = null) {
        val signature = _state.value.savedSignature ?: return
        if (!canWriteMarkup || page !in 0 until loader.pageCount) return
        _state.update { it.copy(placing = SignaturePlacementState(page, signature, field, start = null)) }
    }

    /** Picks up placed signature [id] to move or resize it. */
    fun startMoving(id: Int) {
        val placed = _state.value.signatures.firstOrNull { it.id == id } ?: return
        _state.update {
            it.copy(
                placing = SignaturePlacementState(placed.page, placed.signature, null, RectF(placed.bounds), existingId = id),
            )
        }
    }

    /** Puts the signature being placed on its page. */
    fun place() {
        val placing = _state.value.placing ?: return
        val bounds = placing.bounds ?: return
        val before = placing.existingId?.let { id -> _state.value.signatures.firstOrNull { it.id == id } }
        // The id the new signature is about to get, below.
        record(before?.let { MarkupStep.SignatureChanged(it) } ?: MarkupStep.SignatureAdded(placing.existingId ?: nextSignatureId))
        _state.update { state ->
            val id = placing.existingId ?: nextSignatureId++
            val placed = PlacedSignature(id, placing.page, RectF(bounds), placing.signature)
            val others = state.signatures.filterNot { it.id == id }
            val signatures = others + placed
            state.copy(signatures = signatures, pageSignatures = signatures.groupBy { it.page }, placing = null, unsaved = true)
        }
    }

    /** Stops placing: a new signature is dropped; one being moved stays where it was. */
    fun cancelPlacing() {
        _state.update { it.copy(placing = null) }
    }

    /** Takes the signature being moved off the page. */
    fun removePlacing() {
        val id = _state.value.placing?.existingId
        _state.value.signatures.firstOrNull { it.id == id }?.let { record(MarkupStep.SignatureChanged(it)) }
        _state.update { state ->
            val signatures = if (id == null) state.signatures else state.signatures.filterNot { it.id == id }
            state.copy(
                signatures = signatures,
                pageSignatures = signatures.groupBy { it.page },
                placing = null,
                unsaved = state.formEdited || signatures.isNotEmpty(),
            )
        }
    }

    /** [saveCopy] in the background; the result arrives in [saved]. */
    fun saveCopyTo(destination: Uri) {
        scope.launch {
            val written = saveCopy(destination)
            _saved.send(if (written) SaveCopyResult.Saved(destination) else SaveCopyResult.Failed)
        }
    }

    /**
     * "Save a copy" to [destination], a new file the user just named: the PDF with its form entries, signatures
     * and (where this device can write them) highlights and notes. The original is never touched. A copy that
     * couldn't be written is deleted. False if it couldn't be written.
     */
    suspend fun saveCopy(destination: Uri): Boolean {
        if (_state.value.saving) return false
        _state.update { it.copy(saving = true) }
        try {
            val snapshot = _state.value
            val markup = if (canWriteMarkup) markupFor(snapshot) else emptyMap()
            val written = withContext(NonCancellable) {
                when (val opened = files.openForWrite(destination)) {
                    is FileResult.Failure -> false
                    is FileResult.Success -> opened.value.use { document.writeCopy(it, markup) }
                }
            }
            if (written) {
                _state.update { it.copy(unsaved = false) }
            } else {
                withContext(NonCancellable) { files.deleteCreated(destination) }
            }
            return written
        } finally {
            _state.update { it.copy(saving = false) }
        }
    }

    /** What goes on each page of a saved copy. */
    private fun markupFor(state: PdfMarkupState): Map<Int, List<PageMarkup>> {
        val pages = HashMap<Int, MutableList<PageMarkup>>()
        state.marks.forEach { mark ->
            val size = document.pageSizes.getOrNull(mark.page) ?: return@forEach
            val boxes = MarkBoxes.decode(mark.boxes)
            if (boxes.isEmpty()) return@forEach
            val color = CadenDarkPalette.highlight(mark.color)
            val items = pages.getOrPut(mark.page) { ArrayList() }
            items += PageMarkup.Highlight(boxes, color.toArgb())
            val note = mark.note ?: return@forEach
            val layout = MarkupGeometry.noteLayout(
                boxes.map { PageBox(it.left, it.top, it.right, it.bottom) },
                note,
                size.width.toFloat(),
                size.height.toFloat(),
            )
            val background = lerp(CadenDarkPalette.paper, color, NOTE_TINT).toArgb()
            layout.lines.forEach { line ->
                val box = line.box
                items += PageMarkup.Note(
                    bounds = RectF(box.left, box.top, box.right, box.bottom),
                    text = line.text,
                    textColor = CadenDarkPalette.onPaper.toArgb(),
                    background = background,
                )
            }
        }
        state.signatures.forEach { placed ->
            val box = placed.bounds
            val shapes = MarkupGeometry.inkShapes(placed.signature, PageBox(box.left, box.top, box.right, box.bottom))
            if (shapes.isEmpty()) return@forEach
            val outline = Path().apply {
                shapes.forEach { polygon ->
                    moveTo(polygon[0], polygon[1])
                    var i = 2
                    while (i + 1 < polygon.size) {
                        lineTo(polygon[i], polygon[i + 1])
                        i += 2
                    }
                    close()
                }
            }
            pages.getOrPut(placed.page) { ArrayList() } += PageMarkup.Ink(outline, CadenDarkPalette.onPaper.toArgb())
        }
        return pages
    }

    private fun pageMarks(marks: List<PdfMark>): Map<Int, List<PageMark>> =
        marks.mapNotNull { mark ->
            val boxes = MarkBoxes.decode(mark.boxes)
            if (boxes.isEmpty()) null else PageMark(mark.id, mark.page, mark.color, boxes, hasNote = mark.note != null)
        }.groupBy { it.page }

    private companion object {
        /** A note's box in a saved copy is its highlight's colour this strong over white, so its text reads well. */
        const val NOTE_TINT = 0.4f

        /** How many pages from the start are looked at for text before deciding a PDF has none. */
        const val TEXT_CHECK_PAGES = 20
    }
}
