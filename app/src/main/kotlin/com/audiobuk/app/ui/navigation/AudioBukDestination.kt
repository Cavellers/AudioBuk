package com.audiobuk.app.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object LibraryDestination : NavKey

@Serializable
data class BookDetailDestination(val bookId: Long) : NavKey

@Serializable
data class PlayerDestination(
    val bookId: Long,
    val initialChapterIndex: Int? = null,
    val initialPositionMs: Long? = null,
) : NavKey

@Serializable
data class PronunciationsDestination(val bookId: Long) : NavKey

@Serializable
data object SettingsDestination : NavKey
