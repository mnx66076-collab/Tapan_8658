package com.example.mikasa.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.mikasa.data.AiClient
import com.example.mikasa.data.DeviceVoiceInfo
import com.example.mikasa.data.TtsProvider
import com.example.mikasa.data.TtsResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

class TtsController(
    context: Context,
    private val aiClient: AiClient,
) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private var tempAudioFile: File? = null

    private val _deviceVoices = MutableStateFlow<List<DeviceVoiceInfo>>(emptyList())
    val deviceVoices: StateFlow<List<DeviceVoiceInfo>> = _deviceVoices.asStateFlow()

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(appContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    refreshVoices()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "TextToSpeech init failed", e)
            ttsReady = false
        }
    }

    fun refreshVoices() {
        val engine = tts ?: return
        if (!ttsReady) return
        try {
            val voices = engine.voices.orEmpty()
                .sortedWith(compareBy({ !it.locale.language.startsWith("en") }, { it.locale.toString() }, { it.name }))
                .take(60)
                .map { voice ->
                    val lang = voice.locale?.toLanguageTag().orEmpty()
                    DeviceVoiceInfo(
                        name = voice.name,
                        locale = lang,
                        displayLabel = "${voice.name} ($lang)",
                    )
                }
            _deviceVoices.value = voices
        } catch (e: Exception) {
            Log.w(TAG, "Unable to list device TTS voices", e)
        }
    }

    suspend fun speak(
        text: String,
        provider: TtsProvider,
        baseUrl: String,
        apiKey: String,
        cloudVoice: String,
        deviceVoice: String,
        rate: Float,
    ): String {
        val trimmed = text.trim().take(500)
        if (trimmed.isEmpty()) return "device"
        stop()

        if (provider != TtsProvider.DEVICE && apiKey.isNotBlank()) {
            val cloudResult = aiClient.synthesizeSpeech(
                baseUrl = baseUrl,
                apiKey = apiKey,
                text = trimmed,
                voice = cloudVoice.ifBlank { "eve" },
            )
            if (cloudResult is TtsResult.Success) {
                val played = playBytes(cloudResult.audioBytes)
                if (played) return "cloud"
            }
            if (provider == TtsProvider.CLOUD) {
                val reason = (cloudResult as? TtsResult.Failure)?.error ?: "Cloud voice failed."
                throw IllegalStateException(reason)
            }
        } else if (provider == TtsProvider.CLOUD) {
            throw IllegalStateException("Cloud voice requires an API key in Settings.")
        }

        speakOnDevice(trimmed, deviceVoice, rate)
        return "device"
    }

    private suspend fun playBytes(bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = File(appContext.cacheDir, "mikasa_tts_${System.currentTimeMillis()}.mp3")
            file.writeBytes(bytes)
            tempAudioFile?.delete()
            tempAudioFile = file
            suspendCancellableCoroutine { cont ->
                try {
                    val player = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .build()
                        )
                        setDataSource(file.absolutePath)
                        setOnCompletionListener {
                            releasePlayer()
                            if (cont.isActive) cont.resume(true)
                        }
                        setOnErrorListener { _, _, _ ->
                            releasePlayer()
                            if (cont.isActive) cont.resume(false)
                            true
                        }
                        prepare()
                        start()
                    }
                    mediaPlayer = player
                    cont.invokeOnCancellation { releasePlayer() }
                } catch (e: Exception) {
                    Log.w(TAG, "Cloud audio playback failed", e)
                    releasePlayer()
                    if (cont.isActive) cont.resume(false)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed writing cloud audio bytes", e)
            false
        }
    }

    private suspend fun speakOnDevice(
        text: String,
        preferredVoiceName: String,
        rate: Float,
    ): Unit = suspendCancellableCoroutine { cont ->
        val engine = tts
        if (engine == null || !ttsReady) {
            if (cont.isActive) cont.resume(Unit)
            return@suspendCancellableCoroutine
        }
        try {
            engine.setSpeechRate(rate.coerceIn(0.6f, 1.6f))
            if (preferredVoiceName.isNotBlank()) {
                val match = engine.voices?.firstOrNull { it.name == preferredVoiceName }
                if (match != null) {
                    engine.voice = match
                }
            } else {
                val preferred = engine.voices?.firstOrNull {
                    it.locale?.toLanguageTag().equals("en-IN", ignoreCase = true)
                } ?: engine.voices?.firstOrNull {
                    it.locale?.language.equals("en", ignoreCase = true)
                }
                if (preferred != null) {
                    engine.voice = preferred
                } else {
                    engine.language = Locale.getDefault()
                }
            }

            val utteranceId = UUID.randomUUID().toString()
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) {
                    if (id == utteranceId && cont.isActive) cont.resume(Unit)
                }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId && cont.isActive) cont.resume(Unit)
                }
                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId && cont.isActive) cont.resume(Unit)
                }
            })
            val res = engine.speak(text.take(800), TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (res != TextToSpeech.SUCCESS && cont.isActive) {
                cont.resume(Unit)
            }
            cont.invokeOnCancellation {
                runCatching { engine.stop() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Device TTS failed", e)
            if (cont.isActive) cont.resume(Unit)
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
        releasePlayer()
    }

    private fun releasePlayer() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
        runCatching { tempAudioFile?.delete() }
        tempAudioFile = null
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }

    companion object {
        private const val TAG = "TtsController"
    }
}
