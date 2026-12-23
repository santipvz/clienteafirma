package es.gob.afirma.standalone.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private fun editorFontFamily(family: Int): FontFamily = when (family) {
    PdfEditor.FONT_COURIER -> FontFamily.Monospace
    PdfEditor.FONT_TIMES -> FontFamily.Serif
    else -> FontFamily.SansSerif
}

@Composable
fun PdfEditorScreen(state: AppState, pickSave: (File) -> File?) {
    val d = state.doc ?: return
    if (!d.isPdf || d.pageCount == 0) return
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(0) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var placing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var savedName by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var zoom by remember { mutableStateOf(1f) }
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    val image by produceState<ImageBitmap?>(null, page) {
        value = withContext(Dispatchers.IO) {
            runCatching { Engine.renderPage(d.file, page, 110f).toComposeImageBitmap() }.getOrNull()
        }
    }
    val pageSize = d.pageSizes.getOrElse(page) { 595f to 842f }
    val selected = state.edits.firstOrNull { it.id == selectedId }
    val focus = remember { FocusRequester() }
    val density = LocalDensity.current

    LaunchedEffect(selectedId) {
        if (selectedId != null) runCatching { focus.requestFocus() }
    }
    LaunchedEffect(state.edits) {
        if (selectedId != null && state.edits.none { it.id == selectedId }) selectedId = null
    }

    fun clearSaved() {
        savedName = null
        saveError = null
    }

    Row(
        Modifier.fillMaxSize().onPreviewKeyEvent { ev ->
            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when {
                ev.isCtrlPressed && ev.key == Key.Z && !ev.isShiftPressed -> {
                    if (state.canUndo) { state.undoEdit(); clearSaved(); true } else false
                }
                ev.isCtrlPressed && (ev.key == Key.Y || (ev.key == Key.Z && ev.isShiftPressed)) -> {
                    if (state.canRedo) { state.redoEdit(); clearSaved(); true } else false
                }
                ev.key == Key.Escape && placing -> { placing = false; true }
                else -> false
            }
        }
    ) {
        // Page canvas
        Column(Modifier.weight(1f).fillMaxHeight().background(g.surfaceAlt.copy(alpha = 0.55f)).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("", {
                    page = (page - 1).coerceAtLeast(0)
                    selectedId = null; placing = false
                }, BtnKind.Secondary, enabled = page > 0, icon = Icon.Back)
                Text("Página ${page + 1} de ${d.pageCount}", style = MaterialTheme.typography.labelLarge, color = g.ink, modifier = Modifier.widthIn(min = 116.dp))
                Btn("", {
                    page = (page + 1).coerceAtMost(d.pageCount - 1)
                    selectedId = null; placing = false
                }, BtnKind.Secondary, enabled = page < d.pageCount - 1, icon = Icon.Chevron)
                HSpace(8.dp)
                Btn("", { zoom = (zoom - 0.15f).coerceAtLeast(0.6f) }, BtnKind.Secondary, enabled = zoom > 0.6f, icon = Icon.Minus)
                Text("${(zoom * 100).roundToInt()} %", style = MaterialTheme.typography.labelLarge, color = g.ink, textAlign = TextAlign.Center, modifier = Modifier.width(58.dp))
                Btn("", { zoom = (zoom + 0.15f).coerceAtMost(2.5f) }, BtnKind.Secondary, enabled = zoom < 2.5f, icon = Icon.Plus)
                if (zoom != 1f) Btn("Ajustar", { zoom = 1f }, BtnKind.Ghost)
            }
            VSpace(8.dp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("", { if (state.canUndo) { state.undoEdit(); clearSaved() } }, BtnKind.Ghost, enabled = state.canUndo, icon = Icon.Undo)
                Btn("", { if (state.canRedo) { state.redoEdit(); clearSaved() } }, BtnKind.Ghost, enabled = state.canRedo, icon = Icon.Redo)
                Text(
                    if (placing) "Haz clic en la página para colocar el texto"
                    else "Arrastra para mover; usa la esquina para cambiar el ancho",
                    style = MaterialTheme.typography.bodySmall, color = g.inkMuted,
                )
            }
            VSpace(10.dp)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val aspect = pageSize.first / pageSize.second
                val baseW = minOf(maxWidth.value - 24f, (maxHeight.value - 24f) * aspect).coerceAtLeast(120f)
                val boxW = baseW * zoom
                val boxH = boxW / aspect
                val contentW = maxOf(maxWidth.value, boxW + 32f)
                val contentH = maxOf(maxHeight.value, boxH + 32f)
                Box(Modifier.fillMaxSize().verticalScroll(vScroll).horizontalScroll(hScroll)) {
                    Box(Modifier.size(contentW.dp, contentH.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(boxW.dp, boxH.dp).shadow(16.dp, RoundedCornerShape(4.dp)).background(Color.White)) {
                            image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                            // Background: places a new text box or clears the selection
                            Box(
                                Modifier.fillMaxSize()
                                    .pointerHoverIcon(if (placing) PointerIcon.Crosshair else PointerIcon.Default)
                                    .pointerInput(placing, boxW, boxH, page) {
                                        detectTapGestures { o ->
                                            if (placing) {
                                                val widthFrac = 0.28f
                                                val x = (o.x / size.width).coerceIn(0f, (1f - widthFrac).coerceAtLeast(0f))
                                                val y = (o.y / size.height).coerceIn(0f, 0.98f)
                                                selectedId = state.addEdit(page, x, y, widthFrac)
                                                placing = false
                                                clearSaved()
                                            } else {
                                                val fx = o.x / size.width
                                                val fy = o.y / size.height
                                                val hit = state.edits.any {
                                                    it.page == page && fx >= it.x && fx <= it.x + it.width && fy >= it.y && fy <= it.y + 0.1f
                                                }
                                                if (!hit) selectedId = null
                                            }
                                        }
                                    }
                            )
                            // Text boxes
                            state.edits.filter { it.page == page }.forEach { e ->
                                val isSelected = e.id == selectedId
                                val scale = boxW / pageSize.first
                                val fontPx = with(density) { (e.fontSize * scale).dp.toSp() }
                                Box(
                                    Modifier.offset((e.x * boxW).dp, (e.y * boxH).dp).width((e.width * boxW).dp)
                                        .background(if (isSelected) g.primary.copy(alpha = 0.07f) else Color.Transparent)
                                        .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) g.primary else Color(0x55000000))
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .pointerInput(e.id, boxW, boxH) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    selectedId = e.id
                                                    state.beginEditGesture()
                                                },
                                                onDrag = { change, drag ->
                                                    change.consume()
                                                    state.moveEdit(e.id, drag.x / boxW, drag.y / boxH)
                                                    clearSaved()
                                                },
                                            )
                                        }
                                        .clickable { selectedId = e.id }
                                        .padding(2.dp)
                                ) {
                                    Text(
                                        e.text.ifEmpty { "Escribe el texto" },
                                        color = if (e.text.isEmpty()) g.inkFaint else pdfColor(e.color),
                                        style = TextStyle(
                                            fontSize = fontPx,
                                            lineHeight = fontPx * 1.2f,
                                            fontFamily = editorFontFamily(e.fontFamily),
                                        ),
                                    )
                                    if (isSelected) {
                                        Box(
                                            Modifier.align(Alignment.BottomEnd).offset(7.dp, 7.dp).size(16.dp)
                                                .clip(CircleShape).background(g.accent)
                                                .border(2.dp, Color.White, CircleShape)
                                                .pointerHoverIcon(PointerIcon.Hand)
                                                .pointerInput(e.id, boxW) {
                                                    detectDragGestures(
                                                        onDragStart = { state.beginEditGesture() },
                                                        onDrag = { change, drag ->
                                                            change.consume()
                                                            state.resizeEdit(e.id, e.width + drag.x / boxW)
                                                            clearSaved()
                                                        },
                                                    )
                                                }
                                        )
                                    }
                                }
                            }
                            if (state.edits.none { it.page == page } && !placing) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        "Pulsa «Añadir texto» y haz clic aquí",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0x66000000),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Side panel
        Column(Modifier.width(380.dp).fillMaxHeight().background(g.surface).padding(24.dp).verticalScroll(rememberScrollState())) {
            Eyebrow("Editar PDF")
            VSpace(8.dp)
            Text("Rellenar con texto", style = MaterialTheme.typography.headlineSmall, color = g.ink)
            VSpace(6.dp)
            Text(
                "Añade cuadros de texto sobre el documento para escribir nombres, DNI u otros datos antes de firmarlo.",
                style = MaterialTheme.typography.bodySmall, color = g.inkMuted,
            )
            if (d.alreadySigned) {
                VSpace(10.dp)
                Badge("PDF ya firmado: los cambios invalidarán las firmas", g.warning, g.warningBg, Icon.Alert)
            }
            VSpace(16.dp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (placing) {
                    Btn("Cancelar colocación", { placing = false }, BtnKind.Secondary, icon = Icon.Close)
                } else {
                    Btn("Añadir texto", { placing = true; selectedId = null }, icon = Icon.Plus)
                }
                Btn("", { if (state.canUndo) { state.undoEdit(); clearSaved() } }, BtnKind.Secondary, enabled = state.canUndo, icon = Icon.Undo)
                Btn("", { if (state.canRedo) { state.redoEdit(); clearSaved() } }, BtnKind.Secondary, enabled = state.canRedo, icon = Icon.Redo)
            }
            if (placing) {
                VSpace(8.dp)
                Badge("Haz clic en la página donde quieras el texto", g.ink, g.surfaceAlt, Icon.Plus)
            }

            if (selected != null) {
                VSpace(20.dp)
                Divider()
                VSpace(16.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Texto", style = MaterialTheme.typography.labelMedium, color = g.inkMuted, modifier = Modifier.weight(1f))
                    Text("Página ${selected.page + 1}", style = MaterialTheme.typography.bodySmall, color = g.inkFaint)
                }
                VSpace(6.dp)
                BasicTextField(
                    selected.text,
                    {
                        state.updateEdit(selected.copy(text = it), coalesceKey = "text-${selected.id}")
                        clearSaved()
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = g.ink),
                    cursorBrush = SolidColor(g.primary),
                    modifier = Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(12.dp)).background(g.canvas)
                        .border(1.dp, g.lineStrong, RoundedCornerShape(12.dp)).padding(12.dp)
                        .focusRequester(focus),
                )
                VSpace(18.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tamaño de letra", style = MaterialTheme.typography.labelMedium, color = g.inkMuted, modifier = Modifier.weight(1f))
                    Btn("", { state.updateEdit(selected.copy(fontSize = (selected.fontSize - 1).coerceAtLeast(6))); clearSaved() }, BtnKind.Secondary, enabled = selected.fontSize > 6, icon = Icon.Minus)
                    Text("${selected.fontSize} pt", style = MaterialTheme.typography.labelLarge, color = g.ink, textAlign = TextAlign.Center, modifier = Modifier.width(64.dp))
                    Btn("", { state.updateEdit(selected.copy(fontSize = (selected.fontSize + 1).coerceAtMost(72))); clearSaved() }, BtnKind.Secondary, enabled = selected.fontSize < 72, icon = Icon.Plus)
                }
                VSpace(18.dp)
                Text("Tipografía", style = MaterialTheme.typography.labelMedium, color = g.inkMuted)
                VSpace(8.dp)
                Segmented(
                    listOf(PdfEditor.FONT_HELVETICA to "Helvetica", PdfEditor.FONT_TIMES to "Times", PdfEditor.FONT_COURIER to "Courier"),
                    selected.fontFamily,
                ) { state.updateEdit(selected.copy(fontFamily = it)); clearSaved() }
                VSpace(18.dp)
                Text("Color", style = MaterialTheme.typography.labelMedium, color = g.inkMuted)
                VSpace(8.dp)
                Segmented(
                    listOf("black" to "Negro", "darkGray" to "Gris", "blue" to "Azul", "red" to "Rojo"),
                    selected.color,
                ) { state.updateEdit(selected.copy(color = it)); clearSaved() }
                VSpace(18.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ancho", style = MaterialTheme.typography.labelMedium, color = g.inkMuted, modifier = Modifier.weight(1f))
                    Btn("", { state.updateEdit(selected.copy(width = (selected.width - 0.04f).coerceAtLeast(0.1f))); clearSaved() }, BtnKind.Secondary, enabled = selected.width > 0.1f, icon = Icon.Minus)
                    Text("${(selected.width * pageSize.first).toInt()} pt", style = MaterialTheme.typography.labelLarge, color = g.ink, textAlign = TextAlign.Center, modifier = Modifier.width(64.dp))
                    Btn("", { state.updateEdit(selected.copy(width = (selected.width + 0.04f).coerceAtMost(0.95f))); clearSaved() }, BtnKind.Secondary, enabled = selected.width < 0.95f, icon = Icon.Plus)
                }
                VSpace(16.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("Duplicar", {
                        state.duplicateEdit(selected.id)?.let { selectedId = it }
                        clearSaved()
                    }, BtnKind.Secondary, icon = Icon.Copy)
                    Btn("Eliminar", {
                        state.removeEdit(selected.id)
                        selectedId = null
                        clearSaved()
                    }, BtnKind.Secondary, icon = Icon.Close)
                }
            }

            if (state.edits.isNotEmpty()) {
                VSpace(20.dp)
                Divider()
                VSpace(14.dp)
                Text("Textos añadidos (${state.edits.size})", style = MaterialTheme.typography.labelMedium, color = g.inkMuted)
                VSpace(6.dp)
                state.edits.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(if (e.id == selectedId) g.surfaceAlt else Color.Transparent)
                            .clickable {
                                page = e.page; selectedId = e.id; placing = false
                                clearSaved()
                            }
                            .pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Pág. ${e.page + 1}", style = MaterialTheme.typography.labelMedium, color = g.inkFaint)
                        HSpace(10.dp)
                        Text(
                            e.text.ifBlank { "(vacío)" },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (e.text.isBlank()) g.inkFaint else g.ink,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            VSpace(20.dp)
            Divider()
            VSpace(16.dp)
            Text(
                "La copia guarda también los cuadros de texto para poder modificarlos al reabrirla.",
                style = MaterialTheme.typography.bodySmall, color = g.inkMuted,
            )
            VSpace(8.dp)
            Btn(
                if (saving) "Guardando copia…" else "Guardar copia del PDF",
                {
                    val target = pickSave(Engine.defaultEditedOutput(d))
                    if (target != null) {
                        saving = true; saveError = null; savedName = null
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { PdfEditor.applyToFile(d.file, state.edits, target) }
                                state.refreshAfterInPlaceSave(target)
                                savedName = target.name
                            } catch (e: Exception) {
                                saveError = e.message ?: e.toString()
                            } finally {
                                saving = false
                            }
                        }
                    }
                },
                BtnKind.Secondary,
                enabled = (state.edits.isNotEmpty() || d.embeddedEdits != null) && !saving,
                icon = Icon.Doc,
            )
            savedName?.let {
                VSpace(8.dp)
                Badge("Copia guardada: $it (textos reeditables)", g.success, g.successBg, Icon.Check)
            }
            saveError?.let {
                VSpace(8.dp)
                Badge(it, g.error, g.errorBg, Icon.Alert)
            }

            VSpace(24.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn("Atrás", { state.back() }, BtnKind.Secondary, icon = Icon.Back)
                Box(Modifier.weight(1f))
                Btn("Continuar", { state.continueFromDocument() }, trailing = Icon.Chevron)
            }
        }
    }
}
