package com.walkon.app.domain.match

import org.junit.Assert.assertEquals
import org.junit.Test

class CheckoutTableLoaderTest {

    @Test
    fun testOneDartFinishes() {
        assertEquals(listOf("Bull"), CheckoutTableLoader.getCheckoutSuggestion(50, 1))
        assertEquals(listOf("Bull"), CheckoutTableLoader.getCheckoutSuggestion(50, 3))
        assertEquals(listOf("D20"), CheckoutTableLoader.getCheckoutSuggestion(40, 1))
        assertEquals(listOf("D1"), CheckoutTableLoader.getCheckoutSuggestion(2, 1))
    }

    @Test
    fun testTwoDartSetupOddScores() {
        assertEquals(emptyList<String>(), CheckoutTableLoader.getCheckoutSuggestion(3, 1))
        assertEquals(listOf("1", "D1"), CheckoutTableLoader.getCheckoutSuggestion(3, 2))
        assertEquals(listOf("1", "D19"), CheckoutTableLoader.getCheckoutSuggestion(39, 2))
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
}
