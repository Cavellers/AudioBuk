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

sealed interface VoiceDownloadState {
    data object Idle : VoiceDownloadState
    data class Downloading(val modelId: String, val progress: Float) : VoiceDownloadState
    data class Extracting(val modelId: String) : VoiceDownloadState
    data class Failed(val modelId: String, val message: String) : VoiceDownloadState
}

class VoiceModelManager(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val modelsRootDir = File(appContext.filesDir, "tts_models")

    private val _selectedModelId = MutableStateFlow(loadSelectedModelId())
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    private val _installedModelIds = MutableStateFlow(scanInstalledModelIds())
    val installedModelIds: StateFlow<Set<String>> = _installedModelIds.asStateFlow()

    private val _downloadState = MutableStateFlow<VoiceDownloadState>(VoiceDownloadState.Idle)
    val downloadState: StateFlow<VoiceDownloadState> = _downloadState.asStateFlow()

    fun selectModel(modelId: String) {
        if (VoiceModelCatalog.findById(modelId) == null) return
        prefs.edit().putString(KEY_SELECTED_MODEL, modelId).apply()
        _selectedModelId.value = modelId
    }

    fun getActiveInstalledVoice(): InstalledVoiceFiles? {
        val selected = resolveInstalledVoice(_selectedModelId.value)
        if (selected != null) return selected
        return VoiceModelCatalog.models.firstNotNullOfOrNull { resolveInstalledVoice(it.id) }
    }

    fun resolveInstalledVoice(modelId: String): InstalledVoiceFiles? {
        val spec = VoiceModelCatalog.findById(modelId) ?: return null
        val dir = File(modelsRootDir, modelId)
        if (!dir.isDirectory) return null

        val onnxFile = findFileRecursive(dir) { it.isFile && it.name.endsWith(".onnx") } ?: return null
        val tokensFile = findFileRecursive(dir) { it.isFile && it.name == "tokens.txt" } ?: return null
        val espeakDir = findFileRecursive(dir) { it.isDirectory && it.name == "espeak-ng-data" } ?: return null

        return InstalledVoiceFiles(
            spec = spec,
            modelPath = onnxFile.absolutePath,
            tokensPath = tokensFile.absolutePath,
            dataDirPath = espeakDir.absolutePath,
        )
    }

    suspend fun downloadModel(modelId: String): Result<InstalledVoiceFiles> = withContext(Dispatchers.IO) {
        val spec = VoiceModelCatalog.findById(modelId)
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown voice model: $modelId"))

        if (_downloadState.value is VoiceDownloadState.Downloading ||
            _downloadState.value is VoiceDownloadState.Extracting
        ) {
            return@withContext Result.failure(IllegalStateException("Another voice download is already in progress."))
        }

        val tempArchive = File(appContext.cacheDir, "${spec.id}.tar.bz2.part")
        val stagingDir = File(modelsRootDir, "${spec.id}.staging")
        val targetDir = File(modelsRootDir, spec.id)

        try {
            modelsRootDir.mkdirs()
            tempArchive.delete()
            stagingDir.deleteRecursively()

            _downloadState.value = VoiceDownloadState.Downloading(spec.id, 0f)
            downloadArchive(spec.archiveUrl, tempArchive) { progress ->
                _downloadState.value = VoiceDownloadState.Downloading(spec.id, progress)
            }

            ensureActive()
            _downloadState.value = VoiceDownloadState.Extracting(spec.id)
            stagingDir.mkdirs()
            extractTarBz2(tempArchive, stagingDir)

            targetDir.deleteRecursively()
            if (!stagingDir.renameTo(targetDir)) {
                stagingDir.copyRecursively(targetDir, overwrite = true)
                stagingDir.deleteRecursively()
            }

            val installed = resolveInstalledVoice(spec.id)
                ?: throw IllegalStateException("Voice archive extracted without required model files.")

            _installedModelIds.value = scanInstalledModelIds()
            selectModel(spec.id)
            _downloadState.value = VoiceDownloadState.Idle
            Result.success(installed)
        } catch (e: Exception) {
            stagingDir.deleteRecursively()
            val message = e.message ?: "Voice download failed"
            _downloadState.value = VoiceDownloadState.Failed(spec.id, message)
            Result.failure(e)
        } finally {
            tempArchive.delete()
        }
    }

    suspend fun deleteModel(modelId: String) = withContext(Dispatchers.IO) {
        File(modelsRootDir, modelId).deleteRecursively()
        val updated = scanInstalledModelIds()
        _installedModelIds.value = updated
        if (_selectedModelId.value == modelId) {
            val fallback = updated.firstOrNull() ?: VoiceModelCatalog.defaultModel.id
            selectModel(fallback)
        }
    }

    fun clearDownloadError() {
        if (_downloadState.value is VoiceDownloadState.Failed) {
            _downloadState.value = VoiceDownloadState.Idle
        }
    }

    private fun loadSelectedModelId(): String =
        prefs.getString(KEY_SELECTED_MODEL, VoiceModelCatalog.defaultModel.id)
            ?: VoiceModelCatalog.defaultModel.id

    private fun scanInstalledModelIds(): Set<String> =
        VoiceModelCatalog.models
            .filter { resolveInstalledVoice(it.id) != null }
            .map { it.id }
            .toSet()

    private suspend fun downloadArchive(
        urlString: String,
        destination: File,
        onProgress: (Float) -> Unit,
    ) {
        var currentUrl = urlString
        var redirects = 0
        var connection: HttpURLConnection

        while (true) {
            connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                requestMethod = "GET"
            }
            val status = connection.responseCode
            if (status in 300..399) {
                val nextLocation = connection.getHeaderField("Location")
                    ?: throw IllegalStateException("Redirect missing Location header")
                connection.disconnect()
                currentUrl = nextLocation
                redirects++
                if (redirects > 5) throw IllegalStateException("Too many redirects while downloading voice model")
            } else if (status == HttpURLConnection.HTTP_OK) {
                break
            } else {
                connection.disconnect()
                throw IllegalStateException("Download failed with HTTP $status")
            }
        }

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
    }

    private fun extractTarBz2(archiveFile: File, outputDir: File) {
        val canonicalRoot = outputDir.canonicalPath + File.separator
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                BZip2CompressorInputStream(bis).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val entry = tarIn.nextEntry ?: break
                            val target = File(outputDir, entry.name)
                            if (!target.canonicalPath.startsWith(canonicalRoot)) {
                                throw SecurityException("Blocked unsafe archive path: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                target.mkdirs()
                            } else {
                                target.parentFile?.mkdirs()
                                FileOutputStream(target).use { out ->
                                    while (true) {
                                        val count = tarIn.read(buffer)
                                        if (count <= 0) break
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
        private const val KEY_SELECTED_MODEL = "selected_voice_model_id"
    }
}
