package com.vabxsen.caden.viewer.pdf

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.Point
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.RenderParams
import android.graphics.pdf.component.FreeTextAnnotation
import android.graphics.pdf.component.HighlightAnnotation
import android.graphics.pdf.component.PdfAnnotation
import android.graphics.pdf.component.PdfPageObject
import android.graphics.pdf.component.PdfPagePathObject
import android.graphics.pdf.content.PdfPageGotoLinkContent
import android.graphics.pdf.content.PdfPageLinkContent
import android.graphics.pdf.content.PdfPageTextContent
import android.graphics.pdf.models.FormEditRecord
import android.graphics.pdf.models.FormWidgetInfo
import android.graphics.pdf.models.selection.PageSelection
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension

/** Text picked out on a page: what it says and its boxes (one per line), in page points. */
internal class SelectedText(val text: String, val boxes: List<RectF>)

/** Mark-up to write onto a page for "Save a copy", in page points. Colours are ARGB. */
internal sealed interface PageMarkup {
    /** A highlight annotation over [boxes]. */
    class Highlight(val boxes: List<RectF>, val color: Int) : PageMarkup

    /** A line of a note: a text box annotation (Android can't write sticky notes, or wrap a text box's text). */
    class Note(val bounds: RectF, val text: String, val textColor: Int, val background: Int) : PageMarkup

    /** Ink drawn into the page itself (a signature): [outline] filled with [color]. */
    class Ink(val outline: Path, val color: Int) : PageMarkup
}

/** What [BackendPage.addMarkup] added, so it can be taken off again. */
internal class AddedMarkup(val annotations: List<Int>, val objects: List<Int>)

/**
 * An open page: its size in PDF points, rendering, and (where the device has Android's newer PDF APIs) its text,
 * links, selection and search. Without those APIs the text calls give nothing.
 */
internal interface BackendPage : AutoCloseable {
    val width: Int
    val height: Int

    /** Draws the page into [bitmap] through [matrix] (page points to bitmap pixels). */
    fun render(bitmap: Bitmap, matrix: Matrix)

    /** Each match's boxes, in page points; empty if the page has no text layer or this device can't search. */
    fun search(query: String): List<List<RectF>>

    /** The page's text in reading order; empty without a text layer. */
    fun text(): String = ""

    /** Links: jumps inside the document and web or email addresses, with their boxes in page points. */
    fun links(): List<PdfLink> = emptyList()

    /**
     * The text from [start] to [end] (page points). The same point twice selects the word there. Null where
     * there is no text.
     */
    fun select(start: PointF, end: PointF): SelectedText? = null

    /** This page's form fields (it is page [pageIndex]), boxes in page points; empty without forms or the newer APIs. */
    fun formFields(pageIndex: Int): List<PdfFormField> = emptyList()

    /** Fills in or clicks a field on this page. False if it didn't take. */
    fun applyFormEdit(edit: PdfFormEdit): Boolean = false

    /** Adds [items] to the page (only where [PdfBackend.canAnnotate]). Throws if Android refuses one. */
    fun addMarkup(items: List<PageMarkup>): AddedMarkup = throw UnsupportedOperationException()

    /** Takes off what [addMarkup] added. */
    fun removeMarkup(added: AddedMarkup): Unit = throw UnsupportedOperationException()

    override fun close()
}

/** One of Android's PDF renderers, all reached through the same small surface. */
internal interface PdfBackend : AutoCloseable {
    val pageCount: Int

    /** True where Android offers text search for PDFs. */
    val canSearch: Boolean

    /** True where the document can be written out again ([write]): the same newer APIs. */
    val canWrite: Boolean get() = false

    /** True if the PDF has form fields this device can fill in (the same newer APIs). */
    val hasForms: Boolean get() = false

    /** True where highlights, notes and drawings can be added to pages (Android 16 QPR2, or extension S 18). */
    val canAnnotate: Boolean get() = false

    fun openPage(index: Int): BackendPage

    /**
     * Writes the open document, with any form entries and added mark-up, to [destination]. [removePassword] writes
     * it without its password (for printing a locked PDF); otherwise a locked PDF stays locked.
     */
    fun write(destination: ParcelFileDescriptor, removePassword: Boolean): Unit = throw UnsupportedOperationException()

    override fun close()
}

internal object PdfBackends {

    /**
     * Android's newer PDF APIs (passwords, text search): built into Android 15 and later, and in
     * `PdfRendererPreV` on Android 11 to 14 once Google Play system updates bring SDK extension S 13.
     */
    val hasNewApis: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM || hasPreV

    @get:ChecksSdkIntAtLeast(api = 13, extension = Build.VERSION_CODES.S)
    private val hasPreV: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= PRE_V_EXTENSION

    /** Android's annotation and page object APIs: SDK extension S 18 (Android 16 QPR2 has it built in). */
    @get:ChecksSdkIntAtLeast(api = 18, extension = Build.VERSION_CODES.S)
    val hasAnnotationApis: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= ANNOTATION_EXTENSION

    /**
     * Opens [descriptor], which the backend then owns (closing it on [PdfBackend.close]).
     * Throws `SecurityException` if the PDF needs a password (or [password] is wrong), and `IOException`
     * or `IllegalArgumentException` if it isn't a readable PDF.
     */
    fun open(descriptor: ParcelFileDescriptor, password: String?): PdfBackend = when {
        // Android 15 always has extension S 13 (its text and link classes come from it); the check says so to lint.
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= PRE_V_EXTENSION ->
            ModernBackend.open(descriptor, password)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= PRE_V_EXTENSION ->
            PreVBackend.open(descriptor, password)
        else -> ClassicBackend(PdfRenderer(descriptor))
    }

    private const val PRE_V_EXTENSION = 13
    private const val ANNOTATION_EXTENSION = 18
}

/** Android 8 to 14 without the newer APIs: rendering only. */
private class ClassicBackend(private val renderer: PdfRenderer) : PdfBackend {
    override val pageCount: Int get() = renderer.pageCount
    override val canSearch: Boolean get() = false

    override fun openPage(index: Int): BackendPage {
        val page = renderer.openPage(index)
        return object : BackendPage {
            override val width: Int get() = page.width
            override val height: Int get() = page.height
            override fun render(bitmap: Bitmap, matrix: Matrix) =
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            override fun search(query: String): List<List<RectF>> = emptyList()
            override fun close() = page.close()
        }
    }

    override fun close() = renderer.close()
}

/** Android 15 and later: `PdfRenderer` with passwords and search. */
@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private class ModernBackend(private val renderer: PdfRenderer) : PdfBackend {
    override val pageCount: Int get() = renderer.pageCount
    override val canSearch: Boolean get() = true
    override val canWrite: Boolean get() = true
    override val hasForms: Boolean = isFillable(renderer.pdfFormType)
    override val canAnnotate: Boolean get() = hasPageAnnotationApis()

    override fun write(destination: ParcelFileDescriptor, removePassword: Boolean) = renderer.write(destination, removePassword)

    override fun openPage(index: Int): BackendPage {
        val page = renderer.openPage(index)
        return object : BackendPage {
            override val width: Int get() = page.width
            override val height: Int get() = page.height
            override fun render(bitmap: Bitmap, matrix: Matrix) = page.render(bitmap, null, matrix, renderParams())
            override fun search(query: String): List<List<RectF>> = page.searchText(query).map { it.bounds }
            override fun text(): String = joinText(page.textContents)
            override fun links(): List<PdfLink> = toLinks(page.gotoLinks, page.linkContents)
            override fun select(start: PointF, end: PointF): SelectedText? =
                toSelected(page.selectContent(boundary(start), boundary(end)))
            override fun formFields(pageIndex: Int): List<PdfFormField> =
                if (hasForms) pageFields(pageIndex, page.formWidgetInfos) else emptyList()
            override fun applyFormEdit(edit: PdfFormEdit): Boolean {
                page.applyEdit(formEditRecord(edit))
                return true
            }
            override fun addMarkup(items: List<PageMarkup>): AddedMarkup =
                if (hasPageAnnotationApis()) addMarkupTo(page, items) else throw UnsupportedOperationException()
            override fun removeMarkup(added: AddedMarkup) =
                if (hasPageAnnotationApis()) removeMarkupFrom(page, added) else throw UnsupportedOperationException()
            override fun close() = page.close()
        }
    }

    override fun close() = renderer.close()

    companion object {
        fun open(descriptor: ParcelFileDescriptor, password: String?): ModernBackend = ModernBackend(
            if (password == null) {
                PdfRenderer(descriptor)
            } else {
                PdfRenderer(descriptor, LoadParams.Builder().setPassword(password).build())
            },
        )
    }
}

/** Android 11 to 14 with SDK extension S 13: `PdfRendererPreV`, the same features as [ModernBackend]. */
@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private class PreVBackend(private val renderer: PdfRendererPreV) : PdfBackend {
    override val pageCount: Int get() = renderer.pageCount
    override val canSearch: Boolean get() = true
    override val canWrite: Boolean get() = true
    override val hasForms: Boolean = isFillable(renderer.pdfFormType)
    override val canAnnotate: Boolean get() = PdfBackends.hasAnnotationApis

    override fun write(destination: ParcelFileDescriptor, removePassword: Boolean) = renderer.write(destination, removePassword)

    override fun openPage(index: Int): BackendPage {
        val page = renderer.openPage(index)
        return object : BackendPage {
            override val width: Int get() = page.width
            override val height: Int get() = page.height
            override fun render(bitmap: Bitmap, matrix: Matrix) = page.render(bitmap, null, matrix, renderParams())
            override fun search(query: String): List<List<RectF>> = page.searchText(query).map { it.bounds }
            override fun text(): String = joinText(page.textContents)
            override fun links(): List<PdfLink> = toLinks(page.gotoLinks, page.linkContents)
            override fun select(start: PointF, end: PointF): SelectedText? =
                toSelected(page.selectContent(boundary(start), boundary(end)))
            override fun formFields(pageIndex: Int): List<PdfFormField> =
                if (hasForms) pageFields(pageIndex, page.formWidgetInfos) else emptyList()
            override fun applyFormEdit(edit: PdfFormEdit): Boolean {
                page.applyEdit(formEditRecord(edit))
                return true
            }
            override fun addMarkup(items: List<PageMarkup>): AddedMarkup =
                if (PdfBackends.hasAnnotationApis) addMarkupTo(page, items) else throw UnsupportedOperationException()
            override fun removeMarkup(added: AddedMarkup) =
                if (PdfBackends.hasAnnotationApis) removeMarkupFrom(page, added) else throw UnsupportedOperationException()
            override fun close() = page.close()
        }
    }

    override fun close() = renderer.close()

    companion object {
        fun open(descriptor: ParcelFileDescriptor, password: String?): PreVBackend = PreVBackend(
            if (password == null) {
                PdfRendererPreV(descriptor)
            } else {
                PdfRendererPreV(descriptor, LoadParams.Builder().setPassword(password).build())
            },
        )
    }
}

// Shared by the two backends with the newer APIs; the classes they use exist from API 35, or with extension S 13.

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun joinText(contents: List<PdfPageTextContent>): String =
    contents.joinToString("\n") { it.text }.trim()

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun toLinks(gotos: List<PdfPageGotoLinkContent>, addresses: List<PdfPageLinkContent>): List<PdfLink> {
    val links = ArrayList<PdfLink>(gotos.size + addresses.size)
    gotos.forEach { link ->
        val destination = link.destination
        // Only the page: Caden's own reader gives the spot on it for the links it reads.
        links += PdfLink(link.bounds, PdfLinkTarget.Page(destination.pageNumber, null))
    }
    addresses.forEach { link -> links += PdfLink(link.bounds, PdfLinkTarget.Address(link.uri)) }
    return links
}

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun boundary(point: PointF) = SelectionBoundary(Point(point.x.toInt(), point.y.toInt()))

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun toSelected(selection: PageSelection?): SelectedText? {
    val contents = selection?.selectedTextContents ?: return null
    val text = contents.joinToString("\n") { it.text }
    val boxes = contents.flatMap { it.bounds }.filter { it.width() > 0f && it.height() > 0f }
    return if (text.isBlank() || boxes.isEmpty()) null else SelectedText(text, boxes)
}

/**
 * Rendering with the newer APIs: highlight and sticky-note annotations are drawn (as other PDF apps draw them), and
 * text boxes and stamps too where Android can draw those. Form fields are drawn as filled in.
 */
@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun renderParams(): RenderParams {
    var flags = RenderParams.FLAG_RENDER_HIGHLIGHT_ANNOTATIONS or RenderParams.FLAG_RENDER_TEXT_ANNOTATIONS
    if (PdfBackends.hasAnnotationApis) flags = flags or newerAnnotationFlags()
    return RenderParams.Builder(RenderParams.RENDER_MODE_FOR_DISPLAY).setRenderFlags(flags).build()
}

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 18)
private fun newerAnnotationFlags(): Int =
    RenderParams.FLAG_RENDER_FREETEXT_ANNOTATIONS or RenderParams.FLAG_RENDER_STAMP_ANNOTATIONS

/** AcroForm fields (and XFA forms drawn over a normal page) can be filled in; a PDF made only of XFA can't. */
private fun isFillable(formType: Int): Boolean = formType == FORM_TYPE_ACRO_FORM || formType == FORM_TYPE_XFA_FOREGROUND

// PdfRenderer.PDF_FORM_TYPE_* (the same values in PdfRendererPreV).
private const val FORM_TYPE_ACRO_FORM = 1
private const val FORM_TYPE_XFA_FOREGROUND = 3

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun pageFields(pageIndex: Int, widgets: List<FormWidgetInfo>): List<PdfFormField> = widgets.mapNotNull { widget ->
    val rect = widget.widgetRect
    if (rect.width() <= 0 || rect.height() <= 0) return@mapNotNull null
    PdfFormField(
        page = pageIndex,
        index = widget.widgetIndex,
        type = when (widget.widgetType) {
            FormWidgetInfo.WIDGET_TYPE_TEXTFIELD -> PdfFieldType.TEXT
            FormWidgetInfo.WIDGET_TYPE_CHECKBOX -> PdfFieldType.CHECKBOX
            FormWidgetInfo.WIDGET_TYPE_RADIOBUTTON -> PdfFieldType.RADIO
            FormWidgetInfo.WIDGET_TYPE_COMBOBOX -> PdfFieldType.COMBO
            FormWidgetInfo.WIDGET_TYPE_LISTBOX -> PdfFieldType.LIST
            FormWidgetInfo.WIDGET_TYPE_PUSHBUTTON -> PdfFieldType.BUTTON
            FormWidgetInfo.WIDGET_TYPE_SIGNATURE -> PdfFieldType.SIGNATURE
            else -> PdfFieldType.OTHER
        },
        bounds = RectF(rect),
        label = widget.accessibilityLabel?.trim()?.takeIf { it.isNotEmpty() },
        text = widget.textValue,
        maxLength = widget.maxLength,
        multiline = widget.isMultiLineText,
        editableText = widget.isEditableText,
        multiSelect = widget.isMultiSelect,
        readOnly = widget.isReadOnly,
        options = widget.listItems.map { PdfFieldOption(it.label.orEmpty(), it.isSelected) },
    )
}

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun formEditRecord(edit: PdfFormEdit): FormEditRecord = when (edit) {
    is PdfFormEdit.Click -> FormEditRecord.Builder(FormEditRecord.EDIT_TYPE_CLICK, edit.page, edit.index)
        .setClickPoint(Point(edit.point.x.toInt(), edit.point.y.toInt()))
        .build()
    is PdfFormEdit.SetText -> FormEditRecord.Builder(FormEditRecord.EDIT_TYPE_SET_TEXT, edit.page, edit.index)
        .setText(edit.text)
        .build()
    is PdfFormEdit.Choose -> FormEditRecord.Builder(FormEditRecord.EDIT_TYPE_SET_INDICES, edit.page, edit.index)
        .setSelectedIndices(edit.indices.toIntArray())
        .build()
}

/**
 * `PdfRenderer.Page` has its annotation calls only from Android 16 QPR2 (API 36.1); extension 18 brings them to
 * `PdfRendererPreV.Page` alone. So Android 15 and 16 can't write mark-up into a copy, whatever their extensions.
 */
private fun hasPageAnnotationApis(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
        Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1

// Lint can't follow hasPageAnnotationApis (a minor-version check); every caller checks it first.
@SuppressLint("NewApi")
private fun addMarkupTo(page: PdfRenderer.Page, items: List<PageMarkup>): AddedMarkup = addMarkupWith(
    items,
    { page.addPageAnnotation(it) },
    { page.addPageObject(it) },
    { page.removePageAnnotation(it) },
    { page.removePageObject(it) },
)

@SuppressLint("NewApi")
private fun removeMarkupFrom(page: PdfRenderer.Page, added: AddedMarkup) =
    removeMarkupWith(added, { page.removePageAnnotation(it) }, { page.removePageObject(it) })

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 18)
private fun addMarkupTo(page: PdfRendererPreV.Page, items: List<PageMarkup>): AddedMarkup = addMarkupWith(
    items,
    { page.addPageAnnotation(it) },
    { page.addPageObject(it) },
    { page.removePageAnnotation(it) },
    { page.removePageObject(it) },
)

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 18)
private fun removeMarkupFrom(page: PdfRendererPreV.Page, added: AddedMarkup) =
    removeMarkupWith(added, { page.removePageAnnotation(it) }, { page.removePageObject(it) })

/**
 * Adds [items] through a page's own add calls; if one fails, takes off what was already added and rethrows.
 * Returns the ids to take them off again later.
 */
@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 18)
private fun addMarkupWith(
    items: List<PageMarkup>,
    addAnnotation: (PdfAnnotation) -> Int,
    addObject: (PdfPageObject) -> Int,
    removeAnnotation: (Int) -> Unit,
    removeObject: (Int) -> Unit,
): AddedMarkup {
    val annotations = ArrayList<Int>()
    val objects = ArrayList<Int>()
    fun added(id: Int): Int = if (id >= 0) id else throw IllegalStateException("Android refused the mark-up")
    try {
        for (item in items) {
            when (item) {
                is PageMarkup.Highlight -> annotations += added(
                    addAnnotation(HighlightAnnotation(item.boxes).apply { color = item.color }),
                )
                is PageMarkup.Note -> annotations += added(
                    addAnnotation(
                        FreeTextAnnotation(item.bounds, item.text).apply {
                            textColor = item.textColor
                            backgroundColor = item.background
                        },
                    ),
                )
                is PageMarkup.Ink -> objects += added(
                    addObject(
                        PdfPagePathObject(item.outline).apply {
                            renderMode = PdfPagePathObject.RENDER_MODE_FILL
                            fillColor = item.color
                        },
                    ),
                )
            }
        }
    } catch (e: RuntimeException) {
        removeMarkupWith(AddedMarkup(annotations, objects), removeAnnotation, removeObject)
        throw e
    }
    return AddedMarkup(annotations, objects)
}

/** Takes off what [addMarkupWith] added, newest first so the ids of the rest still hold. */
@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 18)
private fun removeMarkupWith(added: AddedMarkup, removeAnnotation: (Int) -> Unit, removeObject: (Int) -> Unit) {
    added.annotations.asReversed().forEach { id -> runCatching { removeAnnotation(id) } }
    added.objects.asReversed().forEach { id -> runCatching { removeObject(id) } }
}
