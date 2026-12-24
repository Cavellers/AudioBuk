package com.audiobuk.app

import android.content.Context
import com.audiobuk.app.data.local.AudioBukDatabase
import com.audiobuk.app.data.repository.BookImportManager
import com.audiobuk.app.data.repository.LibraryRepository
import com.audiobuk.app.data.repository.RoomLibraryRepository
import com.audiobuk.app.data.tts.ChapterCacheScheduler
import com.audiobuk.app.data.tts.ChapterSynthesizer
import com.audiobuk.app.data.tts.SherpaOnnxSynthesizer
import com.audiobuk.app.data.tts.VoiceModelManager
import com.audiobuk.app.playback.AudiobookPlaybackController
import com.audiobuk.app.playback.SleepTimerManager

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database: AudioBukDatabase = AudioBukDatabase.create(appContext)
    val libraryRepository: LibraryRepository = RoomLibraryRepository(database)
    val bookImportManager: BookImportManager = BookImportManager(appContext, libraryRepository)
    val voiceModelManager: VoiceModelManager = VoiceModelManager(appContext)
    val chapterSynthesizer: ChapterSynthesizer = SherpaOnnxSynthesizer(appContext, voiceModelManager)
    val chapterCacheScheduler: ChapterCacheScheduler = ChapterCacheScheduler(appContext, libraryRepository)

    val sleepTimerManager: SleepTimerManager = SleepTimerManager(
        onTimerExpired = { playbackController.pause() },
    )

    val playbackController: AudiobookPlaybackController = AudiobookPlaybackController(
        context = appContext,
        libraryRepository = libraryRepository,
        chapterCacheScheduler = chapterCacheScheduler,
        voiceModelManager = voiceModelManager,
        shouldStopAfterChapter = { sleepTimerManager.consumeEndOfChapterStop() },
    )
}
