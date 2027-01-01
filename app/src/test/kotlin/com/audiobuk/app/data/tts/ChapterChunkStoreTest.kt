package com.audiobuk.app.data.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ChapterChunkStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun isolatesCachedChunksPerVoiceModel() {
        val store = ChapterChunkStore(tempFolder.newFolder("audio_cache"))
        val lessacDir = store.chapterDir(1L, "vits-piper-en_US-lessac-medium", 10L).apply { mkdirs() }
        val alanDir = store.chapterDir(1L, "vits-piper-en_GB-alan-medium", 10L).apply { mkdirs() }

        val lessacChunk = File(lessacDir, "chunk_0000.m4a").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val alanChunk = File(alanDir, "chunk_0000.m4a").apply { writeBytes(byteArrayOf(4, 5, 6, 7)) }

        store.recordChunk(1L, "vits-piper-en_US-lessac-medium", 10L, 0, lessacChunk, 3_100L)
        store.recordChunk(1L, "vits-piper-en_GB-alan-medium", 10L, 0, alanChunk, 2_800L)

        val fetchedLessac = store.getCachedChunk(1L, "vits-piper-en_US-lessac-medium", 10L, 0)
        val fetchedAlan = store.getCachedChunk(1L, "vits-piper-en_GB-alan-medium", 10L, 0)

        assertNotNull(fetchedLessac)
        assertNotNull(fetchedAlan)
        assertEquals(3_100L, fetchedLessac!!.durationMs)
        assertEquals(2_800L, fetchedAlan!!.durationMs)
        assertTrue(store.isChapterFullyCached(1L, "vits-piper-en_US-lessac-medium", 10L, 1))
        assertFalse(store.isChapterFullyCached(1L, "vits-piper-en_US-amy-medium", 10L, 1))

        store.deleteBookCache(1L)
        assertNull(store.getCachedChunk(1L, "vits-piper-en_US-lessac-medium", 10L, 0))
    }

    @Test
    fun invalidatesOutdatedManifestVersionsAndRebuildsCleanly() {
        val store = ChapterChunkStore(tempFolder.newFolder("legacy_cache"))
        val dir = store.chapterDir(2L, "kokoro-multi-lang-v1_0:3", 20L).apply { mkdirs() }
        val legacyChunk = File(dir, "chunk_0000.m4a").apply { writeBytes(byteArrayOf(9, 8, 7)) }
        File(dir, "manifest.tsv").writeText("#chunk_v2\n0\tchunk_0000.m4a\t4200")

        assertTrue(store.loadCachedChunks(2L, "kokoro-multi-lang-v1_0:3", 20L).isEmpty())
        assertFalse(legacyChunk.exists())

        val freshChunk = File(dir, "chunk_0000.m4a").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        store.recordChunk(2L, "kokoro-multi-lang-v1_0:3", 20L, 0, freshChunk, 1_900L)

        val loaded = store.getCachedChunk(2L, "kokoro-multi-lang-v1_0:3", 20L, 0)
        assertNotNull(loaded)
        assertEquals(1_900L, loaded!!.durationMs)
    }
}
