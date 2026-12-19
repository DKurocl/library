package ua.olex.library.windows

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import ua.olex.library.LazyRecord
import ua.olex.library.core.FolderCovers
import ua.olex.library.core.Kind
import ua.olex.library.core.Library
import ua.olex.library.core.PairingOffer
import ua.olex.library.core.PinnedLink
import ua.olex.library.core.SyncClient
import ua.olex.library.core.memoryDriver

/** The PC's own sync service end to end: the code it draws is read back by a QR reader and a phone pairs with it. */
class HostSyncTest {
    private val folder: File = Files.createTempDirectory("pc-sync").toFile()
    private val pcRecord = LazyRecord { Library(memoryDriver(), "pc-1") }
    private var changes = 0
    private val sync = HostSync(folder, pcRecord, "pc-1") { changes++ }

    @AfterTest fun stop() { sync.stop(); folder.deleteRecursively() }

    @Test fun aPhonePairsFromTheDrawnCodeAndSyncs() {
        val panel = sync.panel(0)
        panel.onPair()
        val code = assertNotNull(sync.code)
        val offer = assertNotNull(PairingOffer.decode(HostSync.read(code)!!)).copy(hosts = listOf("127.0.0.1"))
        val phone = LazyRecord { Library(memoryDriver(), "phone-1") }
        phone.use { add(Kind.BOOK, "Piranesi") }
        val client = SyncClient("phone-1", "Pixel 10 Pro XL", phone, FolderCovers(File(folder, "phone-covers")))
        val pairing = client.pair(offer, PinnedLink(offer.hosts, offer.port, offer.fingerprint))
        assertEquals(listOf("Pixel 10 Pro XL"), sync.devices.map { it.name })
        client.sync(pairing, PinnedLink(pairing.hosts, pairing.port, pairing.fingerprint), 1)
        assertEquals(listOf("Piranesi"), pcRecord.use { items().map { it.title } })
        assertEquals(1, changes)
        sync.panel(0).onPairClosed()
        assertNull(sync.code)
        sync.panel(0).onUnpair(sync.devices.single())
        assertEquals(emptyList(), sync.devices)
    }
}
