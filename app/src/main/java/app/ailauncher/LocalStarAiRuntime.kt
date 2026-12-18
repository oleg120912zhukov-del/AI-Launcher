package app.ailauncher

import android.content.Context
import android.net.Uri
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class LocalAiState(
    val downloaded: Boolean = false,
    val downloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val loading: Boolean = false,
    val ready: Boolean = false,
    val busy: Boolean = false,
    val error: String = ""
)

/** Local on-device Qwen runtime. The model is stored outside the APK. */
internal class LocalStarAiRuntime(context: Context) {
    private val appContext = context.applicationContext
    private val modelFile = File(appContext.filesDir, MODEL_FILE_NAME)
    private val executor = Executors.newSingleThreadExecutor()
    private val dispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val _state = MutableStateFlow(LocalAiState(downloaded = isModelFileValid()))
    val state: StateFlow<LocalAiState> = _state.asStateFlow()

    private var engine: Engine? = null
    private var conversation: Conversation? = null

    fun downloadModel() {
        if (_state.value.downloading || _state.value.downloaded) return
        scope.launch {
            _state.update { it.copy(downloading = true, downloadProgress = 0f, error = "") }
            try {
                withContext(Dispatchers.IO) { downloadModelFile() }
                _state.update { it.copy(downloaded = true, downloading = false, downloadProgress = 1f) }
                loadModelInternal()
            } catch (error: Exception) {
                _state.update { it.copy(downloading = false, error = error.message ?: "Не удалось скачать модель") }
            }
        }
    }

    fun load() {
        if (_state.value.loading || _state.value.ready) return
        scope.launch { runCatching { loadModelInternal() } }
    }

    fun importModel(uri: Uri) {
        if (_state.value.downloading || _state.value.loading) return
        scope.launch {
            val partialFile = File(appContext.filesDir, "$MODEL_FILE_NAME.import")
            _state.update { it.copy(downloading = true, downloadProgress = 0f, error = "") }
            try {
                withContext(Dispatchers.IO) {
                    val digest = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    val input = appContext.contentResolver.openInputStream(uri)
                        ?: throw IOException("Не удалось открыть выбранный файл")
                    input.use { source ->
                        partialFile.outputStream().buffered(128 * 1024).use { output ->
                            val buffer = ByteArray(128 * 1024)
                            while (true) {
                                val count = source.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > EXPECTED_MODEL_BYTES) throw IOException("Файл больше ожидаемого размера")
                                output.write(buffer, 0, count)
                                digest.update(buffer, 0, count)
                                _state.update { state ->
                                    state.copy(downloadProgress = (total.toFloat() / EXPECTED_MODEL_BYTES).coerceIn(0f, 0.99f))
                                }
                            }
                        }
                    }
                    if (total != EXPECTED_MODEL_BYTES) throw IOException("Неверный размер файла модели: $total байт")
                    val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualHash.equals(EXPECTED_MODEL_SHA256, ignoreCase = true)) {
                        throw IOException("Это не та модель или файл повреждён (SHA-256 не совпадает)")
                    }
                    if (modelFile.exists()) modelFile.delete()
                    if (!partialFile.renameTo(modelFile)) throw IOException("Не удалось сохранить модель")
                }
                _state.update { it.copy(downloaded = true, downloading = false, downloadProgress = 1f) }
                loadModelInternal()
            } catch (error: Exception) {
                partialFile.delete()
                _state.update { it.copy(downloading = false, error = error.message ?: "Не удалось импортировать модель") }
            }
        }
    }

    suspend fun generate(prompt: String): String = withContext(dispatcher) {
        if (conversation == null) loadModelInternal()
        val activeConversation = conversation ?: throw IllegalStateException("Модель не готова к работе")
        _state.update { it.copy(busy = true, error = "") }
        try {
            val answer = StringBuilder()
            activeConversation.sendMessageAsync(prompt).collect { chunk ->
                answer.append(chunk.toString())
            }
            answer.toString().trim().ifBlank { "Модель не сформировала ответ. Попробуй переформулировать вопрос." }
        } catch (error: Exception) {
            _state.update { it.copy(error = error.message ?: "Ошибка генерации") }
            throw error
        } finally {
            _state.update { it.copy(busy = false) }
        }
    }

    private suspend fun loadModelInternal() {
        if (conversation != null) return
        if (!isModelFileValid()) throw IOException("Файл модели не найден или повреждён. Скачай его заново.")
        _state.update { it.copy(loading = true, error = "") }
        try {
            if (!verifyModelChecksum()) {
                throw IOException("Контрольная сумма модели не совпадает. Импортируй или скачай файл заново.")
            }
            val candidate = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = appContext.cacheDir.absolutePath
                )
            )
            // Do not close candidate if initialize throws; LiteRT-LM documents that this is unsafe.
            candidate.initialize()
            engine = candidate
            conversation = candidate.createConversation(
                ConversationConfig(
                    thinkingConfig = ThinkingConfig(enableThinking = false, thinkingTokenBudget = 0),
                    systemInstruction = Contents.of(
                        "Ты — Звезда, полезный ассистент Android-лаунчера AI Launcher. Отвечай по-русски, ясно и кратко. Не утверждай, что выполнил действие, если приложение этого не сделало."
                    )
                )
            )
            _state.update { it.copy(downloaded = true, loading = false, ready = true, error = "") }
        } catch (error: Exception) {
            _state.update { it.copy(loading = false, ready = false, error = error.message ?: "Не удалось запустить модель") }
            throw error
        }
    }

    private fun isModelFileValid(): Boolean =
        modelFile.isFile && modelFile.length() == EXPECTED_MODEL_BYTES

    private fun verifyModelChecksum(): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        modelFile.inputStream().buffered(128 * 1024).use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
        return actualHash.equals(EXPECTED_MODEL_SHA256, ignoreCase = true)
    }

    private suspend fun downloadModelFile() {
        val partialFile = File(appContext.filesDir, "$MODEL_FILE_NAME.part")
        partialFile.delete()
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "AI-Launcher/0.3")
        }
        try {
            connection.connect()
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) throw IOException("Сервер модели ответил: HTTP $responseCode")
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            connection.inputStream.use { input ->
                partialFile.outputStream().buffered(128 * 1024).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        total += count
                        _state.update {
                            it.copy(downloadProgress = (total.toFloat() / EXPECTED_MODEL_BYTES).coerceIn(0f, 0.99f))
                        }
                    }
                }
            }
            if (total != EXPECTED_MODEL_BYTES) throw IOException("Размер модели не совпадает: получено $total байт")
            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actualHash.equals(EXPECTED_MODEL_SHA256, ignoreCase = true)) {
                throw IOException("Проверка целостности модели не пройдена")
            }
            if (modelFile.exists()) modelFile.delete()
            if (!partialFile.renameTo(modelFile)) throw IOException("Не удалось сохранить файл модели")
        } finally {
            connection.disconnect()
            if (!isModelFileValid()) partialFile.delete()
        }
    }

    fun close() {
        scope.launch {
            try {
                conversation?.close()
                conversation = null
                engine?.close()
                engine = null
            } finally {
                dispatcher.close()
                scope.cancel()
            }
        }
    }

    private companion object {
        const val MODEL_FILE_NAME = "qwen3-0.6b.litertlm"
        const val MODEL_URL = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"
        const val EXPECTED_MODEL_BYTES = 613_722_264L
        const val EXPECTED_MODEL_SHA256 = "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108"
    }
}
