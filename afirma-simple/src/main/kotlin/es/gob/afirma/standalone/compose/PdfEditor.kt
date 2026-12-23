package es.gob.afirma.standalone.compose

import org.apache.pdfbox.cos.COSArray
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.cos.COSObject
import org.apache.pdfbox.cos.COSStream
import org.apache.pdfbox.cos.COSString
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.util.Matrix
import org.json.JSONArray
import org.json.JSONObject
import java.awt.Color as AwtColor
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A text box placed on top of a PDF page. [x], [y] and [width] are fractions of the
 * displayed page (origin top-left, rotation included), so they survive zoom changes;
 * [fontSize] is in PDF points.
 */
data class PdfTextEdit(
    val id: Long,
    val page: Int,
    val x: Float,
    val y: Float,
    val width: Float,
    val text: String,
    val fontSize: Int = 12,
    val color: String = "black",
    val fontFamily: Int = PdfEditor.FONT_HELVETICA,
)

/** Writes user-placed text boxes into a PDF using PDFBox. */
object PdfEditor {

    const val FONT_COURIER = 0
    const val FONT_HELVETICA = 1
    const val FONT_TIMES = 2

    private val EDIT_STREAM_TAG = COSName.getPDFName("AfirmaEditText")
    private val EDIT_FONTS_TAG = COSName.getPDFName("AfirmaEditFonts")
    private val EDITS_META_TAG = COSName.getPDFName("AfirmaEdits")

    /**
     * Applies [edits] to [doc] in memory. Empty boxes are ignored. Any edits previously baked
     * into the document by this editor are removed first, so the list in [edits] is always the
     * complete set of texts. When [embedEdits] is true, the edit objects are also stored inside
     * the PDF so they can be recovered and modified when the saved copy is opened again.
     */
    fun apply(doc: PDDocument, edits: List<PdfTextEdit>, embedEdits: Boolean = false) {
        stripEdits(doc)
        val fonts = HashMap<Int, PDType0Font>()
        edits.filter { it.text.isNotBlank() }.groupBy { it.page }.forEach { (pageIndex, pageEdits) ->
            if (pageIndex !in 0 until doc.numberOfPages) return@forEach
            val page = doc.getPage(pageIndex)
            val box = page.cropBox
            val rotation = ((page.rotation % 360) + 360) % 360
            val cropW = box.width
            val cropH = box.height
            val rotated = rotation == 90 || rotation == 270
            val displayW = if (rotated) cropH else cropW
            val displayH = if (rotated) cropW else cropH
            val fontsBefore = page.resources?.fontNames?.map { it.name }?.toSet() ?: emptySet()
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.saveGraphicsState()
                for (edit in pageEdits) {
                    val font = fonts.getOrPut(edit.fontFamily) { loadFont(doc, edit.fontFamily) }
                    val size = edit.fontSize.toFloat().coerceAtLeast(1f)
                    val maxWidth = max(8f, edit.width * displayW)
                    val lines = wrap(font, size, edit.text, maxWidth)
                    val ascent = ascent(font, size)
                    val leading = size * 1.2f
                    cs.setNonStrokingColor(awtColor(edit.color))
                    lines.forEachIndexed { lineIndex, line ->
                        if (line.isEmpty()) return@forEachIndexed
                        val dx = edit.x * displayW
                        val dy = edit.y * displayH + ascent + lineIndex * leading
                        val matrix = textMatrix(rotation, dx, dy, cropW, cropH, box.lowerLeftX, box.lowerLeftY)
                        cs.beginText()
                        cs.setFont(font, size)
                        cs.setTextMatrix(matrix)
                        cs.showText(safe(font, line))
                        cs.endText()
                    }
                }
                cs.restoreGraphicsState()
            }
            tagAddedStream(page)
            tagAddedFonts(page, fontsBefore)
        }
        if (embedEdits && edits.isNotEmpty()) {
            doc.documentCatalog.cosObject.setItem(
                EDITS_META_TAG,
                COSString(editsJson(edits).toByteArray(Charsets.UTF_8)),
            )
        } else {
            doc.documentCatalog.cosObject.removeItem(EDITS_META_TAG)
        }
    }

    /** Returns the edits stored inside [doc] by [applyToFile], or null if there are none. */
    fun readEdits(doc: PDDocument): List<PdfTextEdit>? {
        val raw = doc.documentCatalog.cosObject.getDictionaryObject(EDITS_META_TAG) as? COSString ?: return null
        return runCatching { parseEdits(String(raw.bytes, Charsets.UTF_8)) }.getOrNull()
    }

    /** Returns the edits stored inside [file] by [applyToFile], or null if there are none. */
    fun readEdits(file: File): List<PdfTextEdit>? =
        PDDocument.load(file).use { readEdits(it) }

    /** Returns the PDF [file] with [edits] baked in. */
    fun applyToBytes(file: File, edits: List<PdfTextEdit>, embedEdits: Boolean = false): ByteArray {
        PDDocument.load(file).use { doc ->
            apply(doc, edits, embedEdits)
            val out = ByteArrayOutputStream()
            doc.save(out)
            return out.toByteArray()
        }
    }

    /**
     * Writes the edited PDF to [output], replacing it atomically when it is the input file.
     * The edit objects are embedded in the copy so they can be recovered later.
     */
    fun applyToFile(input: File, edits: List<PdfTextEdit>, output: File) {
        val bytes = applyToBytes(input, edits, embedEdits = true)
        if (output.canonicalFile == input.canonicalFile) {
            val tmp = File.createTempFile("afirma-edit-", ".pdf", output.absoluteFile.parentFile)
            try {
                tmp.writeBytes(bytes)
                Files.move(tmp.toPath(), output.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        } else {
            output.writeBytes(bytes)
        }
    }

    /** Renders a page with [edits] applied, for previews. */
    fun renderPage(file: File, page: Int, dpi: Float, edits: List<PdfTextEdit>): BufferedImage {
        PDDocument.load(file).use { doc ->
            if (readEdits(doc) == null) {
                apply(doc, edits)
                return PDFRenderer(doc).renderImageWithDPI(page, dpi)
            }
        }
        // Reload from the saved bytes: reusing the font resources of a previously edited
        // copy in the same in-memory document makes PDFBox render the new font with the old
        // subset mapping.
        val bytes = applyToBytes(file, edits)
        return PDDocument.load(bytes).use { PDFRenderer(it).renderImageWithDPI(page, dpi) }
    }

    /**
     * Removes the text streams and embedded edit metadata previously written by this editor,
     * leaving the original page content untouched. Unrelated content streams are kept.
     */
    fun stripEdits(doc: PDDocument) {
        for (page in doc.pages) {
            val dict = page.cosObject
            when (val contents = dict.getDictionaryObject(COSName.CONTENTS)) {
                is COSArray -> {
                    for (i in contents.size() - 1 downTo 0) {
                        val stream = resolveStream(contents.get(i))
                        if (stream != null && stream.getBoolean(EDIT_STREAM_TAG, false)) contents.remove(i)
                    }
                    if (contents.size() == 0) dict.removeItem(COSName.CONTENTS)
                }
                is COSStream -> {
                    if (contents.getBoolean(EDIT_STREAM_TAG, false)) dict.removeItem(COSName.CONTENTS)
                }
            }
            val fonts = dict.getDictionaryObject(EDIT_FONTS_TAG)
            if (fonts is COSArray) {
                val resources = page.resources?.cosObject
                for (i in 0 until fonts.size()) {
                    (fonts.get(i) as? COSName)?.let { resources?.removeItem(it) }
                }
            }
            dict.removeItem(EDIT_FONTS_TAG)
        }
        doc.documentCatalog.cosObject.removeItem(EDITS_META_TAG)
    }

    /** Fraction of the signature box height reserved for the text when a rubric image is used. */
    fun signatureTextBand(text: String, fontSize: Int, rectWidth: Float, rectHeight: Float): Float {
        if (text.isBlank() || rectHeight <= 1f || rectWidth <= 1f) return 0f
        val expanded = Regex("\\$\\$[^$]+\\$\\$").replace(text) { "X".repeat(28) }
        val charsPerLine = (rectWidth / (fontSize * 0.55f)).coerceAtLeast(8f)
        val lines = expanded.split('\n').sumOf { line ->
            if (line.isEmpty()) 1 else ceil(line.length / charsPerLine).toInt().coerceAtLeast(1)
        }
        val needed = lines * fontSize * 1.3f + 6f
        return (needed / rectHeight).coerceIn(0.25f, 0.65f)
    }

    /**
     * Pads the rubric image (PNG) onto a transparent canvas with the aspect ratio of the
     * signature box, drawing it in the lower part and leaving [textBand] free above for the text.
     */
    fun padRubricImage(bytes: ByteArray, aspect: Float, textBand: Float): ByteArray {
        val src = ImageIO.read(ByteArrayInputStream(bytes)) ?: return bytes
        if (textBand <= 0f) return bytes
        val h = 600
        val w = (h * aspect.coerceIn(0.2f, 8f)).roundToInt().coerceAtLeast(1)
        val canvas = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = canvas.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        val top = (h * textBand.coerceIn(0f, 0.85f)).roundToInt()
        val bandH = h - top
        val scale = minOf(w.toFloat() / src.width, bandH.toFloat() / src.height)
        val dw = (src.width * scale).roundToInt().coerceAtLeast(1)
        val dh = (src.height * scale).roundToInt().coerceAtLeast(1)
        g.drawImage(src, (w - dw) / 2, top + (bandH - dh) / 2, dw, dh, null)
        g.dispose()
        val out = ByteArrayOutputStream()
        if (!ImageIO.write(canvas, "png", out)) return bytes
        return out.toByteArray()
    }

    /** Default name for an edited copy, next to the original file. */
    fun defaultOutput(file: File): File {
        val dot = file.name.lastIndexOf('.')
        val name = if (dot > 0) {
            file.name.substring(0, dot) + "_editado" + file.name.substring(dot)
        } else {
            file.name + "_editado"
        }
        return File(file.parentFile, name)
    }

    private fun resolveStream(base: Any?): COSStream? = when (base) {
        is COSStream -> base
        is COSObject -> base.getObject() as? COSStream
        else -> null
    }

    private fun tagAddedStream(page: PDPage) {
        val contents = page.cosObject.getDictionaryObject(COSName.CONTENTS) ?: return
        val stream = when (contents) {
            is COSStream -> contents
            is COSArray -> if (contents.size() > 0) resolveStream(contents.get(contents.size() - 1)) else null
            else -> null
        } ?: return
        stream.setBoolean(EDIT_STREAM_TAG, true)
    }

    private fun tagAddedFonts(page: PDPage, before: Set<String>) {
        val after = page.resources?.fontNames?.map { it.name }?.toSet() ?: return
        val added = after - before
        if (added.isEmpty()) return
        val arr = COSArray()
        added.forEach { arr.add(COSName.getPDFName(it)) }
        page.cosObject.setItem(EDIT_FONTS_TAG, arr)
    }

    private fun editsJson(edits: List<PdfTextEdit>): String {
        val arr = JSONArray()
        for (e in edits) {
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("page", e.page)
                    .put("x", e.x.toDouble())
                    .put("y", e.y.toDouble())
                    .put("width", e.width.toDouble())
                    .put("text", e.text)
                    .put("fontSize", e.fontSize)
                    .put("color", e.color)
                    .put("fontFamily", e.fontFamily)
            )
        }
        return JSONObject().put("version", 1).put("edits", arr).toString()
    }

    private fun parseEdits(json: String): List<PdfTextEdit> {
        val arr = JSONObject(json).optJSONArray("edits") ?: return emptyList()
        val result = ArrayList<PdfTextEdit>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            result += PdfTextEdit(
                id = o.optLong("id", (i + 1).toLong()),
                page = o.optInt("page", 0),
                x = o.optDouble("x", 0.0).toFloat(),
                y = o.optDouble("y", 0.0).toFloat(),
                width = o.optDouble("width", 0.28).toFloat(),
                text = o.optString("text", ""),
                fontSize = o.optInt("fontSize", 12),
                color = o.optString("color", "black"),
                fontFamily = o.optInt("fontFamily", FONT_HELVETICA),
            )
        }
        return result
    }

    private fun loadFont(doc: PDDocument, family: Int): PDType0Font {
        val path = when (family) {
            FONT_COURIER -> "/fonts/courier.ttf"
            FONT_TIMES -> "/fonts/times.ttf"
            else -> "/fonts/helvetica.ttf"
        }
        val stream = PdfEditor::class.java.getResourceAsStream(path)
            ?: throw IllegalStateException("No se encontró la fuente $path")
        return stream.use { PDType0Font.load(doc, it, true) }
    }

    private fun ascent(font: PDType0Font, size: Float): Float {
        val a = runCatching { font.fontDescriptor?.ascent }.getOrNull() ?: 750f
        return (if (a > 0f) a else 750f) / 1000f * size
    }

    /** Replaces characters missing from the embedded font so PDFBox does not fail. */
    private fun safe(font: PDType0Font, text: String): String {
        if (text.isEmpty()) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (runCatching { font.hasGlyph(cp) }.getOrDefault(false)) out.appendCodePoint(cp) else out.append('?')
            i += Character.charCount(cp)
        }
        return out.toString()
    }

    private fun textWidth(font: PDType0Font, size: Float, text: String): Float =
        runCatching { font.getStringWidth(safe(font, text)) * size / 1000f }
            .getOrDefault(text.length * size * 0.5f)

    private fun wrap(font: PDType0Font, size: Float, text: String, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        for (raw in normalized.split('\n')) {
            val paragraph = safe(font, raw)
            if (paragraph.isEmpty()) {
                result += ""
                continue
            }
            var line = StringBuilder()
            for (word in paragraph.split(' ')) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (textWidth(font, size, candidate) <= maxWidth) {
                    line = StringBuilder(candidate)
                    continue
                }
                if (line.isNotEmpty()) {
                    result += line.toString()
                    line = StringBuilder()
                }
                if (textWidth(font, size, word) <= maxWidth) {
                    line = StringBuilder(word)
                } else {
                    for (ch in word) {
                        val test = line.toString() + ch
                        if (line.isNotEmpty() && textWidth(font, size, test) > maxWidth) {
                            result += line.toString()
                            line = StringBuilder().append(ch)
                        } else {
                            line.append(ch)
                        }
                    }
                }
            }
            result += line.toString()
        }
        return result
    }

    /**
     * Matrix that draws text upright at displayed coordinates ([dx] from the left, [dy] from
     * the top) on a page with the given [rotation] (clockwise degrees).
     */
    private fun textMatrix(
        rotation: Int,
        dx: Float,
        dy: Float,
        cropW: Float,
        cropH: Float,
        offX: Float,
        offY: Float,
    ): Matrix {
        val a: Float
        val b: Float
        val c: Float
        val d: Float
        val e: Float
        val f: Float
        when (rotation) {
            90 -> {
                a = 0f; b = 1f; c = -1f; d = 0f
                e = dy; f = dx
            }
            180 -> {
                a = -1f; b = 0f; c = 0f; d = -1f
                e = cropW - dx; f = dy
            }
            270 -> {
                a = 0f; b = -1f; c = 1f; d = 0f
                e = cropW - dy; f = cropH - dx
            }
            else -> {
                a = 1f; b = 0f; c = 0f; d = 1f
                e = dx; f = cropH - dy
            }
        }
        return Matrix(a, b, c, d, e + offX, f + offY)
    }

    private fun awtColor(name: String): AwtColor = when (name) {
        "darkGray" -> AwtColor(64, 64, 64)
        "gray" -> AwtColor(128, 128, 128)
        "blue" -> AwtColor(31, 63, 159)
        "red" -> AwtColor(176, 0, 0)
        else -> AwtColor.BLACK
    }
}
