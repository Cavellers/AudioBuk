package com.audiobuk.app

import android.content.Context
import com.audiobuk.app.data.local.AudioBukDatabase
import com.audiobuk.app.data.repository.BookImportManager
import com.audiobuk.app.data.repository.LibraryRepository
import com.audiobuk.app.data.repository.RoomLibraryRepository
import com.audiobuk.app.data.tts.ChapterCacheScheduler
import com.audiobuk.app.data.tts.ChapterChunkStore
import com.audiobuk.app.data.tts.ChapterSynthesizer
import com.audiobuk.app.data.tts.PronunciationPreviewPlayer
import com.audiobuk.app.data.tts.SherpaOnnxSynthesizer
import com.audiobuk.app.data.tts.VoiceModelManager
import com.audiobuk.app.playback.AudiobookPlaybackController
import com.audiobuk.app.playback.SleepTimerManager
import java.io.File

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database: AudioBukDatabase = AudioBukDatabase.create(appContext)
    val libraryRepository: LibraryRepository = RoomLibraryRepository(database)
    val chapterChunkStore: ChapterChunkStore = ChapterChunkStore(File(appContext.filesDir, "audio_cache"))
    val bookImportManager: BookImportManager = BookImportManager(appContext, libraryRepository, chapterChunkStore)
    val voiceModelManager: VoiceModelManager = VoiceModelManager(appContext)
    val chapterSynthesizer: ChapterSynthesizer = SherpaOnnxSynthesizer(voiceModelManager, chapterChunkStore)
    val pronunciationPreviewPlayer: PronunciationPreviewPlayer = PronunciationPreviewPlayer(chapterSynthesizer)
    val chapterCacheScheduler: ChapterCacheScheduler = ChapterCacheScheduler(
        context = appContext,
        libraryRepository = libraryRepository,
        voiceModelManager = voiceModelManager,
        chunkStore = chapterChunkStore,
    )

    val sleepTimerManager: SleepTimerManager = SleepTimerManager(
        onTimerExpired = { playbackController.pause() },
    )

    val playbackController: AudiobookPlaybackController = AudiobookPlaybackController(
        context = appContext,
        libraryRepository = libraryRepository,
        chapterSynthesizer = chapterSynthesizer,
        chunkStore = chapterChunkStore,
        voiceModelManager = voiceModelManager,
        shouldStopAfterChapter = { sleepTimerManager.consumeEndOfChapterStop() },
    )
}
