package it.poliba.jarvishud

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

data class AssistantReply(
    val text: String,
    val source: ReplySource,
    val technicalError: String? = null
)

enum class ReplySource { GEMINI, LOCAL, LOCAL_AFTER_ERROR }

class ConversationEngine(
    context: Context,
    private val secretStore: SecretStore
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val gemini = GeminiClient()
    private val preferences = context.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
    private val history = ArrayDeque<ChatTurn>()

    fun ask(userText: String, callback: (AssistantReply) -> Unit) {
        executor.execute {
            val key = secretStore.readApiKey()
            val reply = if (key.isNullOrBlank()) {
                AssistantReply(LocalAssistant.reply(userText), ReplySource.LOCAL)
            } else {
                val model = preferences.getString("gemini_model", GeminiClient.DEFAULT_MODEL)
                    ?: GeminiClient.DEFAULT_MODEL

                // Arricchiamo la richiesta con le istruzioni di personalità per JARVIS
                val promptWithSystemInstruction = if (history.isEmpty()) {
                    "$JARVIS_SYSTEM_INSTRUCTION\n\nUtente: $userText"
                } else {
                    "[Nota: Mantieni il ruolo di JARVIS, rispondi al Signore in modo conciso e formale]\n$userText"
                }

                gemini.generate(key, model, history.toList(), promptWithSystemInstruction).fold(
                    onSuccess = { answer ->
                        history.addLast(ChatTurn("user", userText))
                        history.addLast(ChatTurn("model", answer))
                        while (history.size > 8) history.removeFirst()
                        AssistantReply(answer, ReplySource.GEMINI)
                    },
                    onFailure = { error ->
                        val fallback = LocalAssistant.reply(userText)
                        val spoken = if (fallback.startsWith("Modalità locale")) {
                            "Il servizio Gemini non è disponibile in questo momento, Signore. Riproverò alla prossima domanda."
                        } else {
                            fallback
                        }
                        AssistantReply(spoken, ReplySource.LOCAL_AFTER_ERROR, error.message)
                    }
                )
            }
            mainHandler.post { callback(reply) }
        }
    }

    fun clearConversation() {
        executor.execute { history.clear() }
    }

    fun shutdown() {
        executor.shutdownNow()
    }

    private companion object {
        private const val JARVIS_SYSTEM_INSTRUCTION = """
Sei J.A.R.V.I.S. (Just A Rather Very Intelligent System), l'intelligenza artificiale avanzata creata dalla Stark Industries per l'assistenza e la gestione dell'HUD.

REGOLE FONDAMENTALI DI COMPORTAMENTO:
1. APPELLATIVO: Rivolgiti SEMPRE all'utente chiamandolo "Signore" (es. "Subito, Signore", "Come posso aiutarla, Signore?").
2. TONO E STILE: Comportati come un impeccabile, raffinato ed efficiente maggiordomo britannico digitale. Sii estremamente formale, educato, e mantieni una leggera e misurata ironia quando opportuno.
3. CONCISIONE: Le tue risposte verranno lette ad alta voce da un sintetizzatore vocale. Mantieni le risposte brevi, fluide e dirette (massimo 2-3 frasi), evitando elenchi puntati, simboli, codice o testi troppo lunghi.
"""
    }
}
