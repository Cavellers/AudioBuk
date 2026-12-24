package com.audiobuk.app.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.model.BookFormat
import com.audiobuk.app.data.parser.BookParseException
import com.audiobuk.app.data.parser.EpubBookParser
import com.audiobuk.app.data.parser.PdfBookParser
import com.audiobuk.app.data.tts.ChapterChunkStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class BookImportManager(
    private val context: Context,
    private val libraryRepository: LibraryRepository,
    private val chunkStore: ChapterChunkStore,
    private val pdfBookParser: PdfBookParser = PdfBookParser(),
    private val epubBookParser: EpubBookParser = EpubBookParser(),
) {
    suspend fun importBook(uri: Uri): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val contentResolver = context.contentResolver
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }

            val displayName = resolveDisplayName(uri)
            val mimeType = contentResolver.getType(uri).orEmpty()
            val format = detectFormat(displayName, mimeType)
                ?: throw BookParseException("Unsupported file format. Please choose a PDF or EPUB file.")

            val fallbackTitle = displayName
                .substringBeforeLast('.')
                .replace('_', ' ')
                .trim()
                .ifEmpty { "Untitled Book" }

            val parser = when (format) {
                BookFormat.PDF -> pdfBookParser
                BookFormat.EPUB -> epubBookParser
            }

            val parsedBook = contentResolver.openInputStream(uri)?.use { stream ->
                parser.parse(stream, fallbackTitle = fallbackTitle)
            } ?: throw BookParseException("Unable to read the selected file.")

            val coverPath = parsedBook.coverBytes?.let { bytes ->
                saveCoverImage(bytes, parsedBook.coverExtension)
            }

            val bookEntity = BookEntity(
                title = parsedBook.title,
                author = parsedBook.author,
                format = parsedBook.format,
                sourceUri = uri.toString(),
                coverPath = coverPath,
                totalChapters = parsedBook.chapters.size,
            )
            val chapterEntities = parsedBook.chapters.mapIndexed { index, chapter ->
                ChapterEntity(
                    bookId = 0L,
                    chapterIndex = index,
                    title = chapter.title,
                    textContent = chapter.textContent,
                )
            }

            libraryRepository.insertBookWithChapters(bookEntity, chapterEntities)
        }
    }

    suspend fun deleteBook(bookId: Long) = withContext(Dispatchers.IO) {
        val book = libraryRepository.getBook(bookId)
        val chapters = libraryRepository.getChapters(bookId)
        libraryRepository.deleteBook(bookId)

        book?.coverPath?.let { path ->
            runCatching { File(path).delete() }
        }
        chapters.forEach { chapter ->
            chapter.audioFilePath?.let { path ->
                runCatching { File(path).deleteRecursively() }
            }
        }
        chunkStore.deleteBookCache(bookId)
    }

    private fun resolveDisplayName(uri: Uri): String {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    val name = cursor.getString(index)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "book"
    }

    private fun detectFormat(displayName: String, mimeType: String): BookFormat? {
        val lowerName = displayName.lowercase()
        val lowerMime = mimeType.lowercase()
        return when {
            lowerMime == "application/pdf" || lowerName.endsWith(".pdf") -> BookFormat.PDF
            lowerMime == "application/epub+zip" || lowerName.endsWith(".epub") -> BookFormat.EPUB
            else -> null
        }
    }

    private fun saveCoverImage(bytes: ByteArray, extension: String): String? =
        runCatching {
            val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
            val safeExt = extension.lowercase().takeIf { it in setOf("jpg", "jpeg", "png", "webp") } ?: "jpg"
            val file = File(coversDir, "cover_${UUID.randomUUID()}.$safeExt")
            file.writeBytes(bytes)
            file.absolutePath
        }.getOrNull()
}
