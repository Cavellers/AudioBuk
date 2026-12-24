package com.audiobuk.app.data.parser

import java.io.InputStream

interface BookParser {
    suspend fun parse(inputStream: InputStream, fallbackTitle: String): ParsedBook
}

class BookParseException(message: String, cause: Throwable? = null) : Exception(message, cause)
