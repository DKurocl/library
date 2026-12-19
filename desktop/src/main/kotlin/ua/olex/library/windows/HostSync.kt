package ua.olex.library.windows

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.net.InetAddress
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo
import ua.olex.library.PairedDevice
import ua.olex.library.SyncPanel
import ua.olex.library.core.FolderCovers
import ua.olex.library.core.JavaCrypto
import ua.olex.library.core.Peers
import ua.olex.library.core.RecordAccess
import ua.olex.library.core.SyncHost
import ua.olex.library.core.SyncIdentity
import ua.olex.library.core.SyncServer

/**
 * The PC's side of sync: the HTTPS server for paired phones, the pairing code, and the PC's name on the home network
 * (mDNS, `_library._tcp`) so a phone finds it after its address changes. The server runs only while a phone is paired
 * or the pairing page is open, so a PC that never pairs never listens.
 */
internal class HostSync(folder: File, record: RecordAccess, private val device: String, private val changed: () -> Unit) {
    private val peersFile = File(folder, "peers.json")
    private val peers = Peers(peersFile.takeIf { it.isFile }?.readText()) { text ->
        val part = File(peersFile.path + ".part"); part.writeText(text)
        if (!part.renameTo(peersFile)) { peersFile.delete(); part.renameTo(peersFile) }
    }
    private val name = System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() } ?: "PC"
    private val host = SyncHost(device, name, record, peers, FolderCovers(File(folder, "covers")), JavaCrypto, System::currentTimeMillis,
        onPaired = { devices = list() }, onSynced = { devices = list(); changed() })
    private val identityFile = File(folder, "pc.p12")
    private var server: SyncServer? = null
    private var mdns: List<JmDNS> = emptyList()

    var devices by mutableStateOf(list())
        private set
    var code by mutableStateOf<List<BooleanArray>?>(null)
        private set

    fun panel(now: Long) = SyncPanel(
        devices = devices, isHost = true, pairTitle = "Pair a phone", pairSummary = "Show a code to scan with Library on your phone",
        onPair = ::openPairing, onUnpair = { unpair(it.id) }, pairCode = code, onPairClosed = ::closePairing, now = now,
    )

    /** Starts serving when a phone is already paired. */
    fun start() { if (peers.all().isNotEmpty()) runCatching { serve() } }

    fun stop() {
        mdns.forEach { runCatching { it.unregisterAllServices(); it.close() } }
        mdns = emptyList()
        server?.stop()
        server = null
    }

    private fun list() = peers.all().map { PairedDevice(it.device, it.name, it.lastSync) }

    @Synchronized
    private fun serve(): SyncServer = server ?: SyncServer(host, SyncIdentity.open(identityFile)).also {
        it.start()
        server = it
        mdns = SyncServer.localAddresses().mapNotNull { address ->
            runCatching {
                JmDNS.create(InetAddress.getByName(address), "library-pc").apply {
                    registerService(ServiceInfo.create(SERVICE, "Library-" + device.take(8), it.port, 0, 0, mapOf("d" to device)))
                }
            }.getOrNull()
        }
    }

    private fun openPairing() {
        code = runCatching { readableCode { serve().offer().encode() } }.getOrNull()
    }

    private fun closePairing() {
        host.closeOffer()
        code = null
        if (peers.all().isEmpty()) stop()
    }

    private fun unpair(id: String) {
        peers.remove(id)
        devices = list()
        if (peers.all().isEmpty() && code == null) stop()
    }

    companion object {
        const val SERVICE = "_library._tcp.local."

        /**
         * The modules of a QR code for [text], without the quiet zone (the page draws it). Correction level M: zxing,
         * the phone's reader, fails on this length of code at level L (tested in ScanTest).
         */
        /**
         * A code from [offer] that the phone's reader reads back. zxing misses about 3 codes in 100 even when drawn
         * perfectly (a run of data that looks like a corner square); a new offer has a new secret and a new pattern.
         */
        fun readableCode(offer: () -> String): List<BooleanArray> {
            repeat(9) {
                val text = offer()
                val modules = qr(text)
                if (read(modules) == text) return modules
            }
            return qr(offer())
        }

        /** What zxing's QR reader, the one the phone uses, reads from [modules] drawn 4 px a module with the quiet zone. */
        fun read(modules: List<BooleanArray>): String? {
            val n = modules.size
            val side = (n + 8) * 4
            val pixels = ByteArray(side * side) { i ->
                val x = i % side / 4 - 4
                val y = i / side / 4 - 4
                if (x in 0 until n && y in 0 until n && modules[y][x]) 0 else -1
            }
            val source = PlanarYUVLuminanceSource(pixels, side, side, 0, 0, side, side, false)
            return try {
                QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)).text
            } catch (_: ReaderException) {
                null
            }
        }

        fun qr(text: String): List<BooleanArray> {
            val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
                mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
            return List(m.height) { y -> BooleanArray(m.width) { x -> m.get(x, y) } }
        }
    }
}
