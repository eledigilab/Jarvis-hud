package it.poliba.jarvishud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAssistantTest {
    @Test
    fun performsSimpleAddition() {
        assertEquals("Il risultato è 5.", LocalAssistant.reply("quanto fa 2 più 3"))
    }

    @Test
    fun refusesDivisionByZero() {
        assertEquals("Non posso dividere per zero.", LocalAssistant.reply("calcola 8 diviso 0"))
    }

    @Test
    fun explainsLocalModeForGeneralQuestions() {
        assertTrue(LocalAssistant.reply("Spiegami la relatività").startsWith("Modalità locale"))
    }
}
