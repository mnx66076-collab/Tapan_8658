package com.example.mikasa.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

interface SpeechCallbacks {
    fun onInterim(text: String)
    fun onFinal(text: String)
    fun onEnd()
    fun onError(message: String, isFatal: Boolean)
}

class VoiceController(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var activeCallbacks: SpeechCallbacks? = null
    private var stopRequested = false

    val isAvailable: Boolean
        get() = runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false)

    fun startListening(callbacks: SpeechCallbacks, localeTag: String = "en-IN"): Boolean {
        if (!isAvailable) {
            callbacks.onError("Voice recognition is not available on this device.", isFatal = true)
            return false
        }
        stopRequested = false
        activeCallbacks = callbacks
        mainHandler.post {
            try {
                destroyInternal()
                val rec = SpeechRecognizer.createSpeechRecognizer(appContext)
                recognizer = rec
                rec.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit

                    override fun onError(error: Int) {
                        if (stopRequested) return
                        val (message, isFatal) = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                                activeCallbacks?.onEnd()
                                return
                            }
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                "Microphone permission was denied." to true
                            SpeechRecognizer.ERROR_AUDIO ->
                                "Audio recording error. Check microphone." to true
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                                "Speech recognizer is busy." to false
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Voice recognition needs a network connection." to false
                            SpeechRecognizer.ERROR_CLIENT ->
                                "Voice input stopped." to false
                            else ->
                                "Voice input stopped ($error)." to false
                        }
                        activeCallbacks?.onError(message, isFatal)
                        if (!isFatal) {
                            activeCallbacks?.onEnd()
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        if (stopRequested) return
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            activeCallbacks?.onFinal(text)
                        } else {
                            activeCallbacks?.onEnd()
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (stopRequested) return
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            activeCallbacks?.onInterim(text)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                }
                rec.startListening(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to start SpeechRecognizer", e)
                activeCallbacks?.onError("Could not start microphone.", isFatal = true)
            }
        }
        return true
    }

    fun stopListening() {
        stopRequested = true
        activeCallbacks = null
        mainHandler.post {
            try {
                recognizer?.cancel()
            } catch (_: Exception) {
                // ignore
            }
        }
    }

    fun destroy() {
        stopRequested = true
        activeCallbacks = null
        mainHandler.post { destroyInternal() }
    }

    private fun destroyInternal() {
        try {
            recognizer?.stopListening()
        } catch (_: Exception) {
            // ignore
        }
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
            // ignore
        }
        recognizer = null
    }

    companion object {
        private const val TAG = "VoiceController"
    }
}
