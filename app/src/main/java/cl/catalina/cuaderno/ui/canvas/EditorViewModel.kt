package cl.catalina.cuaderno.ui.canvas

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cl.catalina.cuaderno.CuadernoApplication
import cl.catalina.cuaderno.data.db.NotebookEntity
import cl.catalina.cuaderno.data.db.PAGE_A4_HEIGHT
import cl.catalina.cuaderno.data.db.PAGE_A4_WIDTH
import cl.catalina.cuaderno.data.db.PageEntity
import cl.catalina.cuaderno.pdf.PdfPageRef
import cl.catalina.cuaderno.pdf.PdfRenderService
import cl.catalina.cuaderno.editor.ElementClipboard
import cl.catalina.cuaderno.editor.ElementTransform
import cl.catalina.cuaderno.editor.UndoHistory
import cl.catalina.cuaderno.search.IndexWorker
import android.graphics.RectF
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.TextElement
import cl.catalina.cuaderno.recognition.InkLine
import cl.catalina.cuaderno.recognition.TextConversion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import cl.catalina.cuaderno.input.StylusInput
import cl.catalina.cuaderno.ink.EraserMode
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.PaperColor
import cl.catalina.cuaderno.ink.PaperSpec
import cl.catalina.cuaderno.ink.PaperType
import cl.catalina.cuaderno.ink.ToolSelection
import cl.catalina.cuaderno.ink.model.LineStyle
import cl.catalina.cuaderno.ink.model.PageElement
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Propuesta de "Convertir a texto": alternativas para elegir y las líneas reconocidas. */
class ConvertProposal(
    val alternatives: List<String>,
    val lines: List<InkLine>,
    val strokeIds: Set<Long>,
)

/** Estado del reconocimiento de escritura que ve la UI. */
data class RecognitionUi(
    /** Mostrar el aviso de descarga del modelo de español. */
    val askDownload: Boolean = false,
    val downloading: Boolean = false,
    val downloadError: String? = null,
    /** Reconociendo una selección (muestra un indicador). */
    val busy: Boolean = false,
    val proposal: ConvertProposal? = null,
    /** Aviso breve (p. ej., "No se reconoció texto"). */
    val message: String? = null,
)

/** Lo que la UI necesita saber de la página abierta. */
data class PageUiState(
    val pageId: Long? = null,
    val elements: List<PageElement> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** false mientras se leen los trazos de la base de datos (no se puede escribir aún). */
    val loaded: Boolean = false,
)

data class NotebookUiState(
    val notebook: NotebookEntity? = null,
    val pageCount: Int = 0,
    val pageIndex: Int = 0,
    /** Hoja de la página actual (la propia o la del cuaderno por defecto). */
    val paper: PaperSpec = PaperSpec(),
    /** ¿La página actual tiene una hoja distinta a la del cuaderno? */
    val pageHasOwnPaper: Boolean = false,
    /** Tamaño de la página actual en puntos (A4, o el de su página del PDF). */
    val pageWidth: Float = PAGE_A4_WIDTH,
    val pageHeight: Float = PAGE_A4_HEIGHT,
    /** Página del PDF de fondo (null = hoja normal con su patrón). */
    val pdf: PdfPageRef? = null,
    /** La página siguiente, si es de PDF, para pre-renderizarla. */
    val nextPdf: PdfPageRef? = null,
    val nextPageWidth: Float = PAGE_A4_WIDTH,
    val nextPageHeight: Float = PAGE_A4_HEIGHT,
)

/**
 * Estado del editor: cuaderno abierto, página actual, historial de cada página y herramientas.
 *
 * Vive a nivel de la Activity (sobrevive a la rotación). Se abre un cuaderno con [open] y se
 * libera la memoria con [close] al volver a la biblioteca.
 *
 * Guardado automático: cada cambio (trazo, borrado, deshacer...) se envía de inmediato al
 * repositorio como una diferencia respecto del estado anterior.
 */
class EditorViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as CuadernoApplication).repository
    private val recognizer = (app as CuadernoApplication).recognizer
    private val prefs = ToolPreferences(app)

    private val _tools = MutableStateFlow(prefs.load())
    val tools: StateFlow<ToolState> = _tools.asStateFlow()

    private val _page = MutableStateFlow(PageUiState())
    val page: StateFlow<PageUiState> = _page.asStateFlow()

    private val _notebook = MutableStateFlow(NotebookUiState())
    val notebook: StateFlow<NotebookUiState> = _notebook.asStateFlow()

    /** Ids de los elementos seleccionados con el lazo en la página actual. */
    private val _selection = MutableStateFlow<Set<Long>>(emptySet())
    val selection: StateFlow<Set<Long>> = _selection.asStateFlow()

    private val _recognition = MutableStateFlow(RecognitionUi())
    val recognition: StateFlow<RecognitionUi> = _recognition.asStateFlow()
    /** Lo que hay que hacer cuando termine la descarga del modelo. */
    private var afterDownload: (() -> Unit)? = null

    /** Modo embellecer: trazos escritos desde la última conversión, y el temporizador de 1,5 s. */
    private val beautifyPending = LinkedHashSet<Long>()
    private var beautifyJob: Job? = null

    /** Renglones resaltados (en coordenadas de página) al abrir un resultado de búsqueda. */
    private val _highlights = MutableStateFlow<List<RectF>>(emptyList())
    val highlights: StateFlow<List<RectF>> = _highlights.asStateFlow()
    private var highlightPageId: Long? = null
    private var highlightQuery = ""

    /** Contenido del portapapeles interno (compartido entre páginas y cuadernos). */
    val clipboard: StateFlow<List<PageElement>> = ElementClipboard.content

    private var notebookId: Long? = null
    private var pages: List<PageEntity> = emptyList()
    private var currentPageId: Long? = null
    /** Una página recién creada que hay que mostrar en cuanto aparezca en la lista. */
    private var pendingSelectPageId: Long? = null
    /** Historial de deshacer de cada página visitada (en memoria mientras el cuaderno está abierto). */
    private val histories = HashMap<Long, UndoHistory<List<PageElement>>>()
    private var openJob: Job? = null
    private var loadJob: Job? = null

    init {
        StylusInput.palmRejection.allowFingerDrawing = _tools.value.allowFingerDrawing
    }

    // ------------------------------------------------------------------ cuaderno y páginas

    /**
     * Abre un cuaderno. Con [startPageId] va a esa página (resultado de búsqueda) y resalta los
     * renglones que contienen [highlightQuery].
     */
    fun open(id: Long, startPageId: Long? = null, highlightQuery: String = "") {
        if (startPageId != null && highlightQuery.isNotBlank()) {
            highlightPageId = startPageId
            this.highlightQuery = highlightQuery
        }
        if (notebookId == id) {
            if (startPageId == currentPageId && startPageId != null) updateHighlights(startPageId)
            else if (startPageId != null) selectWhenAvailable(startPageId)
            return
        }
        close()
        if (startPageId != null && highlightQuery.isNotBlank()) {
            highlightPageId = startPageId
            this.highlightQuery = highlightQuery
        }
        notebookId = id
        pendingSelectPageId = startPageId
        openJob = viewModelScope.launch {
            val first = repo.notebookFlow(id).first() ?: return@launch
            launch {
                repo.notebookFlow(id).collect { nb ->
                    _notebook.update { it.copy(notebook = nb) }
                    publishPaper()
                }
            }
            var initial = true
            repo.pagesFlow(id).collect { list ->
                pages = list
                if (list.isEmpty()) return@collect
                val pending = pendingSelectPageId
                val index = when {
                    pending != null && list.any { it.id == pending } -> {
                        pendingSelectPageId = null
                        list.indexOfFirst { it.id == pending }
                    }
                    initial -> first.lastPageIndex
                    list.any { it.id == currentPageId } -> list.indexOfFirst { it.id == currentPageId }
                    else -> _notebook.value.pageIndex // la página actual se eliminó: queda la siguiente
                }
                initial = false
                showPage(index)
            }
        }
    }

    fun close() {
        if (notebookId != null) IndexWorker.schedule(getApplication())
        if (_notebook.value.notebook?.sourcePdf != null) PdfRenderService.release()
        dismissHighlights()
        openJob?.cancel()
        loadJob?.cancel()
        histories.clear()
        notebookId = null
        currentPageId = null
        pendingSelectPageId = null
        pages = emptyList()
        _selection.value = emptySet()
        cancelBeautify()
        _page.value = PageUiState()
        _notebook.value = NotebookUiState()
    }

    private fun showPage(requested: Int) {
        if (pages.isEmpty()) return
        val index = requested.coerceIn(0, pages.size - 1)
        _notebook.update { it.copy(pageCount = pages.size, pageIndex = index) }
        publishPaper()
        val page = pages[index]
        if (page.id == currentPageId) return
        // Al dejar una página se pide actualizar el índice de búsqueda (en segundo plano).
        if (currentPageId != null) IndexWorker.schedule(getApplication())
        currentPageId = page.id
        updateHighlights(page.id)
        _selection.value = emptySet()
        cancelBeautify()
        notebookId?.let { repo.setLastPage(it, index) }
        if (histories.containsKey(page.id)) {
            publishPage()
        } else {
            _page.value = PageUiState(pageId = page.id, loaded = false)
            loadJob?.cancel()
            loadJob = viewModelScope.launch {
                val elements = repo.loadElements(page.id)
                histories[page.id] = UndoHistory(elements)
                if (currentPageId == page.id) publishPage()
            }
        }
    }

    private fun publishPaper() {
        val nb = _notebook.value.notebook ?: return
        val page = pages.getOrNull(_notebook.value.pageIndex) ?: return
        val type = page.paperType ?: nb.paperType
        val color = page.paperColor ?: nb.paperColor
        val next = pages.getOrNull(_notebook.value.pageIndex + 1)
        _notebook.update {
            it.copy(
                paper = PaperSpec(PaperType.from(type), PaperColor.from(color)),
                pageHasOwnPaper = page.paperType != null,
                pageWidth = page.width,
                pageHeight = page.height,
                pdf = pdfRef(nb, page),
                nextPdf = next?.let { n -> pdfRef(nb, n) },
                nextPageWidth = next?.width ?: PAGE_A4_WIDTH,
                nextPageHeight = next?.height ?: PAGE_A4_HEIGHT,
            )
        }
    }

    /** La página del PDF que va de fondo en [page], o null si es una hoja normal. */
    private fun pdfRef(nb: NotebookEntity, page: PageEntity): PdfPageRef? {
        val file = nb.sourcePdf ?: return null
        val index = page.pdfPageIndex ?: return null
        return PdfPageRef(repo.files.pdfFile(file), index)
    }

    /** Cambia la hoja solo de la página actual. */
    fun setPagePaper(paper: PaperSpec) {
        val id = currentPageId ?: return
        viewModelScope.launch { repo.setPagePaper(id, paper) }
    }

    /** Cambia la hoja de todo el cuaderno (y la deja como predeterminada para páginas nuevas). */
    fun setNotebookPaper(paper: PaperSpec) {
        val nb = notebookId ?: return
        viewModelScope.launch { repo.setNotebookPaper(nb, paper) }
    }

    fun goToPage(index: Int) = showPage(index)
    fun nextPage() = showPage(_notebook.value.pageIndex + 1)
    fun previousPage() = showPage(_notebook.value.pageIndex - 1)

    fun addPageAfterCurrent() {
        val nb = notebookId ?: return
        viewModelScope.launch {
            val newId = repo.addPage(nb, _notebook.value.pageIndex + 1)
            selectWhenAvailable(newId)
        }
    }

    fun duplicateCurrentPage() {
        val id = currentPageId ?: return
        viewModelScope.launch {
            val newId = repo.duplicatePage(id) ?: return@launch
            selectWhenAvailable(newId)
        }
    }

    /** Un cuaderno siempre conserva al menos una página. */
    fun deleteCurrentPage() {
        val id = currentPageId ?: return
        if (pages.size <= 1) return
        viewModelScope.launch {
            histories.remove(id)
            repo.deletePage(id)
        }
    }

    private fun selectWhenAvailable(pageId: Long) {
        val index = pages.indexOfFirst { it.id == pageId }
        if (index >= 0) showPage(index) else pendingSelectPageId = pageId
    }

    // ------------------------------------------------------------------ contenido de la página

    private fun currentHistory(): UndoHistory<List<PageElement>>? = currentPageId?.let { histories[it] }

    fun addElement(element: PageElement) {
        val h = currentHistory() ?: return
        commit(h, h.current + element)
        if (_tools.value.beautify && element is Stroke && TextConversion.convertible(element)) {
            beautifyPending += element.id
            scheduleBeautify()
        }
    }

    /** Un gesto de borrado completo = un solo paso de deshacer. */
    fun eraseElements(erased: Set<PageElement>) {
        val h = currentHistory() ?: return
        if (erased.isEmpty()) return
        commit(h, h.current.filterNot { it in erased })
    }

    fun clearPage() {
        val h = currentHistory() ?: return
        if (h.current.isNotEmpty()) commit(h, emptyList())
    }

    fun undo() {
        val h = currentHistory() ?: return
        val before = h.current
        if (h.undo()) saveAndPublish(before, h.current)
    }

    fun redo() {
        val h = currentHistory() ?: return
        val before = h.current
        if (h.redo()) saveAndPublish(before, h.current)
    }

    /** Toda modificación de la página pasa por aquí: queda en el historial y se guarda. */
    private fun commit(h: UndoHistory<List<PageElement>>, newElements: List<PageElement>) {
        val before = h.current
        h.push(newElements)
        saveAndPublish(before, newElements)
    }

    private fun saveAndPublish(before: List<PageElement>, after: List<PageElement>) {
        currentPageId?.let { repo.savePageDiff(it, before, after) }
        publishPage()
    }

    private fun publishPage() {
        val id = currentPageId ?: return
        val h = histories[id] ?: return
        _page.value = PageUiState(id, h.current, h.canUndo, h.canRedo, loaded = true)
        // Lo seleccionado que ya no existe (borrado, deshecho...) sale de la selección.
        val sel = _selection.value
        if (sel.isNotEmpty()) {
            val present = h.current.mapTo(HashSet()) { it.id }
            if (!present.containsAll(sel)) _selection.value = sel.filterTo(HashSet()) { it in present }
        }
    }

    // ------------------------------------------------------------------ selección (lazo)

    private fun selectedElements(): List<PageElement> {
        val sel = _selection.value
        val h = currentHistory() ?: return emptyList()
        return if (sel.isEmpty()) emptyList() else h.current.filter { it.id in sel }
    }

    fun setSelection(ids: Set<Long>) {
        _selection.value = ids
    }

    fun clearSelection() {
        _selection.value = emptySet()
    }

    /** Mover, cambiar tamaño o rotar: los elementos conservan su id. Un paso de deshacer. */
    fun replaceElements(changed: List<PageElement>) {
        val h = currentHistory() ?: return
        if (changed.isEmpty()) return
        val byId = changed.associateBy { it.id }
        commit(h, h.current.map { byId[it.id] ?: it })
    }

    fun recolorSelection(color: Int) {
        val sel = selectedElements()
        if (sel.isEmpty()) return
        replaceElements(sel.map { ElementTransform.recolor(it, color) })
    }

    fun copySelection() {
        val sel = selectedElements()
        if (sel.isNotEmpty()) ElementClipboard.set(sel, currentPageId, cut = false)
    }

    fun cutSelection() {
        val sel = selectedElements()
        if (sel.isEmpty()) return
        ElementClipboard.set(sel, currentPageId, cut = true)
        deleteSelection()
    }

    fun deleteSelection() {
        val h = currentHistory() ?: return
        val sel = _selection.value
        if (sel.isEmpty()) return
        _selection.value = emptySet()
        commit(h, h.current.filterNot { it.id in sel })
    }

    /** Copia lo seleccionado un poco desplazado y deja seleccionada la copia. */
    fun duplicateSelection() {
        val sel = selectedElements()
        if (sel.isNotEmpty()) insertCopies(sel, PASTE_OFFSET)
    }

    /**
     * Pega el portapapeles en la página actual (con ids nuevos). Si se pega donde se copió, cada
     * pegado se corre un poco para no quedar exactamente encima del original.
     */
    fun paste() {
        val items = ElementClipboard.content.value
        if (items.isEmpty() || currentHistory() == null) return
        val samePage = ElementClipboard.sourcePageId == currentPageId && !ElementClipboard.wasCut
        val steps = ElementClipboard.pasteCount + if (samePage) 1 else 0
        ElementClipboard.pasteCount++
        insertCopies(items, PASTE_OFFSET * steps)
    }

    private fun insertCopies(source: List<PageElement>, offset: Float) {
        val h = currentHistory() ?: return
        val copies = source.map { ElementTransform.copy(it, offset, offset) }
        commit(h, h.current + copies)
        _selection.value = copies.mapTo(HashSet()) { it.id }
        // Para poder mover lo pegado de inmediato.
        if (_tools.value.selection != ToolSelection.SELECT) updateTools { it.copy(selection = ToolSelection.SELECT) }
    }

    // ------------------------------------------------------------------ herramientas

    private fun updateTools(transform: (ToolState) -> ToolState) {
        val new = transform(_tools.value)
        _tools.value = new
        prefs.save(new)
    }

    fun selectTool(tool: InkTool) {
        clearSelection()
        updateTools { it.copy(currentTool = tool, selection = ToolSelection.INK) }
    }

    fun selectEraser() {
        clearSelection()
        updateTools { it.copy(selection = ToolSelection.ERASER) }
    }

    fun selectLine() {
        clearSelection()
        updateTools { it.copy(selection = ToolSelection.LINE) }
    }

    fun selectLasso() = updateTools { it.copy(selection = ToolSelection.SELECT) }

    fun setLineStyle(style: LineStyle) = updateTools { it.copy(lineStyle = style) }

    fun setShapesEnabled(enabled: Boolean) = updateTools { it.copy(shapesEnabled = enabled) }

    fun setEraserMode(mode: EraserMode) = updateTools { it.copy(eraserMode = mode) }

    fun setEraserSize(sizeDp: Float) = updateTools {
        it.copy(eraserSizeDp = sizeDp.coerceIn(ToolDefaults.eraserSizeRange))
    }

    /** Color de la línea si está elegida; si no, de la tinta (y si estaba el borrador, vuelve a la tinta). */
    fun setColor(color: Int) = updateTools {
        if (it.selection == ToolSelection.SELECT) clearSelection()
        if (it.selection == ToolSelection.LINE) it.copy(line = it.line.copy(color = color))
        else it.withStyle(it.currentTool, it.styleOf(it.currentTool).copy(color = color)).copy(selection = ToolSelection.INK)
    }

    fun setWidth(width: Float) = updateTools {
        if (it.selection == ToolSelection.LINE) {
            it.copy(line = it.line.copy(width = width.coerceIn(ToolDefaults.lineWidthRange)))
        } else {
            val w = width.coerceIn(ToolDefaults.widthRange(it.currentTool))
            it.withStyle(it.currentTool, it.styleOf(it.currentTool).copy(width = w))
        }
    }

    /** Fija el color actual (de la línea o de la tinta) en la casilla de favorito [slot]. */
    fun pinFavorite(slot: Int) = updateTools {
        val color = it.activeStyle.color
        it.copy(favorites = it.favorites.toMutableList().also { list -> list[slot] = color })
    }

    fun setNibAngle(deg: Float) = updateTools { it.copy(nibAngleDeg = deg.coerceIn(0f, 180f)) }

    fun setSmoothing(level: Int) = updateTools {
        it.copy(smoothing = level.coerceIn(0, ToolDefaults.MAX_SMOOTHING))
    }

    fun setAllowFingerDrawing(allow: Boolean) {
        StylusInput.palmRejection.allowFingerDrawing = allow
        updateTools { it.copy(allowFingerDrawing = allow) }
    }

    // ------------------------------------------------------------------ resaltado de búsqueda

    private fun updateHighlights(pageId: Long) {
        if (pageId != highlightPageId) {
            dismissHighlights()
            return
        }
        val q = highlightQuery
        viewModelScope.launch {
            val rects = repo.highlightRects(pageId, q)
            if (currentPageId == pageId) _highlights.value = rects
        }
    }

    /** Se quita el resaltado (al tocar la página o cambiar de página). Es de un solo uso. */
    fun dismissHighlights() {
        highlightPageId = null
        highlightQuery = ""
        if (_highlights.value.isNotEmpty()) _highlights.value = emptyList()
    }

    // ------------------------------------------------------------------ escritura → texto (ML Kit)

    /** Ejecuta [action] si el modelo ya está; si no, pide permiso para descargarlo primero. */
    private fun withModel(action: () -> Unit) {
        viewModelScope.launch {
            val ready = runCatching { recognizer.isModelDownloaded() }.getOrDefault(false)
            if (ready) action() else {
                afterDownload = action
                _recognition.update { it.copy(askDownload = true, downloadError = null) }
            }
        }
    }

    fun downloadModel() {
        if (_recognition.value.downloading) return
        _recognition.update { it.copy(downloading = true, downloadError = null) }
        viewModelScope.launch {
            try {
                recognizer.downloadModel()
                _recognition.update { it.copy(askDownload = false, downloading = false) }
                IndexWorker.schedule(getApplication(), delaySeconds = 0) // ahora se puede indexar la escritura
                afterDownload?.invoke()
                afterDownload = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _recognition.update {
                    it.copy(downloading = false, downloadError = "No se pudo descargar. Revisa la conexión a internet e inténtalo de nuevo.")
                }
            }
        }
    }

    fun dismissDownload() {
        afterDownload = null
        _recognition.update { it.copy(askDownload = false, downloadError = null) }
    }

    fun clearMessage() = _recognition.update { it.copy(message = null) }

    /** Reconoce cada línea; [preContext] de cada línea = texto de la anterior. */
    private suspend fun recognizeLines(lines: List<InkLine>): List<List<String>> {
        val out = ArrayList<List<String>>()
        var previous = ""
        for (l in lines) {
            val c = runCatching { recognizer.recognize(l.strokes, previous) }.getOrDefault(emptyList())
            out += c
            previous = c.firstOrNull().orEmpty()
        }
        return out
    }

    /** "Convertir a texto" del menú del lazo: reconoce y muestra las alternativas. */
    fun convertSelectionToText() {
        val strokes = selectedElements().filterIsInstance<Stroke>().filter(TextConversion::convertible)
        if (strokes.isEmpty()) {
            _recognition.update { it.copy(message = "La selección no tiene escritura para convertir") }
            return
        }
        withModel {
            viewModelScope.launch {
                _recognition.update { it.copy(busy = true) }
                val lines = TextConversion.lines(strokes)
                val candidates = recognizeLines(lines)
                // Alternativa k = la k-ésima opción de cada línea (o la mejor, si esa línea tiene menos).
                val alternatives = (0 until 3).map { k ->
                    candidates.joinToString(NEWLINE) { c -> c.getOrElse(k) { c.firstOrNull().orEmpty() } }
                }.map { it.trim() }.filter { it.isNotBlank() }.distinct()
                _recognition.update {
                    if (alternatives.isEmpty()) it.copy(busy = false, message = "No se reconoció texto")
                    else it.copy(busy = false, proposal = ConvertProposal(alternatives, lines, strokes.mapTo(HashSet()) { s -> s.id }))
                }
            }
        }
    }

    fun cancelConversion() = _recognition.update { it.copy(proposal = null) }

    /**
     * Reemplaza los trazos por el texto elegido (un paso de deshacer). Si la cantidad de líneas
     * coincide, cada línea queda en su lugar; si no, va todo en un bloque donde empezaba la escritura.
     */
    fun confirmConversion(text: String, font: String) {
        val p = _recognition.value.proposal ?: return
        _recognition.update { it.copy(proposal = null) }
        updateTools { it.copy(textFont = font) }
        val clean = text.trim()
        if (clean.isEmpty()) return
        val parts = clean.split(NEWLINE)
        val texts = if (parts.size == p.lines.size) {
            p.lines.zip(parts).filter { it.second.isNotBlank() }.map { (l, t) -> TextConversion.textFor(l, t.trim(), font) }
        } else {
            val first = TextConversion.textFor(p.lines.first(), parts.first(), font)
            listOf(first.copy(text = clean))
        }
        replaceStrokesWithText(p.strokeIds, texts)
        _selection.value = texts.mapTo(HashSet()) { it.id }
    }

    private fun replaceStrokesWithText(strokeIds: Set<Long>, texts: List<TextElement>) {
        val h = currentHistory() ?: return
        commit(h, h.current.filterNot { it.id in strokeIds } + texts)
    }

    /** Activa o desactiva "Embellecer al escribir" (al activarlo, se asegura de tener el modelo). */
    fun setBeautify(on: Boolean) {
        if (!on) {
            cancelBeautify()
            updateTools { it.copy(beautify = false) }
        } else withModel { updateTools { it.copy(beautify = true) } }
    }

    /** El lápiz volvió a tocar la hoja: se posterga la conversión automática. */
    fun onInkActiveChanged(active: Boolean) {
        inkActive = active
        if (active) beautifyJob?.cancel()
    }

    /** true mientras el lápiz está escribiendo un trazo (no se reemplaza nada en ese momento). */
    private var inkActive = false

    private fun scheduleBeautify() {
        beautifyJob?.cancel()
        beautifyJob = viewModelScope.launch {
            delay(BEAUTIFY_DELAY_MS)
            beautifyNow()
        }
    }

    private fun cancelBeautify() {
        beautifyJob?.cancel()
        beautifyPending.clear()
    }

    /** Convierte lo último escrito con la mejor alternativa, sin preguntar. */
    private suspend fun beautifyNow() {
        val pageId = currentPageId ?: return
        val h = currentHistory() ?: return
        val ids = HashSet(beautifyPending)
        beautifyPending.clear()
        val strokes = h.current.filter { it.id in ids }.filterIsInstance<Stroke>()
        if (strokes.isEmpty()) return
        val font = _tools.value.textFont
        val lines = TextConversion.lines(strokes)
        val candidates = recognizeLines(lines)
        if (currentPageId != pageId) return // se cambió de página mientras reconocía
        if (inkActive) { // se empezó a escribir mientras reconocía: se reintenta después
            beautifyPending.addAll(ids)
            return
        }
        val texts = ArrayList<TextElement>()
        val converted = HashSet<Long>()
        for ((l, c) in lines.zip(candidates)) {
            val best = c.firstOrNull()?.trim().orEmpty()
            if (best.isEmpty()) continue
            texts += TextConversion.textFor(l, best, font)
            l.strokes.mapTo(converted) { it.id }
        }
        // Solo si los trazos siguen ahí (no se borraron ni deshicieron mientras tanto).
        val present = currentHistory()?.current?.mapTo(HashSet()) { it.id } ?: return
        if (texts.isNotEmpty() && present.containsAll(converted)) replaceStrokesWithText(converted, texts)
    }

    // ------------------------------------------------------------------ bloques de texto

    fun textElement(id: Long): TextElement? = currentHistory()?.current?.firstOrNull { it.id == id } as? TextElement

    /** Guarda la edición de un bloque de texto (vacío = se elimina). Un paso de deshacer. */
    fun updateText(id: Long, text: String, font: String, size: Float, color: Int) {
        val old = textElement(id) ?: return
        val h = currentHistory() ?: return
        if (text.isBlank()) {
            commit(h, h.current.filterNot { it.id == id })
            _selection.value = emptySet()
            return
        }
        val new = old.copy(text = text, font = font, size = size, color = color)
        updateTools { it.copy(textFont = font) }
        replaceElements(listOf(new))
    }

    private companion object {
        /** Tiempo sin escribir antes de embellecer lo escrito. */
        const val BEAUTIFY_DELAY_MS = 1500L
        const val NEWLINE = "\n"
        /** Desplazamiento (pt) de una copia duplicada o pegada sobre el original. */
        const val PASTE_OFFSET = 16f
    }
}
