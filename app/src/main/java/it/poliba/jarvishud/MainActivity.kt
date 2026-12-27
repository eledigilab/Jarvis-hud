package it.poliba.jarvishud

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity(), VoiceLoopController.Listener, TtsSpeaker.Listener {
    private lateinit var hud: HudView
    private lateinit var voice: VoiceLoopController
    private lateinit var speaker: TtsSpeaker
    private lateinit var engine: ConversationEngine
    private lateinit var secrets: SecretStore
    private val handler = Handler(Looper.getMainLooper())

    private var foreground = false
    private var dialogOpen = false
    private var waitingForAi = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        hud = HudView(this).also {
            it.onSettingsTap = ::showSettingsDialog
        }
        // 1. Prima impostiamo la view
        setContentView(hud)

        // 2. Ora la view esiste, possiamo attivare la modalità immersiva senza crash
        enterImmersiveMode()

        secrets = SecretStore(this)
        engine = ConversationEngine(this, secrets)
        voice = VoiceLoopController(this, this)
        speaker = TtsSpeaker(this, this)
        hud.setGeminiConfigured(secrets.hasApiKey())
        hud.setMode(HudMode.BOOTING, "Ciclo vocale automatico in preparazione")

        if (!hasMicrophonePermission()) requestMicrophonePermission()
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        enterImmersiveMode()
        if (hasMicrophonePermission() && !dialogOpen && !waitingForAi) {
            startListening(350L)
        }
    }

    override fun onPause() {
        foreground = false
        voice.pauseLoop()
        speaker.stop()
        super.onPause()
    }

    override fun onDestroy() {
        voice.destroy()
        speaker.shutdown()
        engine.shutdown()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersiveMode()
    }

    private fun enterImmersiveMode() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.rgb(1, 5, 9)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply {
                hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    private fun hasMicrophonePermission(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requestMicrophonePermission() {
        if (shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            AlertDialog.Builder(this)
                .setTitle("Microfono automatico")
                .setMessage(getString(R.string.microphone_permission_explanation))
                .setPositiveButton("Continua") { _, _ ->
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MICROPHONE)
                }
                .setNegativeButton("Non ora", null)
                .show()
        } else {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MICROPHONE)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_MICROPHONE) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startListening(300L)
        } else {
            hud.setMode(HudMode.ERROR, "Abilita il microfono dalle impostazioni Android")
            hud.setAssistantText("Non posso ascoltare senza il permesso microfono.")
        }
    }

    private fun startListening(delay: Long = 180L) {
        if (!foreground || dialogOpen || waitingForAi || !hasMicrophonePermission()) return
        hud.setMode(HudMode.LISTENING, "Parla liberamente: nessun pulsante necessario")
        voice.startLoop(delay)
    }

    override fun onReady() {
        hud.setMode(HudMode.LISTENING, "Microfono attivo • pausa breve per inviare")
    }

    override fun onListening(rms: Float) {
        hud.setAmplitude(rms)
    }

    override fun onPartialText(text: String) {
        hud.setPartialText(text)
    }

    override fun onFinalText(text: String) {
        waitingForAi = true
        voice.pauseLoop()
        hud.setUserText(text)
        hud.setMode(HudMode.THINKING, if (secrets.hasApiKey()) "Gemini elabora la richiesta" else "Core locale elabora la richiesta")
        engine.ask(text) { reply ->
            waitingForAi = false
            hud.setAssistantText(reply.text)
            hud.setGeminiConfigured(secrets.hasApiKey())
            val source = when (reply.source) {
                ReplySource.GEMINI -> "Risposta Gemini • fascia gratuita soggetta a quota"
                ReplySource.LOCAL -> "Risposta locale • nessun costo e nessuna rete"
                ReplySource.LOCAL_AFTER_ERROR -> "Fallback locale • Gemini temporaneamente non disponibile"
            }
            hud.setMode(HudMode.SPEAKING, source)
            if (foreground && !dialogOpen) {
                speaker.speak(reply.text)
            }
        }
    }

    override fun onRecoverableIssue(message: String) {
        hud.setMode(HudMode.ERROR, message)
    }

    override fun onUnavailable(message: String) {
        hud.setMode(HudMode.ERROR, message)
        hud.setAssistantText(message)
    }

    override fun onSpeechStarted() {
        hud.setMode(HudMode.SPEAKING, "Uscita vocale Android attiva")
    }

    override fun onSpeechFinished() {
        if (foreground && !dialogOpen) startListening(420L)
    }

    override fun onSpeechError() {
        hud.setMode(HudMode.ERROR, "Sintesi vocale in ripristino")
        if (foreground && !dialogOpen) handler.postDelayed({ startListening() }, 900L)
    }

    override fun onTtsUnavailable() {
        hud.setMode(HudMode.ERROR, "Installa una voce italiana nelle impostazioni di sintesi vocale")
        hud.setAssistantText("Voce italiana non disponibile sul dispositivo.")
        if (foreground && !dialogOpen) handler.postDelayed({ startListening() }, 1_500L)
    }

    private fun showSettingsDialog() {
        if (dialogOpen) return
        dialogOpen = true
        voice.pauseLoop()
        speaker.stop()

        val padding = (24 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding / 2, padding, 0)
        }
        val info = TextView(this).apply {
            text = if (secrets.hasApiKey()) {
                "Gemini è configurato. Lascia vuoto per mantenere la chiave salvata, oppure inseriscine una nuova."
            } else {
                "Senza chiave l'app usa il fallback locale. Una chiave gratuita si crea in Google AI Studio."
            }
            textSize = 15f
            setPadding(0, 0, 0, padding / 2)
        }
        val keyInput = EditText(this).apply {
            hint = if (secrets.hasApiKey()) "Chiave già salvata" else "Chiave API Gemini"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val preferences = getSharedPreferences("jarvis_settings", MODE_PRIVATE)
        val modelInput = EditText(this).apply {
            hint = "Modello Gemini"
            setText(preferences.getString("gemini_model", GeminiClient.DEFAULT_MODEL))
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
        }
        val deviceId = TextView(this).apply {
            text = "${Build.MANUFACTURER} ${Build.MODEL}  •  API Android 36"
            textSize = 11f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, padding / 2, 0, 0)
        }
        container.addView(info)
        container.addView(keyInput)
        container.addView(modelInput)
        container.addView(deviceId)

        AlertDialog.Builder(this)
            .setTitle("Configurazione AI")
            .setView(container)
            .setPositiveButton("Salva") { _, _ ->
                val enteredKey = keyInput.text.toString().trim()
                if (enteredKey.isNotBlank()) secrets.saveApiKey(enteredKey)
                val enteredModel = modelInput.text.toString().trim()
                preferences.edit()
                    .putString("gemini_model", enteredModel.ifBlank { GeminiClient.DEFAULT_MODEL })
                    .apply()
                engine.clearConversation()
                hud.setGeminiConfigured(secrets.hasApiKey())
            }
            .setNeutralButton("Solo locale") { _, _ ->
                secrets.clearApiKey()
                engine.clearConversation()
                hud.setGeminiConfigured(false)
            }
            .setNegativeButton("Annulla", null)
            .create()
            .apply {
                setOnDismissListener {
                    dialogOpen = false
                    if (foreground) startListening(400L)
                }
                show()
            }
    }

    private companion object {
        const val REQUEST_MICROPHONE = 1001
    }
}
