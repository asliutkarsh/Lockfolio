package dev.lockfolio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardsTest {
    /** Numbers for testing, none of which belongs to a real card. */
    private val samples = mapOf(
        "4111 1111 1111 1111" to CardNetwork.VISA,
        "5555 5555 5555 4444" to CardNetwork.MASTERCARD,
        "2223 0031 2200 3222" to CardNetwork.MASTERCARD,
        "3782 822463 10005" to CardNetwork.AMERICAN_EXPRESS,
        "6011 1111 1111 1117" to CardNetwork.DISCOVER,
        "3056 930902 5904" to CardNetwork.DINERS_CLUB,
        "3530 1113 3330 0000" to CardNetwork.JCB,
        "6200 0000 0000 0005" to CardNetwork.UNIONPAY,
        "6521 5000 0000 0006" to CardNetwork.RUPAY,
    )

    @Test fun `the network is known from the number`() {
        samples.forEach { (number, network) -> assertEquals(number, network, CardNetwork.of(number)) }
    }

    @Test fun `the network shows as soon as it is certain`() {
        fun first(number: String) = (1..number.length).firstOrNull { CardNetwork.of(number.take(it)) != null }
        assertEquals(1, first("4111111111111111"))
        assertEquals(2, first("378282246310005"))
        assertEquals("65 is Discover or RuPay, and 650 only Discover", 3, first("6500000000000002"))
        assertEquals("6521 is either as well", 6, first("6521500000000006"))
        assertNull(CardNetwork.of(""))
        assertNull(CardNetwork.of("9999"))
    }

    @Test fun `a typo is found, and nothing is said before the number is complete`() {
        samples.keys.forEach { assertEquals(it, true, CardNumber.isRight(it)) }
        assertNull(CardNumber.isRight("4111 1111 1111 111"))
        assertEquals(false, CardNumber.isRight("4111 1111 1111 1112"))
        assertEquals("Two digits swapped", false, CardNumber.isRight("5555 5555 5554 5444"))
        assertTrue(CardNumber.luhn("79927398713"))
        (0..9).filter { it != 3 }.forEach { assertFalse(CardNumber.luhn("7992739871$it")) }
    }

    @Test fun `numbers have their gaps where the card has them`() = samples.keys.forEach { assertEquals(it, CardNumber.spaced(it.filter(Char::isDigit))) }
}
