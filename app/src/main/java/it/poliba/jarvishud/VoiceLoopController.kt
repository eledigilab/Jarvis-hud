package it.poliba.jarvishud

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

class VoiceLoopController(
    context: Context,
    private val listener: Listener
) : RecognitionListener {

    interface Listener {
        fun onReady()
        fun onListening(rms: Float)
        fun onPartialText(text: String)
        fun onFinalText(text: String)
        fun onRecoverableIssue(message: String)
        fun onUnavailable(message: String)
    }

    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var shouldRun = false
    private var listening = false
    private var usingOnDevice = false
    private var switchedToNetworkFallback = false

    fun startLoop(delayMillis: Long = 150L) {
        shouldRun = true
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(::startListeningNow, delayMillis)
    }

    fun pauseLoop() {
        shouldRun = false
        handler.removeCallbacksAndMessages(null)
        listening = false
        runCatching { recognizer?.cancel() }
    }

    fun stopForProcessing() {
        listening = false
        runCatching { recognizer?.stopListening() }
    }

    fun destroy() {
        pauseLoop()
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun startListeningNow() {
        if (!shouldRun || listening) return
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            listener.onUnavailable("Nessun servizio di riconoscimento vocale disponibile")
            return
        }

        if (recognizer == null) createRecognizer()
        val current = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "it-IT")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "it-IT")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, usingOnDevice)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 650L)
        }
        listening = true
        runCatching { current.startListening(intent) }
            .onFailure {
                listening = false
                recreateAndRetry(900L)
            }
    }

    private fun createRecognizer() {
        recognizer = try {
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !switchedToNetworkFallback &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
            ) {
                usingOnDevice = true
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else {
                usingOnDevice = false
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }
        } catch (_: Exception) {
            usingOnDevice = false
            SpeechRecognizer.createSpeechRecognizer(appContext)
        }
        recognizer?.setRecognitionListener(this)
    }

    private fun recreateAndRetry(delay: Long) {
        runCatching { recognizer?.destroy() }
        recognizer = null
        if (shouldRun) handler.postDelayed(::startListeningNow, delay)
    }

    override fun onReadyForSpeech(params: Bundle?) {
        listener.onReady()
    }

    override fun onBeginningOfSpeech() = Unit

    override fun onRmsChanged(rmsdB: Float) {
        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        listener.onListening(normalized)
    }

    override fun onBufferReceived(buffer: ByteArray?) = Unit

    override fun onEndOfSpeech() {
        listening = false
    }

    override fun onError(error: Int) {
        listening = false
        if (!shouldRun) return

        if (
            usingOnDevice &&
            !switchedToNetworkFallback &&
            (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        ) {
            switchedToNetworkFallback = true
            listener.onRecoverableIssue("Pacchetto italiano offline assente: uso il riconoscimento di sistema")
            recreateAndRetry(500L)
            return
        }

        val delay = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 450L
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1_200L
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> 5_000L
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> 2_500L
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                listener.onUnavailable("Permesso microfono non disponibile")
                return
            }
            else -> 1_000L
        }
        if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
            listener.onRecoverableIssue(errorMessage(error))
        }
        if (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
            recreateAndRetry(delay)
        } else {
            handler.postDelayed(::startListeningNow, delay)
        }
    }

    override fun onResults(results: Bundle?) {
        listening = false
        val values = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val text = values?.firstOrNull()?.trim().orEmpty()
        if (text.isBlank()) {
            if (shouldRun) handler.postDelayed(::startListeningNow, 450L)
        } else {
            shouldRun = false
            listener.onFinalText(text)
        }
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val values = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        values?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(listener::onPartialText)
    }

    override fun onEvent(eventType: Int, params: Bundle?) = Unit

    private fun errorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Problema con l'audio del microfono"
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Rete non disponibile per il riconoscimento"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Riconoscimento vocale occupato"
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "Limite temporaneo del riconoscimento vocale"
        SpeechRecognizer.ERROR_SERVER,
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "Servizio vocale temporaneamente non disponibile"
        else -> "Riconoscimento vocale in ripristino"
    }
}
