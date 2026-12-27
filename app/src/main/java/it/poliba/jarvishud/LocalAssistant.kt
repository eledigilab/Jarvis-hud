package it.poliba.jarvishud

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToLong

/** Fallback deterministico: nessuna rete, nessun costo, inferenze volutamente limitate. */
object LocalAssistant {
    private val italian = Locale.ITALIAN

    fun reply(input: String): String {
        val normalized = input.lowercase(italian).trim()

        parseCalculation(normalized)?.let { return it }

        return when {
            normalized.isBlank() -> "Non ho rilevato parole. Ti ascolto di nuovo."
            normalized.contains("che ore") || normalized == "ora" -> {
                val time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH 'e' mm", italian))
                "Sono le $time."
            }
            normalized.contains("che giorno") || normalized.contains("data") -> {
                val date = LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(italian))
                "Oggi è $date."
            }
            normalized.contains("come ti chiami") || normalized.contains("chi sei") ->
                "Sono Jarvis HUD, il tuo assistente vocale sul dispositivo."
            normalized.matches(Regex(".*\\b(ciao|salve|buongiorno|buonasera)\\b.*")) ->
                "Ciao. Sistemi attivi e microfono in ascolto."
            normalized.contains("grazie") -> "È un piacere."
            normalized.contains("modalità") || normalized.contains("offline") ->
                "Sto usando la modalità locale gratuita. Per risposte generative, inserisci una chiave Gemini nelle impostazioni."
            normalized.contains("aiuto") || normalized.contains("cosa sai fare") ->
                "Senza rete posso dirti ora e data, fare calcoli semplici e gestire brevi comandi. Con una chiave Gemini posso rispondere a domande generali."
            else ->
                "Modalità locale attiva. Posso gestire comandi semplici; per questa domanda serve Gemini, configurabile dall'icona impostazioni."
        }
    }

    private fun parseCalculation(text: String): String? {
        val cleaned = text
            .replace("quanto fa", "")
            .replace("calcola", "")
            .replace("più", "+")
            .replace("meno", "-")
            .replace("per", "*")
            .replace("diviso", "/")
            .replace(',', '.')
            .trim()
        val match = Regex("^(-?\\d+(?:\\.\\d+)?)\\s*([+\\-*/])\\s*(-?\\d+(?:\\.\\d+)?)$")
            .matchEntire(cleaned) ?: return null
        val left = match.groupValues[1].toDoubleOrNull() ?: return null
        val right = match.groupValues[3].toDoubleOrNull() ?: return null
        val result = when (match.groupValues[2]) {
            "+" -> left + right
            "-" -> left - right
            "*" -> left * right
            "/" -> if (right == 0.0) return "Non posso dividere per zero." else left / right
            else -> return null
        }
        val spoken = if (result % 1.0 == 0.0) result.roundToLong().toString() else "%.4f".format(italian, result).trimEnd('0')
        return "Il risultato è $spoken."
    }
}
