package com.walkon.app.domain.match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckoutTableLoaderTest {

    @Test
    fun testOneDartFinishes() {
        assertEquals(listOf("Bull"), CheckoutTableLoader.getCheckoutSuggestion(50, 1))
        assertEquals(listOf("10", "D20"), CheckoutTableLoader.getCheckoutSuggestion(50, 3))
        assertEquals(listOf("18", "D16"), CheckoutTableLoader.getCheckoutSuggestion(50, 2))
        assertEquals(listOf("D20"), CheckoutTableLoader.getCheckoutSuggestion(40, 1))
        assertEquals(listOf("D1"), CheckoutTableLoader.getCheckoutSuggestion(2, 1))
    }

    @Test
    fun testTwoDartSetupOddScores() {
        assertEquals(emptyList<String>(), CheckoutTableLoader.getCheckoutSuggestion(3, 1))
        assertEquals(listOf("1", "D1"), CheckoutTableLoader.getCheckoutSuggestion(3, 2))
        assertEquals(listOf("7", "D16"), CheckoutTableLoader.getCheckoutSuggestion(39, 2))
    }

    @Test
    fun testInvalidInputsAndBogeyScores() {
        assertEquals(emptyList<String>(), CheckoutTableLoader.getCheckoutSuggestion(1, 2))
        assertEquals(emptyList<String>(), CheckoutTableLoader.getCheckoutSuggestion(171, 3))
        assertEquals(emptyList<String>(), CheckoutTableLoader.getCheckoutSuggestion(50, 0))
        assertEquals(emptyList<String>(), CheckoutTableLoader.getCheckoutSuggestion(50, 4))
        assertEquals(emptyList<String>(), CheckoutTableLoader.getCheckoutSuggestion(159, 3)) // Bogey score
    }

    @Test
    fun testCheckoutRoutes41To170() {
        // Score 40-plus routes
        val route100Dart3 = CheckoutTableLoader.getCheckoutSuggestion(100, 3)
        assertEquals(listOf("T20", "D20"), route100Dart3)

        val route101Dart2 = CheckoutTableLoader.getCheckoutSuggestion(101, 2)
        assertEquals(listOf("T17", "Bull"), route101Dart2)

        val route100Dart1 = CheckoutTableLoader.getCheckoutSuggestion(100, 1)
        assertEquals(emptyList<String>(), route100Dart1)
    }

    @Test
    fun testAllValidScoresCheckoutSuggestionWith3Darts() {
        val bogeyScores = CheckoutTableLoader.BOGEY_SCORES

        fun parseScore(token: String): Int {
            return when {
                token == "Bull" -> 50
                token == "25" -> 25
                token.startsWith("T") -> token.substring(1).toInt() * 3
                token.startsWith("D") -> token.substring(1).toInt() * 2
                else -> token.toInt()
            }
        }

        fun isDoubleOrBull(token: String): Boolean {
            return token == "Bull" || (token.startsWith("D") && token.substring(1).toIntOrNull() in 1..20)
        }

        for (remaining in 2..170) {
            if (remaining in bogeyScores) continue

            val suggestion = CheckoutTableLoader.getCheckoutSuggestion(remaining, 3)
            assertTrue("Checkout-Vorschlag für Rest $remaining mit 3 Darts darf nicht leer sein", suggestion.isNotEmpty())

            val totalScore = suggestion.sumOf { parseScore(it) }
            assertEquals("Punktsumme für Rest $remaining muss exakt $remaining sein", remaining, totalScore)

            val lastToken = suggestion.last()
            assertTrue("Letzter Dart von Checkout-Vorschlag für Rest $remaining muss Doppel oder Bull sein (war '$lastToken')", isDoubleOrBull(lastToken))
        }
    }
}
