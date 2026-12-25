package com.audiobuk.app.data.parser

import com.audiobuk.app.data.model.BookFormat
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubBookParserTest {
    private val parser = EpubBookParser()

    @Test
    fun parsesEpub2MetadataCoverAndChaptersFromNcx() = runTest {
        val fakeCover = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val epubBytes = buildZip(
            mapOf(
                "META-INF/container.xml" to """
                    <?xml version="1.0"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "OEBPS/content.opf" to """
                    <?xml version="1.0" encoding="utf-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>The Lighthouse Keeper</dc:title>
                        <dc:creator>Clara Vance</dc:creator>
                        <meta name="cover" content="cover-img"/>
                      </metadata>
                      <manifest>
                        <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                        <item id="cover-img" href="images/cover.jpg" media-type="image/jpeg"/>
                        <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="ch2" href="text/ch2.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine toc="ncx">
                        <itemref idref="ch1"/>
                        <itemref idref="ch2"/>
                      </spine>
                    </package>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "OEBPS/toc.ncx" to """
                    <?xml version="1.0" encoding="utf-8"?>
                    <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/">
                      <navMap>
                        <navPoint id="p1"><navLabel><text>1. Fog Over the Pier</text></navLabel><content src="text/ch1.xhtml"/></navPoint>
                        <navPoint id="p2"><navLabel><text>2. The Lantern Room</text></navLabel><content src="text/ch2.xhtml"/></navPoint>
                      </navMap>
                    </ncx>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "OEBPS/images/cover.jpg" to fakeCover,
                "OEBPS/text/ch1.xhtml" to """
                    <html><body>
                      <h1>Chapter One</h1>
                      <p>The tide crept silently around the stone breakwater before dawn.</p>
                      <p>Every bell buoy along the channel answered the wind.</p>
                    </body></html>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "OEBPS/text/ch2.xhtml" to """
                    <html><body>
                      <h1>Chapter Two</h1>
                      <p>Up in the glass lantern room, the brass gears turned steadily through the night.</p>
                    </body></html>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
            )
        )

        val parsed = parser.parse(ByteArrayInputStream(epubBytes), fallbackTitle = "Fallback")

        assertEquals("The Lighthouse Keeper", parsed.title)
        assertEquals("Clara Vance", parsed.author)
        assertEquals(BookFormat.EPUB, parsed.format)
        assertArrayEquals(fakeCover, parsed.coverBytes)
        assertEquals(2, parsed.chapters.size)
        assertEquals("1. Fog Over the Pier", parsed.chapters[0].title)
        assertTrue(parsed.chapters[0].textContent.contains("stone breakwater"))
        assertEquals("2. The Lantern Room", parsed.chapters[1].title)
        assertTrue(parsed.chapters[1].textContent.contains("brass gears"))
    }

    @Test(expected = BookParseException::class)
    fun rejectsDrmEncryptedEpub() = runTest {
        val epubBytes = buildZip(
            mapOf(
                "META-INF/encryption.xml" to """
                    <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <EncryptedData><CipherData><CipherReference URI="OEBPS/ch1.xhtml"/></CipherData></EncryptedData>
                    </encryption>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
            )
        )

        parser.parse(ByteArrayInputStream(epubBytes), fallbackTitle = "Locked")
    }

    @Test(expected = BookParseException::class)
    fun rejectsArchiveExceedingEntryLimit() = runTest {
        val entries = (1..2005).associate { idx ->
            "OEBPS/file_$idx.txt" to byteArrayOf(0x41)
        }
        parser.parse(ByteArrayInputStream(buildZip(entries)), fallbackTitle = "Oversized")
    }

    @Test
    fun mergesUnlabeledContinuationSplitsRepeatingBookTitle() = runTest {
        val epubBytes = buildZip(
            mapOf(
                "META-INF/container.xml" to """
                    <?xml version="1.0"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "content.opf" to """
                    <?xml version="1.0" encoding="utf-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Northern Harbor</dc:title>
                        <dc:creator>Clara Vance</dc:creator>
                      </metadata>
                      <manifest>
                        <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                        <item id="p1a" href="part1_split_000.xhtml" media-type="application/xhtml+xml"/>
                        <item id="p1b" href="part1_split_001.xhtml" media-type="application/xhtml+xml"/>
                        <item id="p2a" href="part2_split_000.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine toc="ncx">
                        <itemref idref="p1a"/>
                        <itemref idref="p1b"/>
                        <itemref idref="p2a"/>
                      </spine>
                    </package>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "toc.ncx" to """
                    <?xml version="1.0" encoding="utf-8"?>
                    <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/">
                      <navMap>
                        <navPoint id="n1"><navLabel><text>Book One</text></navLabel><content src="part1_split_000.xhtml"/></navPoint>
                        <navPoint id="n2"><navLabel><text>Book Two</text></navLabel><content src="part2_split_000.xhtml"/></navPoint>
                      </navMap>
                    </ncx>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "part1_split_000.xhtml" to """
                    <html><head><title>Northern Harbor</title></head><body>
                      <h1>Book One</h1>
                      <p>The first half of the opening section begins quietly at dawn.</p>
                    </body></html>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "part1_split_001.xhtml" to """
                    <html><head><title>Northern Harbor</title></head><body>
                      <p>The continuation picks up immediately on the next line of the scene.</p>
                    </body></html>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "part2_split_000.xhtml" to """
                    <html><head><title>Northern Harbor</title></head><body>
                      <h1>Book Two</h1>
                      <p>Weeks later, the winter ships finally returned to the outer bay.</p>
                    </body></html>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
            )
        )

        val parsed = parser.parse(ByteArrayInputStream(epubBytes), fallbackTitle = "Fallback")

        assertEquals(2, parsed.chapters.size)
        assertEquals("Book One", parsed.chapters[0].title)
        assertTrue(parsed.chapters[0].textContent.contains("first half"))
        assertTrue(parsed.chapters[0].textContent.contains("continuation picks up"))
        assertEquals("Book Two", parsed.chapters[1].title)
    }

    @Test
    fun splitsOversizedSectionsAlongSceneBreaksIntoNumberedParts() = runTest {
        val sceneParagraph = "Ships drifted quietly past the outer reef while the harbor bells rang through the mist. "
            .repeat(180)
            .trim()
        val largeHtml = """
            <html><head><title>Long Voyage</title></head><body>
              <h1>Book One</h1>
              <p>$sceneParagraph</p>
              <p>= = = = = =</p>
              <p>$sceneParagraph</p>
              <hr/>
              <p>$sceneParagraph</p>
              <p>* * *</p>
              <p>$sceneParagraph</p>
            </body></html>
        """.trimIndent()

        val epubBytes = buildZip(
            mapOf(
                "META-INF/container.xml" to """
                    <?xml version="1.0"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "content.opf" to """
                    <?xml version="1.0" encoding="utf-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Long Voyage</dc:title>
                      </metadata>
                      <manifest>
                        <item id="ch1" href="book1.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="ch1"/>
                      </spine>
                    </package>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                "book1.xhtml" to largeHtml.toByteArray(StandardCharsets.UTF_8),
            )
        )

        val parsed = parser.parse(ByteArrayInputStream(epubBytes), fallbackTitle = "Fallback")

        assertTrue("Expected oversized section to split into multiple parts", parsed.chapters.size >= 3)
        assertEquals("Book One — Part 1", parsed.chapters[0].title)
        assertEquals("Book One — Part 2", parsed.chapters[1].title)
        assertTrue(parsed.chapters.none { it.textContent.contains("= = =") })
    }

    private fun buildZip(files: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
