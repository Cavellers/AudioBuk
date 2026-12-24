package com.audiobuk.app

import android.content.Context
import com.audiobuk.app.data.local.AudioBukDatabase
import com.audiobuk.app.data.repository.BookImportManager
import com.audiobuk.app.data.repository.LibraryRepository
import com.audiobuk.app.data.repository.RoomLibraryRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database: AudioBukDatabase = AudioBukDatabase.create(appContext)
    val libraryRepository: LibraryRepository = RoomLibraryRepository(database)
    val bookImportManager: BookImportManager = BookImportManager(appContext, libraryRepository)
}
