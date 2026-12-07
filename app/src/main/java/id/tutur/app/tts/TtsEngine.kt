package id.tutur.app.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

data class SynthesizedAudio(
    val samples: FloatArray,
    val sampleRate: Int,
)

interface TtsEngine {
    val name: String
    val sampleRate: Int

    /**
     * Synthesizes [text] into normalized PCM float samples in [-1f, 1f].
     * Returns null if aborted via [shouldContinue] or if synthesis produces no audio.
     */
    suspend fun synthesize(
        text: String,
        speed: Float = 1.0f,
        shouldContinue: () -> Boolean = { true },
    ): SynthesizedAudio?

    fun release()
}

fun createTtsEngine(context: Context, preferSystemTts: Boolean = false): TtsEngine {
    if (preferSystemTts) return SystemTtsFallbackEngine(context)
    val modelDir = SherpaPiperEngine.defaultModelDir(context)
    return if (SherpaPiperEngine.isModelAvailable(modelDir)) {
        SherpaPiperEngine(modelDir)
    } else {
        SystemTtsFallbackEngine(context)
    }
}

data class PiperModelFiles(
    val modelFile: File,
    val tokensFile: File,
    val espeakDataDir: File,
)

class SherpaPiperEngine(
    private val modelDir: File,
) : TtsEngine {

    override val name: String = "Piper ID (Offline)"

    @Volatile
    override var sampleRate: Int = DEFAULT_SAMPLE_RATE
        private set

    private val synthesizeMutex = Mutex()
    private val nativeLock = Any()
    private val released = AtomicBoolean(false)
    private var offlineTts: OfflineTts? = null
    private var inFlight = false

    override suspend fun synthesize(
        text: String,
        speed: Float,
        shouldContinue: () -> Boolean,
    ): SynthesizedAudio? {
        if (text.isBlank() || released.get() || !shouldContinue()) return null

        return synthesizeMutex.withLock {
            if (released.get() || !shouldContinue()) return@withLock null
            if (ensureInitialized() == null) return@withLock null

            withContext(Dispatchers.Default) {
                val activeTts = synchronized(nativeLock) {
                    if (released.get() || !shouldContinue()) return@withContext null
                    val current = offlineTts ?: return@withContext null
                    inFlight = true
                    current
                }

                try {
                    // Explicit Function1 object (not Kotlin 2.0 invokedynamic lambda) so JNI
                    // GetMethodID("invoke", "([F)Ljava/lang/Integer;") resolves reliably on ART.
                    val callback = object : (FloatArray) -> Int {
                        override fun invoke(samples: FloatArray): Int =
                            if (!released.get() && shouldContinue()) 1 else 0
                    }
                    val audio = activeTts.generateWithCallback(
                        text = text,
                        sid = 0,
                        speed = speed.coerceIn(0.75f, 2.0f),
                        callback = callback,
                    )

                    if (released.get() || !shouldContinue() || audio.samples.isEmpty()) {
                        null
                    } else {
                        sampleRate = audio.sampleRate
                        SynthesizedAudio(audio.samples, audio.sampleRate)
                    }
                } finally {
                    synchronized(nativeLock) {
                        inFlight = false
                        if (released.get()) {
                            offlineTts?.release()
                            offlineTts = null
                        }
                    }
                }
            }
        }
    }

    override fun release() {
        released.set(true)
        synchronized(nativeLock) {
            if (!inFlight) {
                offlineTts?.release()
                offlineTts = null
            }
        }
    }

    private suspend fun ensureInitialized(): OfflineTts? {
        synchronized(nativeLock) {
            if (released.get()) return null
            offlineTts?.let { return it }
        }

        val files = findModelFiles(modelDir) ?: return null

        return withContext(Dispatchers.IO) {
            if (released.get()) return@withContext null
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = files.modelFile.absolutePath,
                        tokens = files.tokensFile.absolutePath,
                        dataDir = files.espeakDataDir.absolutePath,
                    ),
                    numThreads = 2,
                    debug = false,
                    provider = "cpu",
                ),
                maxNumSentences = 1,
            )

            val created = OfflineTts(assetManager = null, config = config)
            synchronized(nativeLock) {
                if (released.get()) {
                    created.release()
                    return@withContext null
                }
                offlineTts = created
                sampleRate = created.sampleRate().takeIf { it > 0 } ?: DEFAULT_SAMPLE_RATE
                created
            }
        }
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE = 22050
        const val MODEL_SUBDIR = "models/piper-id"

        fun defaultModelDir(context: Context): File = File(context.filesDir, MODEL_SUBDIR)

        fun findModelFiles(modelDir: File): PiperModelFiles? {
            if (!modelDir.isDirectory) return null
            val onnx = modelDir.listFiles()?.firstOrNull { it.isFile && it.extension == "onnx" } ?: return null
            val tokens = File(modelDir, "tokens.txt").takeIf { it.isFile } ?: return null
            val espeakDir = File(modelDir, "espeak-ng-data").takeIf { it.isDirectory } ?: return null
            return PiperModelFiles(onnx, tokens, espeakDir)
        }

        fun isModelAvailable(modelDir: File): Boolean = findModelFiles(modelDir) != null
    }
}

class SystemTtsFallbackEngine(
    context: Context,
) : TtsEngine {

    private val appContext = context.applicationContext
    override val name: String = "Android TTS (id-ID)"

    @Volatile
    override var sampleRate: Int = SherpaPiperEngine.DEFAULT_SAMPLE_RATE
        private set

    private val synthesizeMutex = Mutex()
    private val released = AtomicBoolean(false)
    private val initReady = CompletableDeferred<Boolean>()

    @Volatile
    private var tts: TextToSpeech? = null
    private val initStarted = AtomicBoolean(false)

    override suspend fun synthesize(
        text: String,
        speed: Float,
        shouldContinue: () -> Boolean,
    ): SynthesizedAudio? {
        if (text.isBlank() || released.get() || !shouldContinue()) return null

        return synthesizeMutex.withLock {
            if (released.get() || !shouldContinue()) return@withLock null
            if (!ensureInitialized()) return@withLock null
            val engine = tts ?: return@withLock null

            val utteranceId = "tutur-${UUID.randomUUID()}"
            val tempFile = File(appContext.cacheDir, "$utteranceId.wav")

            try {
                val ok = withContext(Dispatchers.IO) {
                    if (released.get() || !shouldContinue()) return@withContext false
                    suspendCancellableCoroutine { cont ->
                        engine.setOnUtteranceProgressListener(
                            object : UtteranceProgressListener() {
                                override fun onStart(id: String?) = Unit

                                override fun onDone(id: String?) {
                                    if (id == utteranceId && cont.isActive) cont.resume(true)
                                }

                                @Deprecated("Deprecated in Java")
                                override fun onError(id: String?) {
                                    if (id == utteranceId && cont.isActive) cont.resume(false)
                                }

                                override fun onError(id: String?, errorCode: Int) {
                                    if (id == utteranceId && cont.isActive) cont.resume(false)
                                }
                            },
                        )

                        cont.invokeOnCancellation {
                            runCatching { engine.stop() }
                        }

                        engine.setSpeechRate(speed.coerceIn(0.75f, 2.0f))
                        val status = engine.synthesizeToFile(text, Bundle(), tempFile, utteranceId)
                        if (status != TextToSpeech.SUCCESS && cont.isActive) {
                            cont.resume(false)
                        }
                    }
                }

                if (!ok || released.get() || !shouldContinue() || !tempFile.isFile) {
                    return@withLock null
                }

                val parsed = withContext(Dispatchers.IO) { parseWavPcm16(tempFile.readBytes()) }
                if (parsed != null) {
                    sampleRate = parsed.sampleRate
                }
                parsed
            } finally {
                runCatching { engine.setOnUtteranceProgressListener(null) }
                tempFile.delete()
            }
        }
    }

    override fun release() {
        if (released.compareAndSet(false, true)) {
            initReady.complete(false)
            runCatching {
                tts?.stop()
                tts?.shutdown()
            }
            tts = null
        }
    }

    private suspend fun ensureInitialized(): Boolean {
        if (released.get()) return false
        if (initStarted.compareAndSet(false, true)) {
            withContext(Dispatchers.Main.immediate) {
                if (released.get()) {
                    initReady.complete(false)
                    return@withContext
                }
                var created: TextToSpeech? = null
                created = TextToSpeech(appContext) { status ->
                    if (released.get()) {
                        runCatching {
                            created?.stop()
                            created?.shutdown()
                        }
                        initReady.complete(false)
                        return@TextToSpeech
                    }
                    if (status == TextToSpeech.SUCCESS) {
                        val idLocale = Locale("id", "ID")
                        val langResult = created?.setLanguage(idLocale)
                        val usable = langResult != TextToSpeech.LANG_MISSING_DATA &&
                            langResult != TextToSpeech.LANG_NOT_SUPPORTED
                        if (!usable) {
                            created?.setLanguage(Locale.getDefault())
                        }
                        initReady.complete(true)
                    } else {
                        runCatching { created?.shutdown() }
                        initReady.complete(false)
                    }
                }
                if (released.get()) {
                    runCatching {
                        created.stop()
                        created.shutdown()
                    }
                } else {
                    tts = created
                }
            }
        }
        return initReady.await() && !released.get()
    }
}

internal fun parseWavPcm16(bytes: ByteArray): SynthesizedAudio? {
    if (bytes.size < 44) return null
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    if (bytes[0] != 'R'.code.toByte() || bytes[1] != 'I'.code.toByte() ||
        bytes[2] != 'F'.code.toByte() || bytes[3] != 'F'.code.toByte()
    ) return null

    var offset = 12
    var sampleRate = 22050
    var channels = 1
    var bitsPerSample = 16
    var dataOffset = -1
    var dataSize = 0

    while (offset + 8 <= bytes.size) {
        val id = String(bytes, offset, 4, Charsets.US_ASCII)
        val chunkSize = buf.getInt(offset + 4)
        val payloadStart = offset + 8
        if (chunkSize < 0 || payloadStart + chunkSize > bytes.size) break

        when (id) {
            "fmt " -> if (chunkSize >= 16) {
                channels = buf.getShort(payloadStart + 2).toInt()
                sampleRate = buf.getInt(payloadStart + 4)
                bitsPerSample = buf.getShort(payloadStart + 14).toInt()
            }
            "data" -> {
                dataOffset = payloadStart
                dataSize = chunkSize
                break
            }
        }
        offset = payloadStart + chunkSize + (chunkSize and 1)
    }

    if (dataOffset < 0 || dataSize <= 0 || bitsPerSample != 16 || channels <= 0) return null

    val frameCount = dataSize / (2 * channels)
    val samples = FloatArray(frameCount)
    var readPos = dataOffset
    for (i in 0 until frameCount) {
        var sum = 0f
        for (c in 0 until channels) {
            sum += buf.getShort(readPos) / 32768f
            readPos += 2
        }
        samples[i] = (sum / channels).coerceIn(-1f, 1f)
    }
    return SynthesizedAudio(samples, sampleRate)
}
