package com.audiobuk.app.data.parser

import com.audiobuk.app.data.model.BookFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

class EpubBookParser : BookParser {
    override suspend fun parse(inputStream: InputStream, fallbackTitle: String): ParsedBook =
        withContext(Dispatchers.IO) {
            val entries = readZipEntries(inputStream)
            if (entries.isEmpty()) {
                throw BookParseException("The selected EPUB file is empty or corrupted.")
            }

            if (hasUnsupportedDrm(entries)) {
                throw BookParseException("This EPUB appears to be DRM-protected and cannot be imported.")
            }

            val opfPath = findOpfPath(entries)
                ?: throw BookParseException("Could not locate the EPUB package document (OPF).")
            val opfBytes = entries[opfPath]
                ?: throw BookParseException("EPUB package file '$opfPath' is missing from archive.")

            val opfDir = parentDirectory(opfPath)
            val opfDoc = Jsoup.parse(opfBytes.toString(StandardCharsets.UTF_8), "", Parser.xmlParser())

            val title = opfDoc.selectFirst("dc|title, title")?.text()?.trim()
                ?.takeIf { it.isNotEmpty() } ?: fallbackTitle
            val author = opfDoc.select("dc|creator, creator")
                .map { it.text().trim() }
                .filter { it.isNotEmpty() }
                .joinToString(", ")

            val manifest = parseManifest(opfDoc, opfDir)
            val tocTitles = parseTocTitles(opfDoc, manifest, entries)
            val (coverBytes, coverExt) = extractCover(opfDoc, manifest, entries)

            val spineItems = parseSpine(opfDoc, manifest)
            val chapters = mutableListOf<ParsedChapter>()

            for (item in spineItems) {
                val htmlBytes = entries[item.resolvedPath] ?: continue
                val htmlDoc = Jsoup.parse(htmlBytes.toString(StandardCharsets.UTF_8))
                val text = extractChapterText(htmlDoc)
                if (text.length < MIN_CHAPTER_CHARS) continue

                val chapterTitle = tocTitles[item.resolvedPath]
                    ?: extractHeadingTitle(htmlDoc)
                    ?: "Chapter ${chapters.size + 1}"

                chapters.add(
                    ParsedChapter(
                        title = chapterTitle,
                        textContent = text,
                    )
                )
            }

            if (chapters.isEmpty()) {
                throw BookParseException("No readable chapter text was found in this EPUB.")
            }

            ParsedBook(
                title = title,
                author = author,
                format = BookFormat.EPUB,
                chapters = chapters,
                coverBytes = coverBytes,
                coverExtension = coverExt,
            )
        }

    private data class ManifestItem(
        val id: String,
        val resolvedPath: String,
        val mediaType: String,
        val properties: Set<String>,
    )

    private fun readZipEntries(inputStream: InputStream): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        var totalArchiveBytes = 0L
        var entryCount = 0
        ZipInputStream(inputStream).use { zip ->
            val buffer = ByteArray(8192)
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ARCHIVE_ENTRIES) {
                    throw BookParseException("EPUB archive contains too many entries.")
                }
                if (!entry.isDirectory) {
                    val normalizedName = normalizePath(entry.name)
                    val out = ByteArrayOutputStream()
                    var entryBytes = 0
                    while (true) {
                        val read = zip.read(buffer)
                        if (read <= 0) break
                        entryBytes += read
                        if (entryBytes > MAX_ENTRY_BYTES) break
                        totalArchiveBytes += read
                        if (totalArchiveBytes > MAX_TOTAL_ARCHIVE_BYTES) {
                            throw BookParseException("EPUB archive exceeds the maximum supported decompressed size.")
                        }
                        out.write(buffer, 0, read)
                    }
                    if (entryBytes <= MAX_ENTRY_BYTES) {
                        result[normalizedName] = out.toByteArray()
                    }
                }
                zip.closeEntry()
            }
        }
        return result
    }

    private fun hasUnsupportedDrm(entries: Map<String, ByteArray>): Boolean {
        val encryptionBytes = entries["META-INF/encryption.xml"] ?: return false
        val xml = encryptionBytes.toString(StandardCharsets.UTF_8)
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val cipherRefs = doc.select("CipherReference").map { it.attr("URI").lowercase() }
        if (cipherRefs.isEmpty()) return false
        return cipherRefs.any { uri ->
            !uri.endsWith(".ttf") && !uri.endsWith(".otf") && !uri.endsWith(".woff") && !uri.endsWith(".woff2")
        }
    }

    private fun findOpfPath(entries: Map<String, ByteArray>): String? {
        val containerBytes = entries["META-INF/container.xml"]
        if (containerBytes != null) {
            val doc = Jsoup.parse(containerBytes.toString(StandardCharsets.UTF_8), "", Parser.xmlParser())
            val fullPath = doc.selectFirst("rootfile[full-path]")?.attr("full-path")
            if (!fullPath.isNullOrBlank()) {
                return normalizePath(fullPath)
            }
        }
        return entries.keys.firstOrNull { it.endsWith(".opf", ignoreCase = true) }
    }

    private fun parseManifest(opfDoc: Document, opfDir: String): Map<String, ManifestItem> {
        val map = LinkedHashMap<String, ManifestItem>()
        for (element in opfDoc.select("manifest > item")) {
            val id = element.attr("id").trim()
            val href = element.attr("href").trim()
            if (id.isEmpty() || href.isEmpty()) continue
            val mediaType = element.attr("media-type").trim().lowercase()
            val properties = element.attr("properties")
                .split(Regex("""\s+"""))
                .filter { it.isNotBlank() }
                .toSet()
            map[id] = ManifestItem(
                id = id,
                resolvedPath = resolveRelativePath(opfDir, href),
                mediaType = mediaType,
                properties = properties,
            )
        }
        return map
    }

    private fun parseSpine(opfDoc: Document, manifest: Map<String, ManifestItem>): List<ManifestItem> {
        val allRefs = opfDoc.select("spine > itemref")
        val linearRefs = allRefs.filter { !it.attr("linear").equals("no", ignoreCase = true) }
        val activeRefs = if (linearRefs.isNotEmpty()) linearRefs else allRefs
        return activeRefs.mapNotNull { ref ->
            val item = manifest[ref.attr("idref").trim()] ?: return@mapNotNull null
            if (item.mediaType.contains("html") || item.mediaType.contains("xml")) item else null
        }
    }

    private fun parseTocTitles(
        opfDoc: Document,
        manifest: Map<String, ManifestItem>,
        entries: Map<String, ByteArray>,
    ): Map<String, String> {
        val titles = LinkedHashMap<String, String>()

        val navItem = manifest.values.firstOrNull { "nav" in it.properties }
        if (navItem != null) {
            val navBytes = entries[navItem.resolvedPath]
            if (navBytes != null) {
                val navDir = parentDirectory(navItem.resolvedPath)
                val navDoc = Jsoup.parse(navBytes.toString(StandardCharsets.UTF_8))
                val tocNav = navDoc.select("nav").firstOrNull { nav ->
                    nav.attr("epub:type").contains("toc", ignoreCase = true) ||
                        nav.attr("role").equals("doc-toc", ignoreCase = true)
                } ?: navDoc.selectFirst("nav")

                tocNav?.select("a[href]")?.forEach { link ->
                    val label = link.text().trim()
                    val href = stripFragment(link.attr("href"))
                    if (label.isNotEmpty() && href.isNotEmpty()) {
                        val resolved = resolveRelativePath(navDir, href)
                        titles.putIfAbsent(resolved, label)
                    }
                }
            }
        }

        if (titles.isNotEmpty()) return titles

        val spineTocId = opfDoc.selectFirst("spine")?.attr("toc")?.trim()
        val ncxItem = spineTocId?.let { manifest[it] }
            ?: manifest.values.firstOrNull { it.mediaType == "application/x-dtbncx+xml" }
        if (ncxItem != null) {
            val ncxBytes = entries[ncxItem.resolvedPath]
            if (ncxBytes != null) {
                val ncxDir = parentDirectory(ncxItem.resolvedPath)
                val ncxDoc = Jsoup.parse(ncxBytes.toString(StandardCharsets.UTF_8), "", Parser.xmlParser())
                ncxDoc.select("navPoint").forEach { point ->
                    val label = point.selectFirst("> navLabel > text")?.text()?.trim()
                    val src = point.selectFirst("> content[src]")?.attr("src")?.let(::stripFragment)
                    if (!label.isNullOrEmpty() && !src.isNullOrEmpty()) {
                        val resolved = resolveRelativePath(ncxDir, src)
                        titles.putIfAbsent(resolved, label)
                    }
                }
            }
        }

        return titles
    }

    private fun extractCover(
        opfDoc: Document,
        manifest: Map<String, ManifestItem>,
        entries: Map<String, ByteArray>,
    ): Pair<ByteArray?, String> {
        val coverFromProp = manifest.values.firstOrNull { "cover-image" in it.properties }
        val coverId = opfDoc.selectFirst("metadata > meta[name=cover]")?.attr("content")?.trim()
        val coverFromMeta = coverId?.let { manifest[it] }
        val coverFallback = manifest.values.firstOrNull { item ->
            item.mediaType.startsWith("image/") &&
                (item.id.contains("cover", ignoreCase = true) ||
                    item.resolvedPath.contains("cover", ignoreCase = true))
        }

        val item = coverFromProp ?: coverFromMeta ?: coverFallback ?: return null to "jpg"
        val bytes = entries[item.resolvedPath] ?: return null to "jpg"
        val ext = when {
            item.mediaType.contains("png") -> "png"
            item.mediaType.contains("webp") -> "webp"
            else -> "jpg"
        }
        return bytes to ext
    }

    private fun extractHeadingTitle(doc: Document): String? {
        val heading = doc.selectFirst("h1, h2, h3")?.text()?.trim()
        if (!heading.isNullOrEmpty() && heading.length <= 120) {
            return heading
        }
        val titleTag = doc.title().trim()
        return titleTag.takeIf { it.isNotEmpty() && it.length <= 120 }
    }

    private fun extractChapterText(doc: Document): String {
        doc.select("script, style, nav, svg, noscript").remove()
        val body = doc.body()

        val blocks = body.select("h1, h2, h3, h4, p, li, blockquote")
            .filter { element -> element.parents().none { it.tagName() in BLOCK_TAGS } }
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }

        val raw = if (blocks.isNotEmpty()) {
            blocks.joinToString("\n\n")
        } else {
            body.text()
        }
        return BookTextCleaner.cleanForNarration(raw)
    }

    private fun resolveRelativePath(baseDir: String, relativeHref: String): String {
        val decoded = runCatching {
            URLDecoder.decode(stripFragment(relativeHref), StandardCharsets.UTF_8.name())
        }.getOrElse { stripFragment(relativeHref) }

        val combined = if (baseDir.isEmpty() || decoded.startsWith("/")) {
            decoded
        } else {
            "$baseDir/$decoded"
        }
        return normalizePath(combined)
    }

    private fun normalizePath(path: String): String {
        val segments = mutableListOf<String>()
        for (segment in path.replace('\\', '/').split('/')) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                else -> segments.add(segment)
            }
        }
        return segments.joinToString("/")
    }

    private fun parentDirectory(path: String): String {
        val idx = path.lastIndexOf('/')
        return if (idx > 0) path.substring(0, idx) else ""
    }

    private fun stripFragment(href: String): String = href.substringBefore('#').trim()

    companion object {
        private const val MIN_CHAPTER_CHARS = 30
        private const val MAX_ENTRY_BYTES = 15 * 1024 * 1024
        private const val MAX_TOTAL_ARCHIVE_BYTES = 80L * 1024L * 1024L
        private const val MAX_ARCHIVE_ENTRIES = 2_000
        private val BLOCK_TAGS = setOf("p", "li", "blockquote", "h1", "h2", "h3", "h4")
    }
}
