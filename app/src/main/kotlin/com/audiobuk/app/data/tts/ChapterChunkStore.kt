package com.audiobuk.app.data.tts

import java.io.File

data class CachedAudioChunk(
    val chunkIndex: Int,
    val file: File,
    val durationMs: Long,
)

class ChapterChunkStore(
    private val cacheRootDir: File,
) {
    private val manifestLock = Any()

    fun chapterDir(bookId: Long, voiceId: String, chapterId: Long): File =
        File(File(File(cacheRootDir, "book_$bookId"), sanitizePathSegment(voiceId)), "chapter_$chapterId")

    fun bookDir(bookId: Long): File = File(cacheRootDir, "book_$bookId")

    fun loadCachedChunks(bookId: Long, voiceId: String, chapterId: Long): Map<Int, CachedAudioChunk> =
        synchronized(manifestLock) {
            val dir = chapterDir(bookId, voiceId, chapterId)
            val manifestFile = File(dir, MANIFEST_FILENAME)
            if (!manifestFile.isFile) return emptyMap()

            val lines = manifestFile.readLines()
            if (lines.firstOrNull()?.trim() != MANIFEST_VERSION_HEADER) {
                clearChapterDirLocked(dir)
                return emptyMap()
            }

            val result = LinkedHashMap<Int, CachedAudioChunk>()
            lines.drop(1).forEach { line ->
                val parts = line.split('\t')
                if (parts.size == 3) {
                    val index = parts[0].toIntOrNull()
                    val fileName = parts[1]
                    val durationMs = parts[2].toLongOrNull()
                    if (index != null && durationMs != null && durationMs > 0L) {
                        val audioFile = File(dir, fileName)
                        if (audioFile.isFile && audioFile.length() > 0L) {
                            result[index] = CachedAudioChunk(index, audioFile, durationMs)
                        }
                    }
                }
            }
            result
        }

    fun getCachedChunk(bookId: Long, voiceId: String, chapterId: Long, chunkIndex: Int): CachedAudioChunk? =
        loadCachedChunks(bookId, voiceId, chapterId)[chunkIndex]

    fun recordChunk(
        bookId: Long,
        voiceId: String,
        chapterId: Long,
        chunkIndex: Int,
        audioFile: File,
        durationMs: Long,
    ) = synchronized(manifestLock) {
        val dir = chapterDir(bookId, voiceId, chapterId).apply { mkdirs() }
        val existing = loadCachedChunks(bookId, voiceId, chapterId).toMutableMap()
        existing[chunkIndex] = CachedAudioChunk(chunkIndex, audioFile, durationMs)

        val tempManifest = File(dir, "$MANIFEST_FILENAME.tmp")
        val targetManifest = File(dir, MANIFEST_FILENAME)
        val rows = existing.values
            .sortedBy { it.chunkIndex }
            .joinToString("\n") { "${it.chunkIndex}\t${it.file.name}\t${it.durationMs}" }
        val content = if (rows.isEmpty()) {
            MANIFEST_VERSION_HEADER
        } else {
            "$MANIFEST_VERSION_HEADER\n$rows"
        }

        tempManifest.writeText(content)
        if (!tempManifest.renameTo(targetManifest)) {
            tempManifest.copyTo(targetManifest, overwrite = true)
            tempManifest.delete()
        }
    }

    fun isChapterFullyCached(
        bookId: Long,
        voiceId: String,
        chapterId: Long,
        expectedChunkCount: Int,
    ): Boolean {
        if (expectedChunkCount <= 0) return false
        val cached = loadCachedChunks(bookId, voiceId, chapterId)
        return cached.size >= expectedChunkCount
    }

    fun deleteBookCache(bookId: Long) {
        synchronized(manifestLock) {
            bookDir(bookId).deleteRecursively()
        }
    }

    private fun clearChapterDirLocked(dir: File) {
        dir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.startsWith("chunk_") || file.name.startsWith(MANIFEST_FILENAME))) {
                file.delete()
            }
        }
    }

    private fun sanitizePathSegment(value: String): String =
        value.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")

    companion object {
        private const val MANIFEST_FILENAME = "manifest.tsv"
        private const val MANIFEST_VERSION_HEADER = "#chunk_v2"
    }
}
