package es.gob.afirma.standalone.compose

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.math.roundToInt

private val DATE = SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("es-ES"))
private val DATE_TIME = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.forLanguageTag("es-ES"))

private fun humanSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}

/* ================================ Root ================================ */

@Composable
fun AppRoot(state: AppState, pickFile: () -> File?, pickSave: (File) -> File?, pickImage: () -> File?, dropHover: Boolean) {
    Box(Modifier.fillMaxSize().background(g.canvas)) {
        Row(Modifier.fillMaxSize()) {
            Sidebar(state)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(
                    state.step,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 24 }) togetherWith fadeOut(tween(120))
                    },
                ) { step ->
                    when (step) {
                        Step.Home -> HomeScreen(state, pickFile, dropHover)
                        Step.Document -> DocumentScreen(state, pickSave)
                        Step.Editor -> PdfEditorScreen(state, pickSave)
                        Step.Placement -> PlacementScreen(state, pickImage)
                        Step.Certificate -> CertificateScreen(state)
                        Step.Signing -> SigningScreen(state)
                        Step.Done -> DoneScreen(state)
                    }
                }
            }
        }
        state.error?.let { (title, detail) -> ErrorToast(title, detail) { state.error = null } }
        state.busy?.let { BusyOverlay(it) }
        DialogLayer()
    }
}

@Composable
private fun Sidebar(state: AppState) {
    Column(
        Modifier.width(252.dp).fillMaxHeight()
            .background(Brush.verticalGradient(listOf(g.sidebarTop, g.sidebarBottom)))
            .padding(horizontal = 22.dp, vertical = 26.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(g.accent), contentAlignment = Alignment.Center) {
                Ico(Icon.Pen, g.onAccent, 21.dp, 2.1f)
            }
            HSpace(12.dp)
            Column {
                Text("AutoFirma", style = MaterialTheme.typography.titleLarge, color = g.sidebarInk)
                Text("espacio personal", style = MaterialTheme.typography.labelSmall, color = g.sidebarMuted)
            }
        }
        VSpace(34.dp)
        if (state.step == Step.Home) {
            Text(
                "Firma, rellena y revisa tus documentos sin salir de tu equipo.",
                style = MaterialTheme.typography.bodyMedium, color = g.sidebarMuted,
            )
            VSpace(24.dp)
            SidebarBullet(Icon.Shield, "Firma local", "Sin subir archivos")
            SidebarBullet(Icon.Text, "Editor PDF", "Textos reeditables")
            SidebarBullet(Icon.Key, "Certificados", "DNIe, tarjetas y .p12")
        } else {
            SidebarSteps(state)
            state.doc?.let { d ->
                VSpace(24.dp)
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                        .padding(14.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Ico(Icon.Doc, g.accent, 16.dp)
                            HSpace(8.dp)
                            Text("DOCUMENTO", style = MaterialTheme.typography.labelSmall, color = g.sidebarMuted)
                        }
                        VSpace(8.dp)
                        Text(d.file.name, style = MaterialTheme.typography.titleSmall, color = g.sidebarInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        VSpace(4.dp)
                        val info = buildString {
                            if (d.isPdf && d.pageCount > 0) append("${d.pageCount} pág. · ")
                            append(humanSize(d.sizeBytes))
                        }
                        Text(info, style = MaterialTheme.typography.bodySmall, color = g.sidebarMuted)
                    }
                }
            }
        }
        Box(Modifier.weight(1f))
        if (state.step != Step.Home && state.step != Step.Signing) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f))
                    .clickable { state.reset() }.pointerHoverIcon(PointerIcon.Hand)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ico(Icon.Plus, g.sidebarInk, 17.dp)
                HSpace(8.dp)
                Text("Nuevo documento", style = MaterialTheme.typography.labelLarge, color = g.sidebarInk)
            }
            VSpace(18.dp)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
        VSpace(14.dp)
        Text("100 % local\nTus documentos no salen del equipo.", style = MaterialTheme.typography.bodySmall, color = g.sidebarMuted)
    }
}

@Composable
private fun SidebarBullet(icon: Icon, title: String, text: String) {
    Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            Ico(icon, g.sidebarInk, 15.dp)
        }
        HSpace(10.dp)
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = g.sidebarInk)
            Text(text, style = MaterialTheme.typography.bodySmall, color = g.sidebarMuted)
        }
    }
}

@Composable
private fun SidebarSteps(state: AppState) {
    val steps = state.steps
    val current = if (state.step == Step.Editor) Step.Document else state.step
    val currentIndex = steps.indexOfFirst { it.first == current }.let { if (state.step == Step.Signing) steps.size - 1 else it }
    Text("PROGRESO", style = MaterialTheme.typography.labelSmall, color = g.sidebarMuted)
    VSpace(14.dp)
    steps.forEachIndexed { i, (_, label) ->
        val done = i < currentIndex
        val active = i == currentIndex
        Row(verticalAlignment = Alignment.Top) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape)
                        .background(if (active) g.accent else if (done) g.sidebarActive else Color.Transparent)
                        .border(1.dp, if (active) g.accent else if (done) g.sidebarActive else g.sidebarMuted.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) Ico(Icon.Check, g.sidebarInk, 13.dp, 2.4f)
                    else Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = if (active) g.onAccent else g.sidebarMuted)
                }
                if (i < steps.size - 1) Box(Modifier.width(2.dp).height(30.dp).background(Color.White.copy(alpha = 0.14f)))
            }
            HSpace(12.dp)
            Column(Modifier.padding(top = 3.dp)) {
                Text(label, style = MaterialTheme.typography.titleSmall, color = if (active) g.sidebarInk else g.sidebarMuted)
                if (active) {
                    VSpace(2.dp)
                    Text("en curso", style = MaterialTheme.typography.bodySmall, color = g.accent)
                }
            }
        }
    }
}

/* ================================ Home ================================ */

@Composable
private fun HomeScreen(state: AppState, pickFile: () -> File?, dropHover: Boolean) {
    var legalOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 38.dp, vertical = 34.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(34.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(
                    Modifier.clip(RoundedCornerShape(999.dp)).background(g.primary.copy(alpha = 0.10f)).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(g.accent))
                    HSpace(8.dp)
                    Text("Firma local y privada", style = MaterialTheme.typography.labelMedium, color = g.primary)
                }
                VSpace(18.dp)
                Text("Firma y rellena\ntus documentos.", style = MaterialTheme.typography.displaySmall, color = g.ink)
                VSpace(14.dp)
                Text(
                    "PDF, facturas electrónicas, documentos de Office o cualquier otro fichero. La firma se hace en tu equipo: el documento no sale de él.",
                    style = MaterialTheme.typography.bodyLarge, color = g.inkMuted,
                )
                VSpace(26.dp)
                HomeBullet(Icon.Shield, "Validez legal", "Firmas PAdES, CAdES y XAdES reconocidas por la Administración.")
                VSpace(14.dp)
                HomeBullet(Icon.Pen, "Firma visible", "Texto y rúbrica dibujada, cada uno en su espacio.")
                VSpace(14.dp)
                HomeBullet(Icon.Text, "Rellena el PDF", "Cuadros de texto reeditables que se guardan con la copia.")
            }
            Box(Modifier.weight(1.05f).height(420.dp)) {
                DropZone(Modifier.fillMaxSize(), dropHover) { pickFile()?.let(state::openFile) }
            }
        }
        VSpace(28.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            FeatureCard(Modifier.weight(1f), Icon.Text, "Editar PDF", "Añade, mueve y redimensiona textos antes de firmar.", g.primary)
            FeatureCard(Modifier.weight(1f), Icon.Pen, "Firma visible", "Elige página y recuadro con vista previa en vivo.", g.accent)
            FeatureCard(Modifier.weight(1f), Icon.Key, "Tus certificados", "DNIe, tarjetas, Firefox o un fichero .p12.", g.success)
        }
        if (state.recentFiles.isNotEmpty()) {
            VSpace(24.dp)
            RecentFiles(state)
        }
        VSpace(22.dp)
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).clickable { legalOpen = !legalOpen }.pointerHoverIcon(PointerIcon.Hand).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (legalOpen) "Ocultar aviso sobre datos personales" else "Aviso sobre datos personales", style = MaterialTheme.typography.labelMedium, color = g.inkMuted)
            HSpace(4.dp)
            Ico(Icon.Chevron, g.inkMuted, 14.dp)
        }
        AnimatedVisibility(legalOpen) {
            Text(
                "Al firmar, el fichero puede incorporar datos personales como tu número de DNI, nombre y apellidos o, con un certificado profesional, " +
                    "información sobre tu situación laboral. Consulta las políticas de protección de datos de los destinatarios antes de enviarlo. " +
                    "Si insertas o extraes una tarjeta o dispositivo criptográfico, recarga el almacén desde la pantalla de certificados.",
                style = MaterialTheme.typography.bodySmall, color = g.inkFaint, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun HomeBullet(icon: Icon, title: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(g.primary.copy(alpha = 0.11f)), contentAlignment = Alignment.Center) {
            Ico(icon, g.primary, 18.dp)
        }
        HSpace(12.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = g.ink)
            Text(text, style = MaterialTheme.typography.bodySmall, color = g.inkMuted)
        }
    }
}

@Composable
private fun FeatureCard(modifier: Modifier, icon: Icon, title: String, text: String, tint: Color) {
    Card(modifier, padding = 18.dp) {
        Column {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Ico(icon, tint, 20.dp)
            }
            VSpace(14.dp)
            Text(title, style = MaterialTheme.typography.titleMedium, color = g.ink)
            VSpace(4.dp)
            Text(text, style = MaterialTheme.typography.bodySmall, color = g.inkMuted)
        }
    }
}

@Composable
private fun RecentFiles(state: AppState) {
    Card(Modifier.fillMaxWidth(), padding = 18.dp) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ico(Icon.Doc, g.primary, 18.dp)
                HSpace(8.dp)
                Text("Recientes", style = MaterialTheme.typography.titleMedium, color = g.ink)
            }
            VSpace(8.dp)
            state.recentFiles.forEach { f ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { state.openFile(f) }
                        .pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(g.surfaceAlt), contentAlignment = Alignment.Center) {
                        Ico(Icon.Doc, g.inkMuted, 16.dp)
                    }
                    HSpace(12.dp)
                    Column(Modifier.weight(1f)) {
                        Text(f.name, style = MaterialTheme.typography.titleSmall, color = g.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(f.parent ?: "", style = MaterialTheme.typography.bodySmall, color = g.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    HSpace(12.dp)
                    Text(humanSize(f.length()), style = MaterialTheme.typography.bodySmall, color = g.inkFaint)
                }
            }
        }
    }
}

@Composable
private fun DropZone(modifier: Modifier, hover: Boolean, onPick: () -> Unit) {
    val line = if (hover) g.primary else g.lineStrong
    Box(
        modifier.clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(g.surface, g.surfaceAlt)))
            .clickable(onClick = onPick).pointerHoverIcon(PointerIcon.Hand),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) { dashedRoundRect(line, 24.dp.toPx(), 1.6.dp.toPx(), 8.dp.toPx()) }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(28.dp)) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(g.primary.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
                Ico(Icon.Upload, g.primary, 32.dp, 1.8f)
            }
            VSpace(20.dp)
            Text(if (hover) "Suelta para abrir" else "Arrastra aquí un documento", style = MaterialTheme.typography.headlineSmall, color = g.ink)
            VSpace(6.dp)
            Text("o elige uno de tu equipo", style = MaterialTheme.typography.bodyMedium, color = g.inkMuted)
            VSpace(22.dp)
            Btn("Elegir documento", onPick, icon = Icon.Folder, large = true)
        }
    }
}

/* ================================ Document ================================ */

@Composable
private fun DocumentScreen(state: AppState, pickSave: (File) -> File?) {
    val d = state.doc ?: return
    val preview by produceState(d.thumbnail, d.file, state.edits) {
        value = if (d.isPdf && (state.edits.isNotEmpty() || d.embeddedEdits != null)) {
            withContext(Dispatchers.IO) { runCatching { Engine.renderPage(d.file, 0, 60f, state.edits) }.getOrNull() } ?: d.thumbnail
        } else {
            d.thumbnail
        }
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 38.dp, vertical = 32.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Box(Modifier.weight(0.78f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            val img = preview
            if (img != null) {
                Image(
                    img.toComposeImageBitmap(), null,
                    Modifier.shadow(18.dp, RoundedCornerShape(10.dp)).clip(RoundedCornerShape(10.dp)).background(Color.White).fillMaxHeight(0.94f),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Box(Modifier.size(220.dp, 290.dp).clip(RoundedCornerShape(16.dp)).background(g.surface).border(1.dp, g.line, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                    Ico(Icon.Doc, g.inkFaint, 56.dp, 1.3f)
                }
            }
        }
        Column(Modifier.weight(1.22f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            Eyebrow(if (d.alreadySigned) "Documento ya firmado" else "Documento a firmar")
            VSpace(10.dp)
            Text(d.file.name, style = MaterialTheme.typography.headlineMedium, color = g.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            VSpace(6.dp)
            Text(d.file.parent ?: "", style = MaterialTheme.typography.bodySmall, color = g.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            VSpace(18.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                KeyValue("Formato", d.formatName.ifBlank { "Automático" })
                if (d.isPdf && d.pageCount > 0) KeyValue("Páginas", d.pageCount.toString())
                KeyValue("Tamaño", humanSize(d.sizeBytes))
                KeyValue("Modificado", DATE.format(Date(d.lastModified)))
            }
            d.config.signValidity?.firstOrNull()?.let { v ->
                VSpace(18.dp)
                val ok = v.validity == es.gob.afirma.signvalidation.SignValidity.SIGN_DETAIL_TYPE.OK
                Badge(
                    if (ok) "Las firmas existentes son válidas" else "Revisa las firmas existentes: ${v.validityTypeToString()}",
                    if (ok) g.success else g.warning, if (ok) g.successBg else g.warningBg,
                    if (ok) Icon.Check else Icon.Alert,
                )
            }
            VSpace(24.dp)
            if (d.isPdf) {
                Card(Modifier.fillMaxWidth(), padding = 18.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        OptionRow("Firma visible", "Muestra un recuadro con tus datos en la página que elijas.", state.visibleEnabled, { state.visibleEnabled = it })
                        Divider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Certificar el PDF", style = MaterialTheme.typography.titleSmall, color = g.ink)
                                Text("Limita los cambios permitidos después de firmar.", style = MaterialTheme.typography.bodySmall, color = g.inkMuted)
                            }
                            Segmented(listOf(0 to "No", 1 to "Sin cambios", 2 to "Formularios", 3 to "Anotaciones"), state.certificationLevel) { state.certificationLevel = it }
                        }
                    }
                }
                VSpace(14.dp)
                Card(Modifier.fillMaxWidth(), padding = 18.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(g.primary.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                                Ico(Icon.Text, g.primary, 19.dp)
                            }
                            HSpace(12.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Rellenar con texto", style = MaterialTheme.typography.titleSmall, color = g.ink)
                                Text(
                                    if (state.edits.isEmpty()) "Añade nombres, DNI u otros textos sobre el PDF antes de firmarlo."
                                    else "${state.edits.size} texto${if (state.edits.size == 1) "" else "s"} añadido${if (state.edits.size == 1) "" else "s"} al PDF.",
                                    style = MaterialTheme.typography.bodySmall, color = g.inkMuted,
                                )
                            }
                            if (state.edits.isNotEmpty()) {
                                Btn("Quitar", { state.clearEdits() }, BtnKind.Ghost)
                                HSpace(8.dp)
                            }
                            Btn(if (state.edits.isEmpty()) "Editar PDF" else "Editar", { state.openEditor() }, BtnKind.Secondary, icon = Icon.Pen)
                        }
                        if (d.alreadySigned && state.edits.isNotEmpty()) {
                            Badge("Los textos añadidos invalidan las firmas existentes", g.warning, g.warningBg, Icon.Alert)
                        }
                    }
                }
                VSpace(14.dp)
            }
            Card(Modifier.fillMaxWidth(), padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ico(Icon.Folder, g.inkMuted, 18.dp)
                    HSpace(12.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Se guardará como", style = MaterialTheme.typography.bodySmall, color = g.inkFaint)
                        Text(state.output?.name ?: "", style = MaterialTheme.typography.bodyMedium, color = g.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Btn("Cambiar", { state.output?.let(pickSave)?.let { state.output = it } }, BtnKind.Ghost)
                }
            }
            VSpace(28.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn("Atrás", { state.back() }, BtnKind.Secondary, icon = Icon.Back)
                Box(Modifier.weight(1f))
                Btn(if (d.isPdf && state.visibleEnabled) "Colocar la firma" else "Elegir certificado", { state.continueFromDocument() }, trailing = Icon.Chevron, large = true)
            }
        }
    }
}

/* ================================ Placement ================================ */

private val SAMPLE_VALUES = mapOf(
    "\$\$SUBJECTCN\$\$" to "NOMBRE APELLIDOS - 00000000T",
    "\$\$ISSUERCN\$\$" to "AC FNMT Usuarios",
    "\$\$CERTSERIAL\$\$" to "1A2B3C",
    "\$\$SUBJECTDN\$\$" to "CN=NOMBRE APELLIDOS",
)

private fun previewText(template: String): String {
    var s = template
    SAMPLE_VALUES.forEach { (k, v) -> s = s.replace(k, v) }
    s = Regex("\\$\\\$SIGNDATE=([^$]+)\\$\\$").replace(s) { m -> runCatching { SimpleDateFormat(m.groupValues[1]).format(Date()) }.getOrDefault(m.value) }
    return s
}

@Composable
private fun PlacementScreen(state: AppState, pickImage: () -> File?) {
    val d = state.doc ?: return
    val prev = state.visible
    val savedLayout = remember { state.lastVisibleLayout() }
    var page by remember {
        mutableStateOf(
            prev?.page ?: savedLayout?.first?.coerceIn(0, (d.pageCount - 1).coerceAtLeast(0)) ?: (d.pageCount - 1).coerceAtLeast(0)
        )
    }
    // Rectangle in fractions of the page (0..1, origin top-left), so it survives page and zoom changes
    var rect by remember {
        mutableStateOf(
            when {
                prev != null -> {
                    val (w, h) = d.pageSizes.getOrElse(prev.page) { 595f to 842f }
                    floatArrayOf(prev.llx / w, 1 - prev.ury / h, prev.urx / w, 1 - prev.lly / h)
                }
                savedLayout != null -> savedLayout.second.copyOf()
                else -> floatArrayOf(0.52f, 0.80f, 0.92f, 0.90f)
            }
        )
    }
    var text by remember { mutableStateOf(prev?.text ?: Engine.defaultSignatureText()) }
    var fontSize by remember { mutableStateOf(prev?.fontSize ?: Engine.defaultFontSize()) }
    var color by remember { mutableStateOf(prev?.fontColor ?: "black") }
    var rubricPath by remember { mutableStateOf(prev?.rubricPath ?: Engine.defaultRubricImage()) }
    var zoom by remember { mutableStateOf(1f) }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val density = LocalDensity.current
    val rubricImage by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, rubricPath) {
        value = withContext(Dispatchers.IO) {
            rubricPath?.let { p -> runCatching { ImageIO.read(File(p))?.toComposeImageBitmap() }.getOrNull() }
        }
    }

    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, page, state.edits) {
        value = withContext(Dispatchers.IO) { runCatching { Engine.renderPage(d.file, page, 110f, state.edits).toComposeImageBitmap() }.getOrNull() }
    }
    val (pw, ph) = d.pageSizes.getOrElse(page) { 595f to 842f }
    val rectWpt = (rect[2] - rect[0]) * pw
    val rectHpt = (rect[3] - rect[1]) * ph
    val tooSmall = rectWpt < 60f || rectHpt < 25f

    Row(Modifier.fillMaxSize()) {
        // Page canvas
        Column(Modifier.weight(1f).fillMaxHeight().background(g.surfaceAlt.copy(alpha = 0.55f)).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("", { page = (page - 1).coerceAtLeast(0) }, BtnKind.Secondary, enabled = page > 0, icon = Icon.Back)
                Text("Página ${page + 1} de ${d.pageCount}", style = MaterialTheme.typography.labelLarge, color = g.ink, modifier = Modifier.widthIn(min = 116.dp))
                Btn("", { page = (page + 1).coerceAtMost(d.pageCount - 1) }, BtnKind.Secondary, enabled = page < d.pageCount - 1, icon = Icon.Chevron)
                HSpace(8.dp)
                Btn("", { zoom = (zoom - 0.15f).coerceAtLeast(0.6f) }, BtnKind.Secondary, enabled = zoom > 0.6f, icon = Icon.Minus)
                Text("${(zoom * 100).roundToInt()} %", style = MaterialTheme.typography.labelLarge, color = g.ink, textAlign = TextAlign.Center, modifier = Modifier.width(58.dp))
                Btn("", { zoom = (zoom + 0.15f).coerceAtMost(2f) }, BtnKind.Secondary, enabled = zoom < 2f, icon = Icon.Plus)
                if (zoom != 1f) Btn("Ajustar", { zoom = 1f }, BtnKind.Ghost)
            }
            VSpace(8.dp)
            Text("Arrastra sobre la página para dibujar el recuadro de la firma", style = MaterialTheme.typography.bodySmall, color = g.inkMuted)
            VSpace(12.dp)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val aspect = pw / ph
                val baseW = minOf(maxWidth.value - 24f, (maxHeight.value - 24f) * aspect).coerceAtLeast(120f)
                val boxW = baseW * zoom
                val boxH = boxW / aspect
                val contentW = maxOf(maxWidth.value, boxW + 32f)
                val contentH = maxOf(maxHeight.value, boxH + 32f)
                Box(Modifier.fillMaxSize().verticalScroll(vScroll).horizontalScroll(hScroll)) {
                    Box(Modifier.size(contentW.dp, contentH.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(boxW.dp, boxH.dp).shadow(16.dp, RoundedCornerShape(6.dp)).background(Color.White)) {
                            image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                            var dragStart by remember { mutableStateOf(Offset.Zero) }
                            Box(
                                Modifier.fillMaxSize().pointerHoverIcon(PointerIcon.Crosshair).pointerInput(page) {
                                    detectDragGestures(
                                        onDragStart = { o -> dragStart = o; rect = floatArrayOf(o.x / size.width, o.y / size.height, o.x / size.width, o.y / size.height) },
                                        onDrag = { change, _ ->
                                            val p = change.position
                                            val x0 = (dragStart.x / size.width).coerceIn(0f, 1f); val y0 = (dragStart.y / size.height).coerceIn(0f, 1f)
                                            val x1 = (p.x / size.width).coerceIn(0f, 1f); val y1 = (p.y / size.height).coerceIn(0f, 1f)
                                            rect = floatArrayOf(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1))
                                        },
                                    )
                                }
                            )
                            // Signature box with live preview of the text
                            val l = rect[0] * boxW; val t = rect[1] * boxH
                            val w = (rect[2] - rect[0]) * boxW; val h = (rect[3] - rect[1]) * boxH
                            if (w > 2 && h > 2) {
                                Box(
                                    Modifier.offset(l.dp, t.dp).size(w.dp, h.dp)
                                        .background(Color(0x140E666B)).border(1.5.dp, if (tooSmall) g.error else g.primary)
                                        .padding(3.dp)
                                ) {
                                    val img = rubricImage
                                    val band = PdfEditor.signatureTextBand(text, fontSize, rectWpt, rectHpt)
                                    if (img != null) {
                                        if (band <= 0f) {
                                            Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                        } else {
                                            Column(Modifier.fillMaxSize()) {
                                                Box(Modifier.fillMaxWidth().weight(band), contentAlignment = Alignment.TopStart) {
                                                    val scale = boxW / pw // dp per PDF point
                                                    val fontPx = with(density) { (fontSize * scale).dp.toSp() }
                                                    Text(
                                                        previewText(text), color = pdfColor(color),
                                                        style = TextStyle(fontSize = fontPx, lineHeight = fontPx * 1.15f, fontFamily = Engine.previewFontFamily()),
                                                        overflow = TextOverflow.Clip,
                                                    )
                                                }
                                                Box(Modifier.fillMaxWidth().weight(1f - band), contentAlignment = Alignment.Center) {
                                                    Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                                }
                                            }
                                        }
                                    } else {
                                        val scale = boxW / pw // dp per PDF point
                                        val fontPx = with(density) { (fontSize * scale).dp.toSp() }
                                        Text(
                                            previewText(text), color = pdfColor(color),
                                            style = TextStyle(fontSize = fontPx, lineHeight = fontPx * 1.15f, fontFamily = Engine.previewFontFamily()),
                                            overflow = TextOverflow.Clip,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // Appearance panel
        Column(Modifier.width(372.dp).fillMaxHeight().background(g.surface).padding(24.dp).verticalScroll(rememberScrollState())) {
            Eyebrow("Firma visible")
            VSpace(8.dp)
            Text("Apariencia", style = MaterialTheme.typography.headlineSmall, color = g.ink)
            VSpace(6.dp)
            Text("Los campos entre \$\$ se sustituyen por los datos de tu certificado al firmar.", style = MaterialTheme.typography.bodySmall, color = g.inkMuted)
            VSpace(18.dp)
            Text("Texto", style = MaterialTheme.typography.labelMedium, color = g.inkMuted)
            VSpace(6.dp)
            BasicTextField(
                text, { text = it },
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = g.ink),
                cursorBrush = SolidColor(g.primary),
                modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp)).background(g.canvas)
                    .border(1.dp, g.lineStrong, RoundedCornerShape(12.dp)).padding(12.dp),
            )
            VSpace(10.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Nombre" to "\$\$SUBJECTCN\$\$", "Emisor" to "\$\$ISSUERCN\$\$", "Fecha" to "\$\$SIGNDATE=dd/MM/yyyy\$\$").forEach { (label, token) ->
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp)).background(g.surfaceAlt)
                            .clickable { text = "$text $token".trim() }.pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 10.dp, vertical = 5.dp)
                    ) { Text("+ $label", style = MaterialTheme.typography.labelMedium, color = g.inkMuted) }
                }
            }
            VSpace(20.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tamaño de letra", style = MaterialTheme.typography.labelMedium, color = g.inkMuted, modifier = Modifier.weight(1f))
                Btn("", { fontSize = (fontSize - 1).coerceAtLeast(6) }, BtnKind.Secondary, enabled = fontSize > 6, icon = Icon.Minus)
                Text("$fontSize pt", style = MaterialTheme.typography.labelLarge, color = g.ink, textAlign = TextAlign.Center, modifier = Modifier.width(64.dp))
                Btn("", { fontSize = (fontSize + 1).coerceAtMost(24) }, BtnKind.Secondary, enabled = fontSize < 24, icon = Icon.Plus)
            }
            VSpace(18.dp)
            Text("Color", style = MaterialTheme.typography.labelMedium, color = g.inkMuted)
            VSpace(8.dp)
            Segmented(listOf("black" to "Negro", "darkGray" to "Gris oscuro", "gray" to "Gris", "blue" to "Azul"), color) { color = it }
            VSpace(18.dp)
            Text("Firma dibujada", style = MaterialTheme.typography.labelMedium, color = g.inkMuted)
            VSpace(6.dp)
            val rp = rubricPath
            if (rp != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(File(rp).name, style = MaterialTheme.typography.bodySmall, color = g.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Btn("Quitar", { rubricPath = null }, BtnKind.Ghost)
                }
                Text("La firma dibujada se coloca debajo del texto para no taparlo.", style = MaterialTheme.typography.bodySmall, color = g.inkFaint, modifier = Modifier.padding(top = 4.dp))
            } else {
                Text("Opcional: PNG o JPG con tu firma manuscrita. Se colocará debajo del texto.", style = MaterialTheme.typography.bodySmall, color = g.inkMuted)
            }
            VSpace(8.dp)
            Btn(if (rp == null) "Elegir imagen…" else "Cambiar imagen…", {
                val f = pickImage()
                if (f != null) {
                    val ok = runCatching { ImageIO.read(f) != null }.getOrDefault(false)
                    if (ok) {
                        rubricPath = f.absolutePath
                    } else {
                        state.error = "La imagen no es válida" to "Selecciona un fichero de imagen (PNG, JPG, GIF o BMP)."
                    }
                }
            }, BtnKind.Secondary, icon = Icon.Upload)
            VSpace(20.dp)
            Card(Modifier.fillMaxWidth(), padding = 14.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    KeyValue("Página", "${page + 1}")
                    KeyValue("Recuadro", "${rectWpt.toInt()} × ${rectHpt.toInt()} pt")
                }
            }
            if (tooSmall) {
                VSpace(10.dp)
                Badge("El recuadro es demasiado pequeño", g.error, g.errorBg, Icon.Alert)
            }
            VSpace(24.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn("Atrás", { state.back() }, BtnKind.Secondary, icon = Icon.Back)
                Box(Modifier.weight(1f))
                Btn("Continuar", {
                    state.rememberVisibleLayout(page, rect)
                    state.confirmPlacement(
                        VisibleSignature(page, rect[0] * pw, (1 - rect[3]) * ph, rect[2] * pw, (1 - rect[1]) * ph, text, fontSize, color, rubricPath)
                    )
                }, enabled = !tooSmall, trailing = Icon.Chevron)
            }
        }
    }
}

internal fun pdfColor(name: String) = when (name) {
    "darkGray" -> Color(0xFF404040)
    "gray" -> Color(0xFF808080)
    "blue" -> Color(0xFF1F3F9F)
    "red" -> Color(0xFFB00000)
    else -> Color.Black
}

/* ================================ Certificate ================================ */

@Composable
private fun CertificateScreen(state: AppState) {
    LaunchedEffect(Unit) { state.loadCerts() }
    Column(Modifier.fillMaxSize().padding(horizontal = 38.dp, vertical = 32.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Eyebrow("Almacén: ${Engine.keyStoreName()}")
                VSpace(8.dp)
                Text("¿Con qué certificado firmas?", style = MaterialTheme.typography.headlineMedium, color = g.ink)
                VSpace(4.dp)
                Text("Se recordará el último certificado que elijas.", style = MaterialTheme.typography.bodySmall, color = g.inkMuted)
            }
            Btn("Recargar", { state.loadCerts(force = true) }, BtnKind.Ghost, icon = Icon.Refresh)
        }
        VSpace(20.dp)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val list = state.certs
            when {
                state.certsError != null -> EmptyState(Icon.Alert, "No se pudieron leer los certificados", state.certsError!!) {
                    Btn("Reintentar", { state.loadCerts(force = true) }, BtnKind.Secondary, icon = Icon.Refresh)
                }
                list == null -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Spinner(); VSpace(16.dp)
                    Text("Leyendo el almacén de certificados", style = MaterialTheme.typography.bodyMedium, color = g.inkMuted)
                }
                list.isEmpty() -> EmptyState(Icon.Key, "No hay certificados de firma", "Inserta tu tarjeta o DNIe y pulsa Recargar, o cambia el almacén en Preferencias.") {
                    Btn("Recargar", { state.loadCerts(force = true) }, BtnKind.Secondary, icon = Icon.Refresh)
                }
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    list.forEach { c -> CertCard(c, state.selectedCert?.bean?.alias == c.bean.alias) { state.selectCert(c) } }
                }
            }
        }
        VSpace(18.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn("Atrás", { state.back() }, BtnKind.Secondary, icon = Icon.Back)
            Box(Modifier.weight(1f))
            state.doc?.let { Text(it.file.name, style = MaterialTheme.typography.bodySmall, color = g.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 280.dp)) }
            HSpace(8.dp)
            Btn("Firmar documento", { state.sign() }, enabled = state.selectedCert != null, icon = Icon.Pen, large = true)
        }
    }
}

@Composable
private fun CertCard(c: CertOption, selected: Boolean, onClick: () -> Unit) {
    val daysLeft = ((c.notAfter.time - System.currentTimeMillis()) / 86400000L).toInt()
    Card(Modifier.fillMaxWidth(), padding = 18.dp, selected = selected, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(c.holder)
            HSpace(16.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(c.holder, style = MaterialTheme.typography.titleMedium, color = if (c.expired) g.inkFaint else g.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Emitido por ${c.issuer}", style = MaterialTheme.typography.bodySmall, color = g.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            HSpace(16.dp)
            when {
                c.expired -> Badge("Caducado", g.error, g.errorBg, Icon.Alert)
                c.notYetValid -> Badge("Aún no válido", g.warning, g.warningBg, Icon.Alert)
                daysLeft in 0..30 -> Badge("Caduca en $daysLeft días", g.warning, g.warningBg, Icon.Alert)
                else -> Text("Válido hasta ${DATE.format(c.notAfter)}", style = MaterialTheme.typography.bodySmall, color = g.inkMuted)
            }
            HSpace(16.dp)
            Box(
                Modifier.size(22.dp).clip(CircleShape).background(if (selected) g.primary else Color.Transparent).border(1.5.dp, if (selected) g.primary else g.lineStrong, CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (selected) Ico(Icon.Check, g.onPrimary, 13.dp, 2.6f) }
        }
    }
}

@Composable
private fun EmptyState(icon: Icon, title: String, text: String, action: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(g.surfaceAlt), contentAlignment = Alignment.Center) { Ico(icon, g.inkMuted, 24.dp) }
        VSpace(16.dp)
        Text(title, style = MaterialTheme.typography.titleLarge, color = g.ink)
        VSpace(6.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = g.inkMuted, modifier = Modifier.widthIn(max = 460.dp), textAlign = TextAlign.Center)
        VSpace(18.dp)
        action()
    }
}

/* ================================ Signing ================================ */

@Composable
private fun SigningScreen(state: AppState) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Spinner(64.dp)
        VSpace(28.dp)
        Text("Firmando", style = MaterialTheme.typography.headlineMedium, color = g.ink)
        VSpace(8.dp)
        AnimatedContent(state.progress) { Text(it, style = MaterialTheme.typography.bodyLarge, color = g.inkMuted) }
        VSpace(6.dp)
        Text("Si usas una tarjeta, no la retires hasta terminar.", style = MaterialTheme.typography.bodySmall, color = g.inkFaint)
    }
}

/* ================================ Done ================================ */

@Composable
private fun DoneScreen(state: AppState) {
    val r = state.result ?: return
    val v = r.validity.firstOrNull()
    val problem = v != null && (v.validity == es.gob.afirma.signvalidation.SignValidity.SIGN_DETAIL_TYPE.KO || v.validity == es.gob.afirma.signvalidation.SignValidity.SIGN_DETAIL_TYPE.UNKNOWN)
    val holder = runCatching { es.gob.afirma.standalone.crypto.CertAnalyzer.getCertInformation(r.signer).holderName }.getOrNull() ?: cnOf(r.signer.subjectX500Principal.name)
    val issuer = cnOf(r.signer.issuerX500Principal.name)
    var copied by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 38.dp, vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(76.dp).clip(CircleShape).background(if (problem) g.warningBg else g.successBg),
            contentAlignment = Alignment.Center,
        ) { Ico(if (problem) Icon.Alert else Icon.Check, if (problem) g.warning else g.success, 36.dp, 2.4f) }
        VSpace(20.dp)
        Text(if (problem) "Documento firmado, con avisos" else "Documento firmado", style = MaterialTheme.typography.headlineMedium, color = g.ink)
        VSpace(8.dp)
        Text(
            if (problem) "La firma se ha generado, pero su validación devolvió: ${v!!.validityTypeToString()}." else "La firma se ha generado y validado correctamente.",
            style = MaterialTheme.typography.bodyLarge, color = g.inkMuted,
        )
        VSpace(28.dp)
        Column(Modifier.widthIn(max = 680.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(Modifier.fillMaxWidth(), padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(11.dp)).background(g.primary.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { Ico(Icon.Doc, g.primary, 22.dp) }
                    HSpace(16.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(r.output.name, style = MaterialTheme.typography.titleMedium, color = g.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.output.parent ?: "", style = MaterialTheme.typography.bodySmall, color = g.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(humanSize(r.output.length()), style = MaterialTheme.typography.bodySmall, color = g.inkMuted)
                }
            }
            Card(Modifier.fillMaxWidth(), padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(holder)
                    HSpace(16.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Firmado por", style = MaterialTheme.typography.bodySmall, color = g.inkFaint)
                        Text(holder, style = MaterialTheme.typography.titleMedium, color = g.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Certificado emitido por $issuer", style = MaterialTheme.typography.bodySmall, color = g.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(DATE_TIME.format(Date()), style = MaterialTheme.typography.bodySmall, color = g.inkMuted)
                }
            }
            Card(Modifier.fillMaxWidth(), padding = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Detalles de la firma", style = MaterialTheme.typography.titleSmall, color = g.ink)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        KeyValue("Firmante", holder, Modifier.weight(1f))
                        KeyValue("Emisor", issuer, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        KeyValue("Certificado válido hasta", DATE.format(r.signer.notAfter), Modifier.weight(1f))
                        KeyValue("Fecha de firma", DATE_TIME.format(Date()), Modifier.weight(1f))
                    }
                    KeyValue("Ruta", r.output.absolutePath)
                }
            }
        }
        VSpace(28.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn("Abrir documento", { openDesktop(r.output) }, icon = Icon.External, large = true)
            Btn("Mostrar en la carpeta", { openDesktop(r.output.parentFile) }, BtnKind.Secondary, icon = Icon.Folder, large = true)
            Btn(if (copied) "Ruta copiada" else "Copiar ruta", {
                copyText(r.output.absolutePath)
                copied = true
            }, BtnKind.Secondary, icon = if (copied) Icon.Check else Icon.Copy, large = true)
            Btn("Firmar otro", { state.reset() }, BtnKind.Ghost, icon = Icon.Plus, large = true)
        }
    }
}

private fun copyText(text: String) {
    runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
}

private fun openDesktop(f: File?) {
    if (f == null) return
    Thread { runCatching { Desktop.getDesktop().open(f) } }.start()
}

/* ================================ Overlays ================================ */

@Composable
private fun BusyOverlay(text: String) {
    Box(Modifier.fillMaxSize().background(g.canvas.copy(alpha = 0.82f)).clickable(enabled = true, onClick = {}), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spinner()
            VSpace(14.dp)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = g.inkMuted)
        }
    }
}

@Composable
private fun ErrorToast(title: String, detail: String, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier.widthIn(max = 620.dp).shadow(12.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(g.surface)
                .border(1.dp, g.line, RoundedCornerShape(16.dp)).padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(g.errorBg), contentAlignment = Alignment.Center) { Ico(Icon.Alert, g.error, 17.dp) }
            HSpace(12.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = g.ink)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = g.inkMuted, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.clip(CircleShape).clickable(onClick = onClose).padding(4.dp)) { Ico(Icon.Close, g.inkMuted, 16.dp) }
        }
    }
}

@Composable
private fun DialogLayer() {
    val req = DialogHost.current ?: return
    var pwd by remember(req) { mutableStateOf("") }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)).clickable(enabled = true, onClick = {}), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(460.dp).shadow(24.dp, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp)).background(g.surface).padding(26.dp)
        ) {
            val (icon, fg, bg) = when (req) {
                is DialogRequest.Password -> Triple(Icon.Key, g.primary, g.primary.copy(alpha = 0.12f))
                is DialogRequest.Message -> if (req.error) Triple(Icon.Alert, g.error, g.errorBg) else Triple(Icon.Check, g.success, g.successBg)
                is DialogRequest.Confirm -> Triple(Icon.Alert, g.warning, g.warningBg)
            }
            Box(Modifier.size(42.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) { Ico(icon, fg, 20.dp) }
            VSpace(16.dp)
            Text(req.title.ifBlank { "AutoFirma" }, style = MaterialTheme.typography.titleLarge, color = g.ink)
            VSpace(8.dp)
            Text(req.text, style = MaterialTheme.typography.bodyMedium, color = g.inkMuted)
            if (req is DialogRequest.Password) {
                VSpace(16.dp)
                val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                BasicTextField(
                    pwd, { pwd = it }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = g.ink, fontWeight = FontWeight.Normal, fontSize = 16.sp),
                    cursorBrush = SolidColor(g.primary),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(g.canvas)
                        .border(1.dp, g.lineStrong, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
                        .focusRequester(focus)
                        .onKeyEnter { req.answer.complete(pwd.toCharArray()) },
                )
                LaunchedEffect(req) { runCatching { focus.requestFocus() } }
            }
            VSpace(24.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                when (req) {
                    is DialogRequest.Password -> {
                        Btn("Cancelar", { req.answer.complete(null) }, BtnKind.Secondary)
                        Btn("Aceptar", { req.answer.complete(pwd.toCharArray()) })
                    }
                    is DialogRequest.Confirm -> {
                        Btn("No", { req.answer.complete(false) }, BtnKind.Secondary)
                        Btn("Sí, continuar", { req.answer.complete(true) })
                    }
                    is DialogRequest.Message -> Btn("Entendido", { req.answer.complete(Unit) })
                }
            }
        }
    }
}

private fun Modifier.onKeyEnter(action: () -> Unit) = this.onPreviewKeyEvent { e ->
    if (e.key == Key.Enter && e.type == KeyEventType.KeyDown) { action(); true } else false
}
