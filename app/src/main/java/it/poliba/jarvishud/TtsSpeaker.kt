package it.poliba.jarvishud

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

class TtsSpeaker(
    context: Context,
    private val listener: Listener
) : TextToSpeech.OnInitListener {

    interface Listener {
        fun onSpeechStarted()
        fun onSpeechFinished()
        fun onSpeechError()
        fun onTtsUnavailable()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false
    private var pendingText: String? = null

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            listener.onTtsUnavailable()
            return
        }
        val languageResult = tts.setLanguage(Locale.ITALIAN)
        if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            listener.onTtsUnavailable()
            return
        }

        // Tenta di selezionare una voce maschile italiana installata
        selectMaleVoice()

        tts.setSpeechRate(0.98f)
        // Tono abbassato (0.85f) per un effetto più maschile e calmo in stile JARVIS
        tts.setPitch(0.85f)

        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                mainHandler.post(listener::onSpeechStarted)
            }

            override fun onDone(utteranceId: String?) {
                mainHandler.post(listener::onSpeechFinished)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post(listener::onSpeechError)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                mainHandler.post(listener::onSpeechError)
            }
        })
        ready = true
        pendingText?.let {
            pendingText = null
            speak(it)
        }
    }

    private fun selectMaleVoice() {
        runCatching {
            val availableVoices = tts.voices ?: return

            // Cerca una voce italiana con caratteristiche/nomi tipici delle voci maschili
            val maleVoice = availableVoices.find { voice ->
                val isItalian = voice.locale?.language == Locale.ITALIAN.language
                val name = voice.name.lowercase(Locale.ROOT)
                val features = voice.features ?: emptySet()

                isItalian && (
                        name.contains("male") ||
                                name.contains("itd") || // Identificatore comune per le voci maschili Google IT
                                name.contains("it-it-x-itd") ||
                                name.contains("m-local") ||
                                features.contains("gender=male")
                        )
            }

            if (maleVoice != null) {
                tts.voice = maleVoice
            }
        }
    }

    fun speak(text: String) {
        if (!ready) {
            pendingText = text
            return
        }
        val utteranceId = UUID.randomUUID().toString()
        val result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
        if (result == TextToSpeech.ERROR) listener.onSpeechError()
    }

    fun stop() {
        pendingText = null
        tts.stop()
    }

    fun shutdown() {
        stop()
        tts.shutdown()
    }
}
