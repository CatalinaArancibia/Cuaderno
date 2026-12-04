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
import cl.catalina.cuaderno.ink.model.ImageElement
import cl.catalina.cuaderno.ink.ImageCache
import cl.catalina.cuaderno.recognition.InkLine
import cl.catalina.cuaderno.recognition.TextConversion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.stateIn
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

/** Exportación en curso (barra de progreso) y su resultado. */
data class ExportUi(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    /** Dónde quedó el archivo (para avisar), o el error. */
    val result: String? = null,
    val error: String? = null,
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
    /** Id de la página actual (llega junto con su hoja, a veces antes que los trazos). */
    val pageId: Long? = null,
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
    private val extras = (app as CuadernoApplication).extras

    /** Biblioteca de stickers y de plantillas (Fase 17). */
    val stickers = extras.stickers.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptyList())
    val templates = extras.templates.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptyList())
    fun stickerThumb(s: cl.catalina.cuaderno.data.db.StickerEntity) = extras.stickerThumb(s)
    fun templateThumb(t: cl.catalina.cuaderno.data.db.TemplateEntity) = extras.templateThumb(t)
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

    private val _export = MutableStateFlow(ExportUi())
    val export: StateFlow<ExportUi> = _export.asStateFlow()
    private val exporter = cl.catalina.cuaderno.export.Exporter(app, repo)

    /** Esquema (índice) del cuaderno abierto. */
    private val _outline = MutableStateFlow<List<cl.catalina.cuaderno.data.db.OutlineEntity>>(emptyList())
    val outline: StateFlow<List<cl.catalina.cuaderno.data.db.OutlineEntity>> = _outline.asStateFlow()
    /** Texto propuesto para un título nuevo creado desde una selección (abre el diálogo). */
    private val _outlineDraft = MutableStateFlow<String?>(null)
    val outlineDraft: StateFlow<String?> = _outlineDraft.asStateFlow()

    /** Contenido del portapapeles interno (compartido entre páginas y cuadernos). */
    val clipboard: StateFlow<List<PageElement>> = ElementClipboard.content

    private var notebookId: Long? = null
    private var pages: List<PageEntity> = emptyList()
    /** Todas las páginas del cuaderno, en orden (miniaturas y marcadores). */
    private val _pageList = MutableStateFlow<List<PageEntity>>(emptyList())
    val pageList: StateFlow<List<PageEntity>> = _pageList.asStateFlow()
    private var currentPageId: Long? = null
    /** Una página recién creada que hay que mostrar en cuanto aparezca en la lista. */
    private var pendingSelectPageId: Long? = null
    /** Historial de deshacer de cada página visitada (en memoria mientras el cuaderno está abierto). */
    private val histories = HashMap<Long, UndoHistory<List<PageElement>>>()
    private var openJob: Job? = null
    private var loadJob: Job? = null

    init {
        StylusInput.palmRejection.allowFingerDrawing = _tools.value.allowFingerDrawing
        StylusInput.palmRejection.hoverBlocksFingers = _tools.value.hoverBlocksFingers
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
            launch { repo.outlineFlow(id).collect { _outline.value = it } }
            watchRecordings(id)
            launch {
                repo.notebookFlow(id).collect { nb ->
                    _notebook.update { it.copy(notebook = nb) }
                    publishPaper()
                }
            }
            var initial = true
            repo.pagesFlow(id).collect { list ->
                pages = list
                _pageList.value = list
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
        closeAudio()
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
        _pageList.value = emptyList()
        _outline.value = emptyList()
        viewModelScope.launch { cl.catalina.cuaderno.ink.Thumbnails.release() }
        _selection.value = emptySet()
        cancelBeautify()
        _page.value = PageUiState()
        _notebook.value = NotebookUiState()
    }

    private fun showPage(requested: Int) {
        if (pages.isEmpty()) return
        val index = requested.coerceIn(0, pages.size - 1)
        val page = pages[index]
        _notebook.update { it.copy(pageCount = pages.size, pageIndex = index, pageId = page.id) }
        publishPaper()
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
                paper = cl.catalina.cuaderno.ink.PageRenderer.paperOf(page, nb),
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

    // ------------------------------------------------------------------ miniaturas y marcadores (Fase 11)

    /** Ir a una página por su id (desde las miniaturas, marcadores, esquema o hipervínculos). */
    fun goToPageId(pageId: Long) = selectWhenAvailable(pageId)

    /**
     * Navegación de la agenda con un toque de dedo en (px, py) (coordenadas de página):
     * día del mes o del índice anual → su página diaria; mes del índice → su página mensual;
     * encabezado de un día en la semana → su página diaria; "‹ Mes" → la página del mes.
     * Devuelve true si el toque era de la agenda.
     */
    fun agendaTap(px: Float, py: Float): Boolean {
        val nb = _notebook.value.notebook ?: return false
        val page = pages.getOrNull(_notebook.value.pageIndex) ?: return false
        val date = page.agendaDate?.let { java.time.LocalDate.ofEpochDay(it) } ?: return false
        val type = PaperType.from(page.paperType ?: nb.paperType)
        val w = page.width
        val h = page.height
        val L = cl.catalina.cuaderno.ink.AgendaLayout
        fun daily(d: java.time.LocalDate) = go(d, PaperType.DAILY, PaperType.DAILY_HOURS, missing = "Esta agenda no tiene página para ese día")
        fun monthly(d: java.time.LocalDate) = go(d.withDayOfMonth(1), PaperType.MONTHLY, missing = "Esta agenda no tiene página para ese mes")
        return when (type) {
            PaperType.MONTHLY -> L.monthDayAt(w, h, date, px, py)?.let { daily(it) } ?: false
            PaperType.DAILY, PaperType.DAILY_HOURS ->
                if (L.backLinkRect(w).contains(px, py)) monthly(date) else false
            PaperType.AGENDA_WEEK -> when {
                L.backLinkRect(w).contains(px, py) -> monthly(date)
                else -> L.weekDayAt(w, h, date, px, py)?.let { daily(it) } ?: false
            }
            PaperType.YEARLY -> L.yearCellAt(w, h, px, py)?.let { (month, day) ->
                if (day == 0) monthly(java.time.LocalDate.of(date.year, month, 1))
                else if (day <= java.time.YearMonth.of(date.year, month).lengthOfMonth()) daily(java.time.LocalDate.of(date.year, month, day))
                else false
            } ?: false
            else -> false
        }
    }

    /** Va a la primera página con esa fecha y uno de esos tipos; si no hay, avisa. */
    private fun go(date: java.time.LocalDate, vararg types: PaperType, missing: String): Boolean {
        val nb = _notebook.value.notebook ?: return false
        val epoch = date.toEpochDay()
        val target = pages.firstOrNull { it.agendaDate == epoch && PaperType.from(it.paperType ?: nb.paperType) in types }
        if (target != null) goToPageId(target.id) else showMessage(missing)
        return true
    }

    /** Arrastrar páginas en las miniaturas: quedan juntas desde la posición [toIndex]. */
    fun movePages(ids: List<Long>, toIndex: Int) {
        val nb = notebookId ?: return
        viewModelScope.launch { repo.movePages(nb, ids, toIndex) }
    }

    fun deletePages(ids: Set<Long>) {
        val nb = notebookId ?: return
        if (ids.size >= pages.size) return
        viewModelScope.launch {
            ids.forEach { histories.remove(it) }
            repo.deletePages(nb, ids)
        }
    }

    fun duplicatePages(ids: Set<Long>) {
        val nb = notebookId ?: return
        viewModelScope.launch { repo.duplicatePages(nb, ids) }
    }

    fun setVerticalPaging(vertical: Boolean) {
        val nb = notebookId ?: return
        viewModelScope.launch { repo.setPageDirection(nb, vertical) }
    }

    /** Marcador de la página actual; nombre vacío = quitarlo. */
    fun setBookmark(name: String, color: Int) {
        val id = currentPageId ?: return
        viewModelScope.launch { repo.setBookmark(id, name, color) }
    }

    // ------------------------------------------------------------------ esquema e hipervínculos (Fase 16)

    /** Agrega un título del esquema que lleva a la página actual (o a [pageId]). */
    fun addOutline(title: String, level: Int, pageId: Long? = null) {
        val nb = notebookId ?: return
        val target = pageId ?: currentPageId ?: return
        if (title.isBlank()) return
        viewModelScope.launch { repo.addOutline(nb, target, title, level) }
    }

    fun updateOutline(item: cl.catalina.cuaderno.data.db.OutlineEntity) {
        viewModelScope.launch { repo.updateOutline(item) }
    }

    fun deleteOutline(id: Long) {
        viewModelScope.launch { repo.deleteOutline(id) }
    }

    /** Número de página (desde 1) de un id de página, o null si ya no existe. */
    fun pageNumberOf(pageId: Long): Int? = pages.indexOfFirst { it.id == pageId }.takeIf { it >= 0 }?.plus(1)

    /**
     * "Crear título" desde el lazo: usa el texto de los bloques de texto seleccionados o, si hay
     * escritura a mano, la reconoce con ML Kit. El resultado abre el diálogo del título.
     */
    fun outlineFromSelection() {
        val sel = selectedElements()
        val texts = sel.filterIsInstance<TextElement>().sortedBy { it.y }.joinToString(" ") { it.text.replace('\n', ' ') }
        val strokes = sel.filterIsInstance<Stroke>().filter(TextConversion::convertible)
        if (strokes.isEmpty()) {
            _outlineDraft.value = texts.trim()
            return
        }
        withModel {
            viewModelScope.launch {
                _recognition.update { it.copy(busy = true) }
                val recognized = recognizeLines(TextConversion.lines(strokes)).joinToString(" ") { it.firstOrNull().orEmpty() }
                _recognition.update { it.copy(busy = false) }
                _outlineDraft.value = listOf(texts, recognized).filter { it.isNotBlank() }.joinToString(" ").trim()
            }
        }
    }

    fun clearOutlineDraft() { _outlineDraft.value = null }

    /** Enlaza lo seleccionado a una página del cuaderno ([pageNumber] desde 1) o a una dirección web. */
    fun createLink(pageNumber: Int?, url: String?) {
        val sel = selectedElements()
        if (sel.isEmpty()) return
        val h = currentHistory() ?: return
        val b = RectF(sel[0].bounds).also { r -> sel.forEach { r.union(it.bounds) } }
        b.inset(-3f, -3f)
        val target = pageNumber?.let { pages.getOrNull(it - 1)?.id }
        val cleanUrl = url?.trim()?.takeIf { it.isNotEmpty() }?.let { if ("://" in it || it.startsWith("mailto:")) it else "https://$it" }
        if (target == null && cleanUrl == null) return
        val link = cl.catalina.cuaderno.ink.model.LinkElement(b.left, b.top, b.width(), b.height(), target, cleanUrl)
        _selection.value = emptySet()
        commit(h, h.current + link)
        showMessage("Enlace creado: tócalo con un dedo para seguirlo")
    }

    // ------------------------------------------------------------------ stickers y plantillas (Fase 17)

    fun hasSelection() = _selection.value.isNotEmpty()

    fun saveSelectionAsSticker(name: String) {
        val sel = selectedElements()
        if (sel.isEmpty()) return
        viewModelScope.launch {
            runCatching { extras.saveSticker(name, sel) }
                .onSuccess { showMessage("Sticker guardado") }
                .onFailure { showMessage("No se pudo guardar el sticker") }
        }
    }

    fun importSticker(uri: android.net.Uri, name: String) {
        viewModelScope.launch {
            runCatching { extras.importStickerImage(uri, name) }
                .onSuccess { showMessage("Sticker agregado a la biblioteca") }
                .onFailure { if (it is CancellationException) throw it; showMessage("No se pudo leer la imagen") }
        }
    }

    /** Inserta el sticker centrado en (cx, cy) y lo deja seleccionado para moverlo. */
    fun insertSticker(id: Long, cx: Float, cy: Float) {
        val pageId = currentPageId ?: return
        viewModelScope.launch {
            val items = extras.loadSticker(id)
            if (items.isEmpty() || currentPageId != pageId) return@launch
            val h = currentHistory() ?: return@launch
            val b = RectF(items[0].bounds).also { r -> items.forEach { r.union(it.bounds) } }
            val t = cl.catalina.cuaderno.editor.Affine.translate(cx - b.centerX(), cy - b.centerY())
            val placed = items.map { ElementTransform.apply(it, t) }
            commit(h, h.current + placed)
            _selection.value = placed.mapTo(HashSet()) { it.id }
            if (_tools.value.selection != ToolSelection.SELECT) updateTools { it.copy(selection = ToolSelection.SELECT) }
        }
    }

    fun setStickerFavorite(id: Long, favorite: Boolean) {
        viewModelScope.launch { extras.setStickerFavorite(id, favorite) }
    }

    fun deleteSticker(id: Long) {
        viewModelScope.launch { extras.deleteSticker(id) }
    }

    /** Guarda la página actual (hoja + elementos) como plantilla. */
    fun saveTemplate(name: String) {
        val h = currentHistory() ?: return
        val nb = _notebook.value
        val elements = h.current
        viewModelScope.launch {
            runCatching { extras.saveTemplate(name, nb.paper, nb.pageWidth, nb.pageHeight, elements) }
                .onSuccess { showMessage("Plantilla guardada") }
                .onFailure { showMessage("No se pudo guardar la plantilla") }
        }
    }

    /** Agrega después de la actual una página nueva hecha con la plantilla. */
    fun addPageFromTemplate(templateId: Long) {
        val nb = notebookId ?: return
        viewModelScope.launch {
            val newId = extras.addPageFromTemplate(nb, _notebook.value.pageIndex + 1, templateId) ?: return@launch
            selectWhenAvailable(newId)
        }
    }

    fun deleteTemplate(id: Long) {
        viewModelScope.launch { extras.deleteTemplate(id) }
    }

    // ------------------------------------------------------------------ extraer texto / OCR (Fase 18)

    /** null = sin diálogo; busy = reconociendo; text = resultado (puede ser vacío). */
    data class OcrUi(val busy: Boolean = true, val text: String = "")

    private val _ocr = MutableStateFlow<OcrUi?>(null)
    val ocr: StateFlow<OcrUi?> = _ocr.asStateFlow()

    fun dismissOcr() { _ocr.value = null }

    /** Extrae el texto de las imágenes seleccionadas. */
    fun ocrSelection() {
        val images = selectedElements().filterIsInstance<ImageElement>().sortedBy { it.y }
        if (images.isEmpty()) return
        runOcr {
            images.map { img ->
                repo.files.imageFile(img.file).let { f ->
                    cl.catalina.cuaderno.recognition.TextExtractor.recognizeFile(f)?.first?.let(cl.catalina.cuaderno.recognition.TextExtractor::joinLines).orEmpty()
                }
            }.filter { it.isNotBlank() }.joinToString("\n\n")
        }
    }

    /** Extrae el texto de la página: su fondo de PDF (texto propio u OCR) y sus imágenes. */
    fun ocrPage() {
        val nbState = _notebook.value
        val nb = nbState.notebook ?: return
        val page = _pageList.value.getOrNull(nbState.pageIndex) ?: return
        val images = currentHistory()?.current.orEmpty().filterIsInstance<ImageElement>().sortedBy { it.y }
        runOcr {
            val parts = ArrayList<String>()
            val pdfName = nb.sourcePdf
            val index = page.pdfPageIndex
            if (pdfName != null && index != null) {
                cl.catalina.cuaderno.pdf.PdfDocumentReader(repo.files.pdfFile(pdfName)).use { r ->
                    val own = runCatching { r.textLines(index) }.getOrDefault(emptyList())
                    if (own.isNotEmpty()) parts += own.joinToString("\n") { it.text }
                    else {
                        val bmp = r.renderThumbnail(index, (page.width * 2.5f).toInt())
                        try {
                            parts += cl.catalina.cuaderno.recognition.TextExtractor.joinLines(cl.catalina.cuaderno.recognition.TextExtractor.recognize(bmp))
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
            }
            for (img in images) {
                cl.catalina.cuaderno.recognition.TextExtractor.recognizeFile(repo.files.imageFile(img.file))?.first
                    ?.let { parts += cl.catalina.cuaderno.recognition.TextExtractor.joinLines(it) }
            }
            parts.filter { it.isNotBlank() }.joinToString("\n\n")
        }
    }

    private fun runOcr(work: suspend () -> String) {
        _ocr.value = OcrUi(busy = true)
        viewModelScope.launch {
            val text = try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { work() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("EditorViewModel", "OCR falló", e)
                ""
            }
            if (_ocr.value != null) _ocr.value = OcrUi(busy = false, text = text.trim())
        }
    }

    // ------------------------------------------------------------------ audio sincronizado (Fase 19)

    data class AudioUi(
        val recordings: List<cl.catalina.cuaderno.data.db.RecordingEntity> = emptyList(),
        val recording: Boolean = false,
        val recordStartedAt: Long = 0L,
        val selectedId: Long? = null,
        val playing: Boolean = false,
        val positionMs: Int = 0,
        val durationMs: Int = 0,
        /** Tiempo grabado hasta ahora (se actualiza mientras se graba). */
        val recordElapsedMs: Long = 0L,
    )

    private val audioCtl = cl.catalina.cuaderno.audio.AudioController(app)
    private val _audio = MutableStateFlow(AudioUi())
    val audio: StateFlow<AudioUi> = _audio.asStateFlow()
    private var audioTicker: kotlinx.coroutines.Job? = null
    private var recordingsJob: kotlinx.coroutines.Job? = null

    private fun watchRecordings(notebookId: Long) {
        recordingsJob?.cancel()
        recordingsJob = viewModelScope.launch {
            repo.recordingsFlow(notebookId).collect { list -> _audio.update { it.copy(recordings = list) } }
        }
    }

    fun startRecording() {
        if (notebookId == null || audioCtl.isRecording) return
        pauseAudio()
        if (!audioCtl.startRecording()) { showMessage("No se pudo usar el micrófono"); return }
        _audio.update { it.copy(recording = true, recordStartedAt = audioCtl.recordStartedAt) }
        startTicker()
    }

    fun stopRecording() {
        val nb = notebookId
        val result = audioCtl.stopRecording()
        _audio.update { it.copy(recording = false) }
        if (result == null) { showMessage("La grabación fue demasiado corta"); return }
        if (nb == null) return
        viewModelScope.launch { repo.addRecording(nb, result.first, result.second, result.third) }
    }

    /** Hora (ms desde 1970) del momento que suena, para resaltar los trazos; null si no suena nada. */
    fun audioClock(): Long? {
        val a = _audio.value
        if (!a.playing) return null
        val rec = a.recordings.firstOrNull { it.id == a.selectedId } ?: return null
        return rec.startedAt + audioCtl.position
    }

    fun playRecording(id: Long, fromMs: Int = -1) {
        val rec = _audio.value.recordings.firstOrNull { it.id == id } ?: return
        val start = if (fromMs >= 0) fromMs else if (_audio.value.selectedId == id) audioCtl.position else 0
        val ok = audioCtl.play(rec.file, start) { _audio.update { it.copy(playing = false) } }
        if (!ok) { showMessage("No se pudo reproducir la grabación"); return }
        _audio.update { it.copy(selectedId = id, playing = true, durationMs = audioCtl.duration) }
        startTicker()
    }

    fun pauseAudio() {
        audioCtl.pause()
        _audio.update { it.copy(playing = false) }
    }

    fun seekAudio(ms: Int) {
        audioCtl.seekTo(ms)
        _audio.update { it.copy(positionMs = ms) }
    }

    fun deleteRecording(id: Long) {
        if (_audio.value.selectedId == id) {
            audioCtl.stopPlayback()
            _audio.update { it.copy(selectedId = null, playing = false, positionMs = 0) }
        }
        viewModelScope.launch { repo.deleteRecording(id) }
    }

    /**
     * Toque con el dedo con el panel de audio abierto: si se tocó un trazo hecho durante una
     * grabación, salta a ese momento del audio. Devuelve true si se usó el toque.
     */
    fun seekToStrokeAt(px: Float, py: Float): Boolean {
        val recs = _audio.value.recordings
        if (recs.isEmpty()) return false
        val h = currentHistory() ?: return false
        val stroke = h.current.lastOrNull { it is Stroke && cl.catalina.cuaderno.editor.Geometry.elementHitBySweptCircle(it, px, py, px, py, 8f) } ?: return false
        val t = stroke.id / 1000L
        val rec = recs.firstOrNull { t >= it.startedAt && t <= it.startedAt + it.durationMs } ?: run {
            showMessage("Ese trazo no se hizo durante una grabación")
            return true
        }
        // Empieza un par de segundos antes, para oír el contexto.
        playRecording(rec.id, ((t - rec.startedAt) - 2000L).coerceAtLeast(0L).toInt())
        return true
    }

    private fun startTicker() {
        if (audioTicker?.isActive == true) return
        audioTicker = viewModelScope.launch {
            while (true) {
                val a = _audio.value
                if (!a.playing && !a.recording) break
                _audio.update {
                    it.copy(
                        positionMs = if (it.playing) audioCtl.position else it.positionMs,
                        recordElapsedMs = if (it.recording) System.currentTimeMillis() - it.recordStartedAt else 0L,
                    )
                }
                kotlinx.coroutines.delay(200)
            }
        }
    }

    private fun closeAudio() {
        if (audioCtl.isRecording) stopRecording()
        audioCtl.stopPlayback()
        recordingsJob?.cancel()
        _audio.value = AudioUi()
    }

    override fun onCleared() {
        audioCtl.release()
        super.onCleared()
    }

    // ------------------------------------------------------------------ exportar (Fase 12)

    fun exportPagePng() {
        val nbEntity = _notebook.value.notebook ?: return
        val page = pages.getOrNull(_notebook.value.pageIndex) ?: return
        val number = _notebook.value.pageIndex + 1
        runExport { exporter.pagePng(nbEntity, page, number) }
    }

    /** Exporta las páginas [from]..[to] (desde 0, incluidas) a PDF. */
    fun exportPdf(from: Int, to: Int) {
        val nbEntity = _notebook.value.notebook ?: return
        runExport {
            exporter.notebookPdf(nbEntity, from, to) { done, total -> _export.update { it.copy(done = done, total = total) } }
        }
    }

    private fun runExport(work: suspend () -> String) {
        if (_export.value.running) return
        _export.value = ExportUi(running = true)
        viewModelScope.launch {
            _export.value = try {
                ExportUi(result = "Guardado en ${work()}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                android.util.Log.e("Export", "Falló la exportación", e)
                ExportUi(error = if (e is OutOfMemoryError) "No hay memoria suficiente. Prueba con menos páginas." else "No se pudo exportar.")
            }
        }
    }

    fun dismissExport() { _export.value = ExportUi() }

    private fun selectWhenAvailable(pageId: Long) {
        val index = pages.indexOfFirst { it.id == pageId }
        if (index >= 0) showPage(index) else pendingSelectPageId = pageId
    }

    // ------------------------------------------------------------------ contenido de la página

    private fun currentHistory(): UndoHistory<List<PageElement>>? = currentPageId?.let { histories[it] }

    fun addElement(element: PageElement) {
        val h = currentHistory() ?: return
        commit(h, h.current + element)
        if (element is Stroke && _tools.value.beautifyOn(element.style.tool) && TextConversion.convertible(element)) {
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

    /** Herramienta de texto: tocar la página para escribir con el teclado. */
    fun selectText() {
        clearSelection()
        updateTools { it.copy(selection = ToolSelection.TEXT) }
    }

    fun selectTape() {
        clearSelection()
        updateTools { it.copy(selection = ToolSelection.TAPE) }
    }

    /** Post-it: tocar la página deja uno con la forma, el color y el tamaño elegidos. */
    fun selectSticky() {
        clearSelection()
        updateTools { it.copy(selection = ToolSelection.STICKY) }
    }

    fun setStickyShape(shape: cl.catalina.cuaderno.ink.model.StickyShape) = updateTools { it.copy(stickyShape = shape) }

    fun selectLaser() {
        clearSelection()
        updateTools { it.copy(selection = ToolSelection.LASER) }
    }

    fun setShapeFill(on: Boolean) = updateTools { it.copy(shapeFill = on) }

    fun setShapeFillAlpha(a: Float) = updateTools { it.copy(shapeFillAlpha = a.coerceIn(0.05f, 1f)) }

    /** Relleno de las figuras cerradas seleccionadas: si alguna tiene, se quita a todas; si no, se pone. */
    fun toggleFillSelection() {
        val shapes = selectedElements().filterIsInstance<cl.catalina.cuaderno.ink.model.ShapeElement>()
            .filter { it.kind != cl.catalina.cuaderno.ink.model.ShapeKind.LINE && it.kind != cl.catalina.cuaderno.ink.model.ShapeKind.ARROW }
        if (shapes.isEmpty()) return
        val remove = shapes.any { it.fillColor != null }
        val alpha = (_tools.value.shapeFillAlpha * 255).toInt() shl 24
        replaceElements(shapes.map { s ->
            cl.catalina.cuaderno.ink.model.ShapeElement(
                s.kind, s.geometry, s.color, s.width, s.lineStyle, s.highlighter,
                if (remove) null else alpha or (s.color and 0x00FFFFFF), s.id,
            )
        })
    }

    /** Cinta adhesiva: si alguna está tapada, se destapan todas; si no, se tapan todas. */
    fun toggleAllTapes() {
        val tapes = currentHistory()?.current?.filterIsInstance<cl.catalina.cuaderno.ink.model.TapeElement>().orEmpty()
        if (tapes.isEmpty()) {
            showMessage("Esta página no tiene cinta adhesiva")
            return
        }
        val hide = tapes.none { it.hidden }
        replaceElements(tapes.filter { it.hidden != hide }.map { it.copy(hidden = hide) })
    }

    fun setLineStyle(style: LineStyle) = updateTools { it.copy(lineStyle = style) }

    fun setShapesEnabled(enabled: Boolean) = updateTools { it.copy(shapesEnabled = enabled) }

    fun setEraserMode(mode: EraserMode) = updateTools { it.copy(eraserMode = mode) }

    fun setEraserSize(sizeDp: Float) = updateTools {
        it.copy(eraserSizeDp = sizeDp.coerceIn(ToolDefaults.eraserSizeRange))
    }

    /** Color de la línea si está elegida; si no, de la tinta (y si estaba el borrador, vuelve a la tinta). */
    fun setColor(color: Int) = updateTools { t ->
        if (t.selection == ToolSelection.SELECT) clearSelection()
        // Si el color es un favorito, esa casilla pasa a ser la más reciente (para el botón +).
        val slot = t.favorites.indexOfFirst { (it and 0xFFFFFF) == (color and 0xFFFFFF) }
        val it = if (slot >= 0) t.touchFavorite(slot) else t
        if (it.selection == ToolSelection.LINE) it.copy(line = it.line.copy(color = color))
        else if (it.selection == ToolSelection.TAPE) it.copy(tape = it.tape.copy(color = color))
        else if (it.selection == ToolSelection.STICKY) it.copy(sticky = it.sticky.copy(color = color or 0xFF000000.toInt()))
        else {
            // La tinta conserva su opacidad al cambiar de color.
            val old = it.styleOf(it.currentTool).color
            val keep = if (it.currentTool == InkTool.HIGHLIGHTER) color else (color and 0xFFFFFF) or (old and 0xFF000000.toInt())
            it.withStyle(it.currentTool, it.styleOf(it.currentTool).copy(color = keep)).copy(selection = ToolSelection.INK)
        }
    }

    /** Opacidad de la herramienta de tinta actual (20–100 %). El destacador no cambia. */
    fun setOpacity(opacity: Float) = updateTools {
        val tool = it.currentTool
        if (tool == InkTool.HIGHLIGHTER) it else {
            val st = it.styleOf(tool)
            val a = (opacity.coerceIn(MIN_OPACITY, 1f) * 255f).toInt().coerceIn(0, 255)
            it.withStyle(tool, st.copy(color = (st.color and 0xFFFFFF) or (a shl 24)))
        }
    }

    /** Botón + de Favoritos: guarda el color actual en la casilla usada hace más tiempo. */
    fun addFavorite() {
        val t = tools.value
        val color = t.activeStyle.color or 0xFF000000.toInt()
        if (t.favorites.any { (it and 0xFFFFFF) == (color and 0xFFFFFF) }) {
            showMessage("Ese color ya está en favoritos")
            return
        }
        val slot = t.leastRecentFavoriteSlot
        updateTools {
            val list = it.favorites.toMutableList().also { l -> l[slot] = color }
            it.copy(favoritesByKey = it.favoritesByKey + (it.activeKey to list)).touchFavorite(slot)
        }
    }

    fun setWidth(width: Float) = updateTools {
        if (it.selection == ToolSelection.LINE) {
            it.copy(line = it.line.copy(width = width.coerceIn(ToolDefaults.lineWidthRange)))
        } else if (it.selection == ToolSelection.TAPE) {
            it.copy(tape = it.tape.copy(width = width.coerceIn(ToolDefaults.tapeWidthRange)))
        } else if (it.selection == ToolSelection.STICKY) {
            it.copy(sticky = it.sticky.copy(width = width.coerceIn(ToolDefaults.stickySizeRange)))
        } else {
            val w = width.coerceIn(ToolDefaults.widthRange(it.currentTool))
            it.withStyle(it.currentTool, it.styleOf(it.currentTool).copy(width = w))
        }
    }

    /** Fija el color actual (de la línea o de la tinta) en la casilla de favorito [slot]. */
    fun pinFavorite(slot: Int) = updateTools {
        val color = it.activeStyle.color
        val list = it.favorites.toMutableList().also { l -> l[slot] = color or 0xFF000000.toInt() }
        it.copy(favoritesByKey = it.favoritesByKey + (it.activeKey to list)).touchFavorite(slot)
    }

    fun setNibAngle(deg: Float) = updateTools { it.copy(nibAngleDeg = deg.coerceIn(0f, 180f)) }

    fun setSmoothing(level: Int) = updateTools {
        it.copy(smoothing = level.coerceIn(0, ToolDefaults.MAX_SMOOTHING))
    }

    fun setLowLatency(on: Boolean) = updateTools { it.copy(lowLatency = on) }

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

    /** Búsqueda dentro de este cuaderno (escritura reconocida, textos y PDF), para el panel "Buscar". */
    suspend fun searchHere(query: String): List<cl.catalina.cuaderno.search.SearchResult> {
        val id = notebookId ?: return emptyList()
        return repo.search(query).filter { it.notebookId == id }
    }

    /** Va a un resultado de "Buscar" y resalta la zona encontrada. */
    fun openSearchResult(pageId: Long, query: String) {
        val id = notebookId ?: return
        open(id, pageId, query)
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
    /** Fuente que usan "Embellecer al escribir" y, de partida, "Convertir a texto" y los textos nuevos. */
    fun setTextFont(font: String) = updateTools { it.copy(textFont = font) }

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

    /**
     * Activa o desactiva "Embellecer al escribir" para la herramienta de tinta actual (cada lápiz
     * lo recuerda). Al activarlo se asegura de tener el modelo.
     */
    fun setBeautify(on: Boolean) {
        val tool = _tools.value.currentTool
        if (!on) {
            cancelBeautify()
            updateTools { it.withBeautify(tool, false) }
        } else withModel { updateTools { it.withBeautify(tool, true) } }
    }

    /** Fuente con que embellece la herramienta de tinta actual. */
    fun setBeautifyFont(font: String) {
        val tool = _tools.value.currentTool
        updateTools { it.withBeautifyFont(tool, font) }
    }

    /** En el diagnóstico de rechazo de palma: ¿el lápiz en hover deja los dedos en espera? */
    fun setHoverBlocksFingers(on: Boolean) {
        StylusInput.palmRejection.hoverBlocksFingers = on
        updateTools { it.copy(hoverBlocksFingers = on) }
    }

    /** El lápiz volvió a tocar la hoja: se posterga la conversión automática. */
    fun onInkActiveChanged(active: Boolean) {
        inkActive = active
        _writing.value = active
        if (active) beautifyJob?.cancel()
    }

    /** true mientras el lápiz está escribiendo un trazo (no se reemplaza nada en ese momento). */
    private var inkActive = false
    private val _writing = MutableStateFlow(false)
    /** Para la interfaz: se atenúa la navegación de páginas mientras se escribe. */
    val writing: StateFlow<Boolean> = _writing.asStateFlow()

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
        val tools = _tools.value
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
            // Cada línea usa la fuente de la herramienta con que se escribió.
            val font = tools.beautifyFontOf(l.strokes.first().style.tool)
            texts += TextConversion.textFor(l, best, font)
            l.strokes.mapTo(converted) { it.id }
        }
        // Solo si los trazos siguen ahí (no se borraron ni deshicieron mientras tanto).
        val present = currentHistory()?.current?.mapTo(HashSet()) { it.id } ?: return
        if (texts.isNotEmpty() && present.containsAll(converted)) replaceStrokesWithText(converted, texts)
    }

    // ------------------------------------------------------------------ imágenes (Fase 10)

    /**
     * Inserta una imagen (de la galería o del portapapeles) centrada en ([cx], [cy]), a lo más del
     * 60 % del ancho de la página, y la deja seleccionada para moverla o cambiar su tamaño.
     */
    fun insertImage(uri: android.net.Uri, cx: Float, cy: Float) {
        val pageId = currentPageId ?: return
        viewModelScope.launch {
            val img = try {
                repo.files.importImage(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _recognition.update { it.copy(message = "No se pudo leer la imagen") }
                return@launch
            }
            ImageCache.put(img.name, img.bitmap)
            if (currentPageId != pageId) return@launch // se cambió de página mientras se copiaba
            val h = currentHistory() ?: return@launch
            val nb = _notebook.value
            val s = minOf(nb.pageWidth * 0.6f / img.bitmap.width, nb.pageHeight * 0.5f / img.bitmap.height, 1f)
            val w = img.bitmap.width * s
            val hgt = img.bitmap.height * s
            val e = ImageElement(
                file = img.name,
                x = (cx - w / 2f).coerceIn(0f, (nb.pageWidth - w).coerceAtLeast(0f)),
                y = (cy - hgt / 2f).coerceIn(0f, (nb.pageHeight - hgt).coerceAtLeast(0f)),
                width = w,
                height = hgt,
            )
            commit(h, h.current + e)
            _selection.value = setOf(e.id)
            if (_tools.value.selection != ToolSelection.SELECT) updateTools { it.copy(selection = ToolSelection.SELECT) }
        }
    }

    fun showMessage(text: String) = _recognition.update { it.copy(message = text) }

    // ------------------------------------------------------------------ bloques de texto

    /**
     * Crea un bloque de texto escrito con el teclado, con su primera línea centrada en el punto
     * tocado (coordenadas de página). Un paso de deshacer.
     */
    fun addText(px: Float, py: Float, text: String, font: String, size: Float, color: Int) {
        if (text.isBlank()) return
        val h = currentHistory() ?: return
        val nb = _notebook.value
        val t = TextElement(
            text = text.trimEnd(), font = font, size = size, color = color,
            x = px.coerceIn(0f, nb.pageWidth), y = (py - size * 0.65f).coerceIn(0f, nb.pageHeight),
        )
        updateTools { it.copy(textFont = font) }
        commit(h, h.current + t)
    }

    /** Color con el que empieza un texto nuevo: el de la herramienta de tinta actual. */
    val newTextColor: Int get() = _tools.value.styleOf(_tools.value.currentTool).color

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
        /** Opacidad mínima de la tinta (como el slider del diseño: 20–100 %). */
        const val MIN_OPACITY = 0.2f
        /** Tiempo sin escribir antes de embellecer lo escrito. */
        const val BEAUTIFY_DELAY_MS = 1500L
        const val NEWLINE = "\n"
        /** Desplazamiento (pt) de una copia duplicada o pegada sobre el original. */
        const val PASTE_OFFSET = 16f
    }
}
