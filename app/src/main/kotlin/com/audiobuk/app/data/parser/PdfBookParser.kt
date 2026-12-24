package com.audiobuk.app.data.parser

import android.graphics.Bitmap
import com.audiobuk.app.data.model.BookFormat
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

class PdfBookParser : BookParser {
    override suspend fun parse(inputStream: InputStream, fallbackTitle: String): ParsedBook =
        withContext(Dispatchers.IO) {
            val document = try {
                PDDocument.load(inputStream)
            } catch (e: Exception) {
                throw BookParseException("Could not open PDF file. It may be corrupted or password-protected.", e)
            }

            document.use { pdf ->
                val pageCount = pdf.numberOfPages
                if (pageCount == 0) {
                    throw BookParseException("This PDF contains no pages.")
                }

                val info = pdf.documentInformation
                val title = info?.title?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackTitle
                val author = info?.author?.trim().orEmpty()

                val outlineEntries = extractOutlineEntries(pdf)
                val stripper = PDFTextStripper().apply {
                    sortByPosition = true
                }

                val rawPages = ArrayList<String>(pageCount)
                for (pageNumber in 1..pageCount) {
                    ensureActive()
                    stripper.startPage = pageNumber
                    stripper.endPage = pageNumber
                    rawPages.add(stripper.getText(pdf).orEmpty())
                }

                if (rawPages.all { it.isBlank() }) {
                    throw BookParseException(
                        "No selectable text found in this PDF. Scanned image-only PDFs are not supported yet."
                    )
                }

                val cleanedPages = BookTextCleaner.stripRepeatedHeadersAndFooters(rawPages)
                val chapters = ChapterSplitter.splitPages(
                    pages = cleanedPages,
                    outlineEntries = outlineEntries,
                    fallbackTitle = title,
                )

                if (chapters.isEmpty()) {
                    throw BookParseException("No readable chapters could be extracted from this PDF.")
                }

                val coverBytes = renderFirstPageThumbnail(pdf)

                ParsedBook(
                    title = title,
                    author = author,
                    format = BookFormat.PDF,
                    chapters = chapters,
                    coverBytes = coverBytes,
                    coverExtension = "jpg",
                )
            }
        }

    private fun extractOutlineEntries(document: PDDocument): List<OutlineEntry> {
        val root = document.documentCatalog?.documentOutline ?: return emptyList()
        val entries = mutableListOf<OutlineEntry>()

        fun traverse(item: PDOutlineItem?) {
            var current = item
            while (current != null) {
                val title = current.title?.trim()
                if (!title.isNullOrEmpty()) {
                    val page = runCatching { current.findDestinationPage(document) }.getOrNull()
                    val pageIndex = if (page != null) document.pages.indexOf(page) else -1
                    if (pageIndex >= 0) {
                        entries.add(OutlineEntry(title = title, startPageIndex = pageIndex))
                    }
                }
                if (current.hasChildren()) {
                    traverse(current.firstChild)
                }
                current = current.nextSibling
            }
        }

        traverse(root.firstChild)
        return entries
    }

    private fun renderFirstPageThumbnail(document: PDDocument): ByteArray? =
        runCatching {
            val renderer = PDFRenderer(document)
            val rendered = renderer.renderImageWithDPI(0, COVER_RENDER_DPI, ImageType.RGB)
            val scaled = scaleBitmapToMaxWidth(rendered, MAX_COVER_WIDTH_PX)
            if (scaled !== rendered) {
                rendered.recycle()
            }
            val output = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, COVER_JPEG_QUALITY, output)
            scaled.recycle()
            output.toByteArray()
        }.getOrNull()

    private fun scaleBitmapToMaxWidth(bitmap: Bitmap, maxWidth: Int): Bitmap {
        if (bitmap.width <= maxWidth) return bitmap
        val ratio = maxWidth.toFloat() / bitmap.width.toFloat()
        val targetHeight = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, maxWidth, targetHeight, true)
    }

    companion object {
        private const val COVER_RENDER_DPI = 72f
        private const val MAX_COVER_WIDTH_PX = 360
        private const val COVER_JPEG_QUALITY = 82
    }
}
