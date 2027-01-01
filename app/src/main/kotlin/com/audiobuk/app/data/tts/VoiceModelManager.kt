package com.audiobuk.app.data.tts

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface VoiceDownloadState {
    data object Idle : VoiceDownloadState
    data class Downloading(val packId: String, val progress: Float) : VoiceDownloadState
    data class Extracting(val packId: String) : VoiceDownloadState
    data class Failed(val packId: String, val message: String) : VoiceDownloadState
}

class VoiceModelManager(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val modelsRootDir = File(appContext.filesDir, "tts_models")

    private val _selectedVoiceId = MutableStateFlow(loadSelectedVoiceId())
    val selectedVoiceId: StateFlow<String> = _selectedVoiceId.asStateFlow()

    private val _installedPackIds = MutableStateFlow(scanInstalledPackIds())
    val installedPackIds: StateFlow<Set<String>> = _installedPackIds.asStateFlow()

    private val _downloadState = MutableStateFlow<VoiceDownloadState>(VoiceDownloadState.Idle)
    val downloadState: StateFlow<VoiceDownloadState> = _downloadState.asStateFlow()

    fun installedVoices(): List<VoiceProfile> {
        val packs = _installedPackIds.value
        return VoiceModelCatalog.allVoices.filter { it.packId in packs }
    }

    fun selectVoice(voiceId: String) {
        val profile = VoiceModelCatalog.findVoiceById(voiceId) ?: return
        if (resolveInstalledVoice(profile.id) == null) return
        prefs.edit().putString(KEY_SELECTED_VOICE, profile.id).apply()
        _selectedVoiceId.value = profile.id
    }

    fun getActiveInstalledVoice(): InstalledVoiceFiles? {
        val selected = resolveInstalledVoice(_selectedVoiceId.value)
        if (selected != null) return selected
        return VoiceModelCatalog.allVoices.firstNotNullOfOrNull { resolveInstalledVoice(it.id) }
    }

    fun resolveInstalledVoice(voiceId: String): InstalledVoiceFiles? {
        val profile = VoiceModelCatalog.findVoiceById(voiceId) ?: return null
        val pack = VoiceModelCatalog.findPackById(profile.packId) ?: return null
        val dir = File(modelsRootDir, pack.id)
        if (!dir.isDirectory) return null

        val onnxFile = findFileRecursive(dir) { it.isFile && it.name.endsWith(".onnx") } ?: return null
        val tokensFile = findFileRecursive(dir) { it.isFile && it.name == "tokens.txt" } ?: return null
        val espeakDir = findFileRecursive(dir) { it.isDirectory && it.name == "espeak-ng-data" } ?: return null

        val voicesPath = if (pack.engineType == VoiceEngineType.KOKORO) {
            val voicesBin = findFileRecursive(dir) { it.isFile && it.name == "voices.bin" } ?: return null
            voicesBin.absolutePath
        } else {
            ""
        }

        val lexiconPath = if (pack.engineType == VoiceEngineType.KOKORO) {
            findFileRecursive(dir) { it.isFile && it.name == "lexicon-us-en.txt" }?.absolutePath.orEmpty()
        } else {
            ""
        }

        val lang = if (pack.engineType == VoiceEngineType.KOKORO && lexiconPath.isNotEmpty()) {
            "en"
        } else {
            ""
        }

        return InstalledVoiceFiles(
            profile = profile,
            pack = pack,
            modelPath = onnxFile.absolutePath,
            tokensPath = tokensFile.absolutePath,
            dataDirPath = espeakDir.absolutePath,
            voicesPath = voicesPath,
            lexiconPath = lexiconPath,
            lang = lang,
        )
    }

    suspend fun downloadPack(packId: String): Result<VoicePackSpec> = withContext(Dispatchers.IO) {
        val pack = VoiceModelCatalog.findPackById(packId)
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown voice pack: $packId"))

        if (_downloadState.value is VoiceDownloadState.Downloading ||
            _downloadState.value is VoiceDownloadState.Extracting
        ) {
            return@withContext Result.failure(IllegalStateException("Another voice download is already in progress."))
        }

        val tempArchive = File(appContext.cacheDir, "${pack.id}.tar.bz2.part")
        val stagingDir = File(modelsRootDir, "${pack.id}.staging")
        val targetDir = File(modelsRootDir, pack.id)

        try {
            modelsRootDir.mkdirs()
            tempArchive.delete()
            stagingDir.deleteRecursively()

            _downloadState.value = VoiceDownloadState.Downloading(pack.id, 0f)
            val actualSha256 = downloadArchive(pack.archiveUrl, tempArchive) { progress ->
                _downloadState.value = VoiceDownloadState.Downloading(pack.id, progress)
            }
            if (!actualSha256.equals(pack.sha256, ignoreCase = true)) {
                throw SecurityException("Voice archive checksum verification failed.")
            }

            ensureActive()
            _downloadState.value = VoiceDownloadState.Extracting(pack.id)
            stagingDir.mkdirs()
            extractTarBz2(tempArchive, stagingDir)

            targetDir.deleteRecursively()
            if (!stagingDir.renameTo(targetDir)) {
                stagingDir.copyRecursively(targetDir, overwrite = true)
                stagingDir.deleteRecursively()
            }

            val firstVoice = pack.voices.first()
            if (resolveInstalledVoice(firstVoice.id) == null) {
                throw IllegalStateException("Voice archive extracted without required model files.")
            }

            _installedPackIds.value = scanInstalledPackIds()
            selectVoice(firstVoice.id)
            _downloadState.value = VoiceDownloadState.Idle
            Result.success(pack)
        } catch (e: Exception) {
            stagingDir.deleteRecursively()
            val message = e.message ?: "Voice download failed"
            _downloadState.value = VoiceDownloadState.Failed(pack.id, message)
            Result.failure(e)
        } finally {
            tempArchive.delete()
        }
    }

    suspend fun deletePack(packId: String) = withContext(Dispatchers.IO) {
        File(modelsRootDir, packId).deleteRecursively()
        val updated = scanInstalledPackIds()
        _installedPackIds.value = updated

        val currentProfile = VoiceModelCatalog.findVoiceById(_selectedVoiceId.value)
        if (currentProfile == null || currentProfile.packId == packId) {
            val fallbackVoice = VoiceModelCatalog.allVoices.firstOrNull { it.packId in updated }
            val nextId = fallbackVoice?.id ?: VoiceModelCatalog.defaultVoice.id
            prefs.edit().putString(KEY_SELECTED_VOICE, nextId).apply()
            _selectedVoiceId.value = nextId
        }
    }

    fun clearDownloadError() {
        if (_downloadState.value is VoiceDownloadState.Failed) {
            _downloadState.value = VoiceDownloadState.Idle
        }
    }

    private fun loadSelectedVoiceId(): String {
        val stored = prefs.getString(KEY_SELECTED_VOICE, null)
        if (!stored.isNullOrBlank() && VoiceModelCatalog.findVoiceById(stored) != null) {
            return stored
        }
        return VoiceModelCatalog.defaultVoice.id
    }

    private fun scanInstalledPackIds(): Set<String> =
        VoiceModelCatalog.packs
            .filter { pack ->
                val firstVoice = pack.voices.firstOrNull() ?: return@filter false
                resolveInstalledVoice(firstVoice.id) != null
            }
            .map { it.id }
            .toSet()

    private suspend fun downloadArchive(
        urlString: String,
        destination: File,
        onProgress: (Float) -> Unit,
    ): String {
        var currentUrl = urlString
        var redirects = 0
        var connection: HttpURLConnection

        while (true) {
            val parsedUrl = URL(currentUrl)
            if (!parsedUrl.protocol.equals("https", ignoreCase = true)) {
                throw SecurityException("Refused non-HTTPS voice model URL.")
            }
            connection = (parsedUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                requestMethod = "GET"
            }
            val status = connection.responseCode
            if (status in 300..399) {
                val nextLocation = connection.getHeaderField("Location")
                    ?: throw IllegalStateException("Redirect missing Location header")
                val resolvedUrl = URL(parsedUrl, nextLocation).toString()
                connection.disconnect()
                currentUrl = resolvedUrl
                redirects++
                if (redirects > 5) throw IllegalStateException("Too many redirects while downloading voice model")
            } else if (status == HttpURLConnection.HTTP_OK) {
                break
            } else {
                connection.disconnect()
                throw IllegalStateException("Download failed with HTTP $status")
            }
        }

        val digest = MessageDigest.getInstance("SHA-256")
        try {
            val totalBytes = connection.contentLengthLong
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var lastReported = -1
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            val percent = ((downloaded * 100) / totalBytes).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }

        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun extractTarBz2(archiveFile: File, outputDir: File) {
        val canonicalRoot = outputDir.canonicalPath + File.separator
        var entryCount = 0
        var totalExtractedBytes = 0L

        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                BZip2CompressorInputStream(bis).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val entry = tarIn.nextEntry ?: break
                            entryCount++
                            if (entryCount > MAX_ARCHIVE_ENTRIES) {
                                throw SecurityException("Voice archive contains too many entries.")
                            }
                            if (entry.isSymbolicLink || entry.isLink) {
                                continue
                            }
                            val target = File(outputDir, entry.name)
                            if (!target.canonicalPath.startsWith(canonicalRoot)) {
                                throw SecurityException("Blocked unsafe archive path: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                target.mkdirs()
                            } else if (entry.isFile) {
                                target.parentFile?.mkdirs()
                                FileOutputStream(target).use { out ->
                                    while (true) {
                                        val count = tarIn.read(buffer)
                                        if (count <= 0) break
                                        totalExtractedBytes += count
                                        if (totalExtractedBytes > MAX_EXTRACTED_BYTES) {
                                            throw SecurityException("Voice archive exceeds maximum extracted size.")
                                        }
                                        out.write(buffer, 0, count)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun findFileRecursive(root: File, predicate: (File) -> Boolean): File? {
        val children = root.listFiles() ?: return null
        for (child in children) {
            if (predicate(child)) return child
        }
        for (child in children) {
            if (child.isDirectory) {
                val match = findFileRecursive(child, predicate)
                if (match != null) return match
            }
        }
        return null
    }

    companion object {
        private const val PREFS_NAME = "audiobuk_prefs"
        private const val KEY_SELECTED_VOICE = "selected_voice_model_id"
        private const val MAX_ARCHIVE_ENTRIES = 5_000
        private const val MAX_EXTRACTED_BYTES = 650L * 1024L * 1024L
    }
}
