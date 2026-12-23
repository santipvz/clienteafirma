package es.gob.afirma.standalone.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import es.gob.afirma.core.AOCancelledOperationException
import es.gob.afirma.standalone.configurator.common.PreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger

enum class Step { Home, Document, Editor, Placement, Certificate, Signing, Done }

/** Whole UI state. Screens read it; actions run the slow parts off the UI thread. */
class AppState(private val scope: CoroutineScope) {

    var step by mutableStateOf(Step.Home)
    var busy by mutableStateOf<String?>(null)
    var error by mutableStateOf<Pair<String, String>?>(null)

    var doc by mutableStateOf<LoadedDocument?>(null)
    var edits by mutableStateOf<List<PdfTextEdit>>(emptyList())
    private var nextEditId = 1L

    // Undo / redo snapshots of the PDF text boxes
    private var undoStack by mutableStateOf<List<List<PdfTextEdit>>>(emptyList())
    private var redoStack by mutableStateOf<List<List<PdfTextEdit>>>(emptyList())
    private var lastUndoKey: String? = null
    private var lastUndoAt = 0L
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    var recentFiles by mutableStateOf(loadRecent())

    var visibleEnabled by mutableStateOf(PreferencesManager.getBoolean(PreferencesManager.PREFERENCE_PADES_VISIBLE))
    var certificationLevel by mutableStateOf(0)
    var visible by mutableStateOf<VisibleSignature?>(null)

    var certs by mutableStateOf<List<CertOption>?>(null)
    var certsError by mutableStateOf<String?>(null)
    var selectedCert by mutableStateOf<CertOption?>(null)

    var output by mutableStateOf<File?>(null)
    var progress by mutableStateOf("")
    var result by mutableStateOf<SignResult?>(null)

    val steps: List<Pair<Step, String>> get() = buildList {
        add(Step.Document to "Documento")
        if (doc?.isPdf == true && visibleEnabled) add(Step.Placement to "Firma visible")
        add(Step.Certificate to "Certificado")
        add(Step.Done to "Resultado")
    }

    fun openFile(file: File) {
        error = null
        busy = "Analizando ${file.name}"
        scope.launch {
            try {
                val d = withContext(Dispatchers.IO) { Engine.load(file) }
                doc = d
                edits = d.embeddedEdits.orEmpty()
                nextEditId = (edits.maxOfOrNull { it.id } ?: 0L) + 1L
                undoStack = emptyList()
                redoStack = emptyList()
                lastUndoKey = null
                visible = null
                result = null
                output = Engine.defaultOutput(d)
                rememberRecent(file)
                step = Step.Document
            } catch (e: Exception) {
                LOGGER.log(Level.WARNING, "No se pudo cargar el fichero", e)
                error = "No se ha podido abrir el fichero" to (e.message ?: e.toString())
            } finally {
                busy = null
            }
        }
    }

    fun continueFromDocument() {
        step = if (doc?.isPdf == true && visibleEnabled) Step.Placement else Step.Certificate
        if (step == Step.Certificate) loadCerts()
    }

    fun openEditor() {
        if (doc?.isPdf == true) step = Step.Editor
    }

    /* ---------- PDF text edits ---------- */

    fun recordEdit(coalesceKey: String? = null) {
        val now = System.currentTimeMillis()
        if (coalesceKey != null && coalesceKey == lastUndoKey && now - lastUndoAt < 900L) {
            lastUndoAt = now
            return
        }
        undoStack = (undoStack + listOf(edits)).takeLast(60)
        redoStack = emptyList()
        lastUndoKey = coalesceKey
        lastUndoAt = now
    }

    /** Call once at the start of a drag/resize so the whole gesture is one undo step. */
    fun beginEditGesture() {
        lastUndoKey = null
        recordEdit()
    }

    fun undoEdit() {
        val prev = undoStack.lastOrNull() ?: return
        redoStack = redoStack + listOf(edits)
        undoStack = undoStack.dropLast(1)
        edits = prev
        lastUndoKey = null
    }

    fun redoEdit() {
        val next = redoStack.lastOrNull() ?: return
        undoStack = undoStack + listOf(edits)
        redoStack = redoStack.dropLast(1)
        edits = next
        lastUndoKey = null
    }

    fun addEdit(page: Int, x: Float, y: Float, width: Float): Long {
        recordEdit()
        val id = nextEditId++
        edits = edits + PdfTextEdit(id, page, x, y, width, "", 12, "black", PdfEditor.FONT_HELVETICA)
        return id
    }

    fun updateEdit(edit: PdfTextEdit, coalesceKey: String? = null) {
        recordEdit(coalesceKey)
        edits = edits.map { if (it.id == edit.id) edit else it }
    }

    fun moveEdit(id: Long, dx: Float, dy: Float) {
        edits = edits.map { e ->
            if (e.id != id) {
                e
            } else {
                val nx = (e.x + dx).coerceIn(0f, (1f - e.width).coerceAtLeast(0f))
                val ny = (e.y + dy).coerceIn(0f, 0.98f)
                e.copy(x = nx, y = ny)
            }
        }
    }

    fun resizeEdit(id: Long, newWidth: Float) {
        edits = edits.map { e ->
            if (e.id == id) e.copy(width = newWidth.coerceIn(0.1f, 0.95f)) else e
        }
    }

    fun removeEdit(id: Long) {
        recordEdit()
        edits = edits.filterNot { it.id == id }
    }

    fun clearEdits() {
        if (edits.isNotEmpty()) recordEdit()
        edits = emptyList()
    }

    fun duplicateEdit(id: Long): Long? {
        val src = edits.firstOrNull { it.id == id } ?: return null
        recordEdit()
        val copyId = nextEditId++
        val copy = src.copy(id = copyId, y = (src.y + 0.04f).coerceAtMost(0.94f))
        edits = edits + copy
        return copyId
    }

    /**
     * When an edited copy is saved over the open document, reload it so the recovered edit
     * metadata (and thumbnail) match the file on disk.
     */
    suspend fun refreshAfterInPlaceSave(target: File) {
        val current = doc ?: return
        if (current.file.canonicalFile != target.canonicalFile) return
        runCatching { withContext(Dispatchers.IO) { Engine.load(target) } }.onSuccess { loaded ->
            doc = loaded
            nextEditId = maxOf(nextEditId, (loaded.embeddedEdits?.maxOfOrNull { it.id } ?: 0L) + 1L)
        }
    }

    /* ---------- Visible signature ---------- */

    fun lastVisibleLayout(): Pair<Int, FloatArray>? {
        val rect = PreferencesManager.get(KEY_VISIBLE_RECT)?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
        val page = PreferencesManager.get(KEY_VISIBLE_PAGE)?.toIntOrNull()
        if (rect == null || rect.size != 4 || page == null) return null
        return page to rect.toFloatArray()
    }

    fun rememberVisibleLayout(page: Int, rect: FloatArray) {
        runCatching {
            PreferencesManager.put(KEY_VISIBLE_PAGE, page.toString())
            PreferencesManager.put(KEY_VISIBLE_RECT, rect.joinToString(",") { it.toString() })
            PreferencesManager.flush()
        }
    }

    fun confirmPlacement(v: VisibleSignature) {
        visible = v
        runCatching {
            PreferencesManager.put(PreferencesManager.PREFERENCE_PDF_SIGN_LAYER2TEXT, v.text)
            PreferencesManager.put(PreferencesManager.PREFERENCE_PDF_SIGN_LAYER2FONTSIZE, v.fontSize.toString())
            PreferencesManager.put(PreferencesManager.PREFERENCE_PDF_SIGN_LAYER2FONTCOLOR, v.fontColor)
            if (v.rubricPath != null) {
                PreferencesManager.put(PreferencesManager.PREFERENCE_PDF_SIGN_IMAGE, v.rubricPath)
            } else {
                PreferencesManager.remove(PreferencesManager.PREFERENCE_PDF_SIGN_IMAGE)
            }
            PreferencesManager.flush()
        }
        step = Step.Certificate
        loadCerts()
    }

    /* ---------- Certificates ---------- */

    fun loadCerts(force: Boolean = false) {
        if (certs != null && !force) return
        certs = null
        certsError = null
        scope.launch {
            try {
                val list = withContext(Dispatchers.IO) { Engine.certificates(force) }
                certs = list
                val lastAlias = PreferencesManager.get(KEY_LAST_CERT)
                if (selectedCert == null || list.none { it.bean.alias == selectedCert?.bean?.alias }) {
                    selectedCert = list.firstOrNull { it.bean.alias == lastAlias && !it.expired && it.canSign }
                        ?: list.firstOrNull { !it.expired && it.canSign }
                }
            } catch (e: AOCancelledOperationException) {
                certsError = "Se canceló el acceso al almacén de certificados."
            } catch (e: Exception) {
                LOGGER.log(Level.WARNING, "No se pudo cargar el almacen", e)
                certsError = e.message ?: e.toString()
            }
        }
    }

    fun selectCert(c: CertOption) {
        if (c.expired) return
        selectedCert = c
        runCatching {
            PreferencesManager.put(KEY_LAST_CERT, c.bean.alias)
            PreferencesManager.flush()
        }
    }

    fun sign() {
        val d = doc ?: return
        val c = selectedCert ?: return
        val out = output ?: Engine.defaultOutput(d)
        step = Step.Signing
        progress = "Preparando la firma"
        scope.launch {
            try {
                // Reload the configuration so a previous attempt never leaks parameters into this one
                val fresh = withContext(Dispatchers.IO) { Engine.load(d.file) }
                doc = fresh
                result = withContext(Dispatchers.IO) {
                    Engine.sign(fresh, c, if (visibleEnabled && fresh.isPdf) visible else null, certificationLevel, out, edits, DialogHost) {
                        progress = it
                    }
                }
                step = Step.Done
            } catch (e: AOCancelledOperationException) {
                step = Step.Certificate
            } catch (e: Exception) {
                LOGGER.log(Level.SEVERE, "Error al firmar", e)
                step = Step.Certificate
                error = "No se ha podido firmar el documento" to (e.message ?: e.toString())
            }
        }
    }

    fun back() {
        step = when (step) {
            Step.Editor -> Step.Document
            Step.Placement -> Step.Document
            Step.Certificate -> if (doc?.isPdf == true && visibleEnabled) Step.Placement else Step.Document
            Step.Document -> Step.Home
            else -> Step.Home
        }
    }

    fun reset() {
        doc = null
        edits = emptyList()
        nextEditId = 1L
        undoStack = emptyList()
        redoStack = emptyList()
        lastUndoKey = null
        visible = null
        result = null
        error = null
        step = Step.Home
    }

    private fun loadRecent(): List<File> = runCatching {
        PreferencesManager.get(KEY_RECENT)
            ?.split('\n')
            ?.map { File(it.trim()) }
            ?.filter { it.isFile }
            ?.take(6)
            ?: emptyList()
    }.getOrDefault(emptyList())

    private fun rememberRecent(file: File) {
        val updated = (listOf(file) + recentFiles.filter { it.absolutePath != file.absolutePath }).take(6)
        recentFiles = updated
        runCatching {
            PreferencesManager.put(KEY_RECENT, updated.joinToString("\n") { it.absolutePath })
            PreferencesManager.flush()
        }
    }

    companion object {
        private val LOGGER: Logger = Logger.getLogger("es.gob.afirma")
        private const val KEY_RECENT = "composeRecentFiles"
        private const val KEY_LAST_CERT = "composeLastCertAlias"
        private const val KEY_VISIBLE_RECT = "composeVisibleRect"
        private const val KEY_VISIBLE_PAGE = "composeVisiblePage"
    }
}
