package com.audiobuk.app.data.parser

import com.audiobuk.app.data.model.BookFormat

data class ParsedChapter(
    val title: String,
    val textContent: String,
)

data class ParsedBook(
    val title: String,
    val author: String,
    val format: BookFormat,
    val chapters: List<ParsedChapter>,
    val coverBytes: ByteArray? = null,
    val coverExtension: String = "jpg",
)
