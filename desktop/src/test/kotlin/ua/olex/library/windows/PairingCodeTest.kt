package ua.olex.library.windows

import kotlin.test.Test
import kotlin.test.assertEquals
import ua.olex.library.core.JavaCrypto
import ua.olex.library.core.PairingOffer

/** Every pairing code the PC shows reads back with the phone's reader, though a few raw codes would not. */
class PairingCodeTest {
    private fun offer() = PairingOffer(listOf("192.168.1.23", "10.5.0.2"), 47130, java.util.UUID.randomUUID().toString(), "DESKTOP-OLEX",
        JavaCrypto.sha256Hex(JavaCrypto.randomToken().toByteArray()), JavaCrypto.randomToken()).encode()

    @Test fun everyShownCodeReads() {
        val raw = List(300) { offer() }.count { HostSync.read(HostSync.qr(it)) != it }
        println("Raw codes zxing missed: $raw of 300")
        var shown = ""
        val unread = (1..300).count { HostSync.read(HostSync.readableCode { offer().also { shown = it } }) != shown }
        assertEquals(0, unread)
    }
}
