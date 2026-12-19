package ua.olex.library.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PairingOfferTest {
    private val offer = PairingOffer(listOf("192.168.1.20", "10.0.0.5"), 47130, "pc-1", "Olex's desk & PC", "ab".repeat(32), "s3cr3t-s3cr3t-s3cr3t")

    @Test fun roundTrips() = assertEquals(offer, PairingOffer.decode(offer.encode()))

    @Test fun refusesOtherCodes() {
        assertNull(PairingOffer.decode("https://example.com"))
        assertNull(PairingOffer.decode(offer.encode().replace("f=" + "ab".repeat(32), "f=xyz")))
        assertNull(PairingOffer.decode(offer.encode().replace("p=47130", "p=0")))
    }
}
