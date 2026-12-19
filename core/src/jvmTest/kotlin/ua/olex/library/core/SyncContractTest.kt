package ua.olex.library.core

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The PC's real HTTPS server and the phone's pinned client in one process, over loopback: pairing, edits on both
 * sides, edits made apart, covers, a record larger than one page, unpairing and pairing again.
 */
class SyncContractTest {
    private val dir: File = Files.createTempDirectory("sync").toFile()
    private var time = 1_800_000_000_000L
    private val clock = { time }

    private class Side(device: String, now: () -> Long) : RecordAccess {
        val library = Library(memoryDriver(), device, now)
        override fun <T> use(block: Library.() -> T): T = synchronized(this) { library.block() }
    }

    private val pc = Side("pc-1", clock)
    private val phone = Side("phone-1", clock)
    private val pcCovers = FolderCovers(File(dir, "pc-covers"))
    private val phoneCovers = FolderCovers(File(dir, "phone-covers"))
    private val peersFile = File(dir, "peers.json")
    private val peers = Peers(null) { peersFile.writeText(it) }
    private val host = SyncHost("pc-1", "Desk", pc, peers, pcCovers, JavaCrypto, clock)
    private val server = SyncServer(host, SyncIdentity.open(File(dir, "pc.p12")), preferredPort = 0).apply { start() }
    private val client = SyncClient("phone-1", "Pixel", phone, phoneCovers)

    @AfterTest fun stop() { server.stop(); dir.deleteRecursively() }

    private fun loopback(offer: PairingOffer) = offer.copy(hosts = listOf("127.0.0.1"))
    private fun link(p: Pairing) = PinnedLink(p.hosts, p.port, p.fingerprint)
    private fun paired(): Pairing { val offer = loopback(server.offer()); return client.pair(offer, PinnedLink(offer.hosts, offer.port, offer.fingerprint)) }
    private fun sync(p: Pairing): Pairing { time += 1000; return client.sync(p, link(p), time).first }
    private fun titles(side: Side) = side.use { items().map { it.title to it.status }.sortedBy { it.first } }

    @Test fun pairingNeedsTheShownSecretOnce() {
        val offer = loopback(server.offer())
        val wrong = assertFailsWith<SyncRefused> { client.pair(offer.copy(secret = "x".repeat(43)), PinnedLink(offer.hosts, offer.port, offer.fingerprint)) }
        assertEquals(403, wrong.status)
        val pairing = client.pair(offer, PinnedLink(offer.hosts, offer.port, offer.fingerprint))
        assertEquals("Desk", pairing.name)
        assertEquals(listOf("phone-1"), peers.all().map { it.device })
        assertTrue(pairing.key !in peersFile.readText(), "the PC keeps only the key's hash")
        val again = assertFailsWith<SyncRefused> { client.pair(offer, PinnedLink(offer.hosts, offer.port, offer.fingerprint)) }
        assertEquals(403, again.status)
    }

    @Test fun anOfferExpires() {
        val offer = loopback(server.offer())
        time += SyncHost.OFFER_MILLIS + 1
        assertEquals(403, assertFailsWith<SyncRefused> { client.pair(offer, PinnedLink(offer.hosts, offer.port, offer.fingerprint)) }.status)
    }

    @Test fun editsOnBothSidesMeet() {
        var p = paired()
        pc.use { add(Kind.GAME, "Outer Wilds") }
        phone.use { add(Kind.BOOK, "Piranesi") }
        p = sync(p)
        assertEquals(titles(pc), titles(phone))
        assertEquals(listOf("Outer Wilds", "Piranesi"), titles(phone).map { it.first })
        val id = phone.use { items().first { it.title == "Outer Wilds" }.id }
        phone.use { edit(id, Edit.SetStatus(Status.ACTIVE)) }
        p = sync(p)
        assertEquals(Status.ACTIVE, pc.use { item(id)!!.status })
        assertEquals(0, client.sync(p, link(p), time).second.received, "nothing new comes back twice")
    }

    @Test fun editsMadeApartKeepTheNewest() {
        var p = paired()
        val id = pc.use { add(Kind.FILM, "Perfect Days") }
        p = sync(p)
        time += 10; phone.use { edit(id, Edit.Rating(3)) }
        time += 10; pc.use { edit(id, Edit.Rating(5)) }
        time += 10; phone.use { edit(id, Edit.Notes("Seen twice")) }
        p = sync(p)
        p = sync(p)
        listOf(pc, phone).forEach { side ->
            val item = side.use { item(id)!! }
            assertEquals(5, item.rating)
            assertEquals("Seen twice", item.notes)
        }
    }

    @Test fun coversTravelByHash() {
        var p = paired()
        val a = "cover from the pc".toByteArray(); val shaA = sha256(a)
        val b = "cover from the phone".toByteArray(); val shaB = sha256(b)
        assertTrue(pcCovers.write(shaA, a)); assertTrue(phoneCovers.write(shaB, b))
        assertTrue(!pcCovers.write(shaB, a), "bytes that do not match their hash are refused")
        pc.use { add(Kind.GAME, "Hades", Edit.Cover(shaA)) }
        phone.use { add(Kind.MANGA, "Frieren", Edit.Cover(shaB)) }
        time += 1000
        val (next, result) = client.sync(p, link(p), time)
        p = next
        assertEquals(1, result.coversIn); assertEquals(1, result.coversOut)
        assertEquals(a.toList(), phoneCovers.read(shaA)!!.toList())
        assertEquals(b.toList(), pcCovers.read(shaB)!!.toList())
    }

    @Test fun aLargeRecordGoesInPages() {
        var p = paired()
        pc.use { repeat(1500) { add(Kind.BOOK, "Book $it") } }
        phone.use { repeat(1200) { add(Kind.FILM, "Film $it") } }
        p = sync(p)
        assertEquals(2700, phone.use { items().size })
        assertEquals(2700, pc.use { items().size })
        assertTrue(p.pulled > SyncHost.PAGE)
    }

    @Test fun onlyThePairedCertificateIsTrusted() {
        val p = paired()
        val other = p.copy(fingerprint = "0".repeat(64))
        val error = runCatching { client.sync(other, link(other), time) }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error !is SyncRefused, "the TLS handshake fails before anything is sent")
        assertEquals(0, pc.use { items().size })
    }

    @Test fun aWrongKeyIsRefused() {
        val p = paired().copy(key = "not-the-key")
        assertEquals(401, assertFailsWith<SyncRefused> { client.sync(p, link(p), time) }.status)
    }

    @Test fun unpairAndPairAgain() {
        var p = paired()
        pc.use { add(Kind.GAME, "Celeste") }
        p = sync(p)
        client.unpair(p, link(p))
        assertNull(peers.find("phone-1"))
        assertEquals(401, assertFailsWith<SyncRefused> { client.sync(p, link(p), time) }.status)
        phone.use { add(Kind.SHOW, "Severance") }
        val fresh = sync(paired())
        assertEquals(titles(pc), titles(phone))
        assertEquals(2, pc.use { items().size })
        assertTrue(fresh.lastSync != null)
    }

    @Test fun theIdentityStaysTheSame() {
        val file = File(dir, "pc.p12")
        assertEquals(SyncIdentity.open(file).fingerprint, SyncIdentity.open(file).fingerprint)
    }
}
