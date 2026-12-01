package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.card.CardNetwork
import io.github.temenossavant.lattice.core.card.PaymentCards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentCardsTest {
    @Test fun luhn() {
        assertTrue(PaymentCards.luhnValid("4111 1111 1111 1111"))
        assertTrue(PaymentCards.luhnValid("378282246310005"))
        assertFalse(PaymentCards.luhnValid("4111 1111 1111 1112"))
    }

    @Test fun networks() {
        assertEquals(CardNetwork.VISA, CardNetwork.detect("4111111111111111"))
        assertEquals(CardNetwork.MASTERCARD, CardNetwork.detect("5555555555554444"))
        assertEquals(CardNetwork.MASTERCARD, CardNetwork.detect("2223003122003222"))
        assertEquals(CardNetwork.AMEX, CardNetwork.detect("378282246310005"))
        assertEquals(CardNetwork.DISCOVER, CardNetwork.detect("6011111111111117"))
        assertEquals(CardNetwork.JCB, CardNetwork.detect("3530111333300000"))
    }

    @Test fun formatting() {
        assertEquals("4111 1111 1111 1111", PaymentCards.format("4111111111111111"))
        assertEquals("3782 822463 10005", PaymentCards.format("378282246310005"))
        assertEquals("•••• 1111", PaymentCards.masked("4111111111111111"))
        assertEquals("04/29", PaymentCards.formatExpiry(4, 2029))
    }
}
