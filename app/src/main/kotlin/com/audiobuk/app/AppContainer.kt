package com.audiobuk.app

import android.content.Context
import com.audiobuk.app.data.local.AudioBukDatabase
import com.audiobuk.app.data.repository.LibraryRepository
import com.audiobuk.app.data.repository.RoomLibraryRepository

class AppContainer(context: Context) {
    val database: AudioBukDatabase = AudioBukDatabase.create(context)
    val libraryRepository: LibraryRepository = RoomLibraryRepository(database)
}
