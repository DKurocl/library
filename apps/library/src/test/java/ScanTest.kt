package ua.olex.library

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.olex.library.core.PairingOffer

/** The phone reads a pairing code from a camera-like frame: padded rows, the code small and off centre, drawn as the PC draws it (correction level M). */
class ScanTest {
    private val offer = PairingOffer(listOf("192.168.1.20"), 47130, "pc-1", "DESKTOP-OLEX", "ab".repeat(32), "s3cr3t-s3cr3t-s3cr3t-s3cr3t-s3cr3t-s3cr3t1")

    private fun frame(text: String?, width: Int = 640, height: Int = 480, stride: Int = 704): ByteArray {
        val plane = ByteArray(stride * height) { 0x70 }
        if (text == null) return plane
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 260, 260, mapOf(EncodeHintType.MARGIN to 4, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
        for (y in 0 until m.height) for (x in 0 until m.width) plane[(y + 120) * stride + x + 200] = if (m.get(x, y)) 0x10 else 0xE0.toByte()
        return plane
    }

    @Test fun readsTheOfferFromPaddedRows() {
        val text = offer.encode()
        assertEquals(text, readQr(frame(text), 704, 640, 480))
        assertEquals(offer, PairingOffer.decode(readQr(frame(text), 704, 640, 480)!!))
    }

    @Test fun aFrameWithoutACodeReadsNothing() = assertNull(readQr(frame(null), 704, 640, 480))
}
