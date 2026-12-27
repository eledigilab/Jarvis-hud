package it.poliba.jarvishud

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ChatTurn(val role: String, val text: String)

class GeminiClient {
    fun generate(
        apiKey: String,
        model: String,
        history: List<ChatTurn>,
        userText: String
    ): Result<String> = runCatching {
        val safeModel = model.takeIf { MODEL_PATTERN.matches(it) } ?: DEFAULT_MODEL
        val connection = (URL("$BASE_URL/$safeModel:generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 40_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }

        try {
            val request = buildRequest(history, userText).toString()
            connection.outputStream.use { it.write(request.toByteArray(Charsets.UTF_8)) }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty()
                error("Gemini HTTP $code${if (message.isBlank()) "" else ": $message"}")
            }

            val response = JSONObject(body)
            val candidates = response.optJSONArray("candidates")
            val text = candidates
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.let { parts ->
                    buildString {
                        for (index in 0 until parts.length()) {
                            val part = parts.optJSONObject(index)
                            val value = part?.optString("text").orEmpty()
                            if (value.isNotBlank()) append(value)
                        }
                    }
                }
                ?.trim()
                .orEmpty()
            check(text.isNotBlank()) { "Gemini non ha restituito testo" }
            text
        } finally {
            connection.disconnect()
        }
    }

    private fun buildRequest(history: List<ChatTurn>, userText: String): JSONObject {
        val contents = JSONArray()
        history.takeLast(8).forEach { turn ->
            contents.put(
                JSONObject()
                    .put("role", turn.role)
                    .put("parts", JSONArray().put(JSONObject().put("text", turn.text)))
            )
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userText)))
        )

        return JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put(
                            "text",
                            "Sei Jarvis HUD, un assistente vocale italiano. Rispondi sempre in italiano, " +
                                "in modo utile e naturale. Poiché la risposta verrà letta ad alta voce, " +
                                "usa al massimo tre frasi brevi, niente markdown e niente elenchi lunghi. " +
                                "Non fingere di controllare il telefono o dispositivi esterni."
                        )
                    )
                )
            )
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("maxOutputTokens", 220))
    }

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        private val MODEL_PATTERN = Regex("[a-zA-Z0-9._-]{3,80}")
    }
}
