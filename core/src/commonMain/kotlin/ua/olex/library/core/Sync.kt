package ua.olex.library.core

import kotlin.jvm.Synchronized
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * Sync between the phone and the PC on the home network (SPEC.md section 2). The PC is the host: it listens over
 * HTTPS with its own certificate; the phone is the client and pins that certificate's fingerprint from the pairing
 * QR code. Each request from a paired phone carries the key the PC gave it at pairing. A sync is one exchange: the
 * phone sends its changes and asks for the PC's after the last sequence number it saw; covers follow by hash.
 * This file is the protocol without the network, so both ends are tested together in one process.
 */

/** Lets sync code use the record the screens also use, one caller at a time. */
interface RecordAccess {
    fun <T> use(block: Library.() -> T): T
}

/** Covers kept as files named by the hash of their bytes. */
interface CoverFiles {
    fun read(sha: String): ByteArray?
    /** Keeps [bytes] when they hash to [sha]; returns false (and keeps nothing) when they do not. */
    fun write(sha: String, bytes: ByteArray): Boolean
}

/** Thrown for a request the host refuses; [status] is the HTTP status the transport sends. */
class SyncRefused(val status: Int, message: String) : Exception(message)

@Serializable
data class WireChange(val e: String, val id: String, val f: String, val v: String? = null, val w: Long, val c: Int, val d: String) {
    fun toChange(): Change = Change(Entity.valueOf(e), id, f, v, Hlc(w, c, d))

    companion object {
        fun of(change: Change) = WireChange(change.entity.name, change.id, change.field, change.value, change.hlc.wall, change.hlc.counter, change.hlc.device)
    }
}

@Serializable
data class PairRequest(val secret: String, val device: String, val name: String)

@Serializable
data class PairReply(val device: String, val name: String, val key: String)

@Serializable
data class SyncRequest(val after: Long, val changes: List<WireChange>)

/** [more] when the host has more changes than one reply carries; [wanted] are covers the host shows but lacks. */
@Serializable
data class SyncReply(val changes: List<WireChange>, val upTo: Long, val more: Boolean, val applied: Int, val wanted: List<String>)

/**
 * What the PC's pairing QR code says: where to reach it, which certificate is its own, and a one-time secret.
 * Written as `library-pair:1?h=<addresses>&p=<port>&d=<device>&n=<name>&f=<sha256 of the certificate>&s=<secret>`.
 */
data class PairingOffer(val hosts: List<String>, val port: Int, val device: String, val name: String, val fingerprint: String, val secret: String) {
    fun encode(): String = PREFIX + listOf("h" to hosts.joinToString(","), "p" to port.toString(), "d" to device, "n" to name, "f" to fingerprint, "s" to secret)
        .joinToString("&") { (k, v) -> k + "=" + escape(v) }

    companion object {
        private const val PREFIX = "library-pair:1?"
        private val HEX64 = Regex("[0-9a-f]{64}")

        /** The offer in a scanned code, or null when the code is not a Library pairing code. */
        fun decode(text: String): PairingOffer? {
            if (!text.startsWith(PREFIX)) return null
            val values = text.removePrefix(PREFIX).split("&").mapNotNull {
                val i = it.indexOf('=')
                if (i <= 0) null else it.substring(0, i) to unescape(it.substring(i + 1))
            }.toMap()
            val hosts = values["h"]?.split(",")?.filter { it.isNotBlank() }.orEmpty()
            val port = values["p"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            val device = values["d"]?.takeIf { Hlc.DEVICE.matches(it) } ?: return null
            val fingerprint = values["f"]?.takeIf { HEX64.matches(it) } ?: return null
            val secret = values["s"]?.takeIf { it.length >= 16 } ?: return null
            if (hosts.isEmpty()) return null
            return PairingOffer(hosts, port, device, values["n"].orEmpty().ifBlank { "PC" }, fingerprint, secret)
        }

        private fun escape(v: String) = buildString {
            v.encodeToByteArray().forEach { b ->
                val c = b.toInt().toChar()
                if (c.isLetterOrDigit() && c.code < 128 || c in "-._~:,") append(c) else append('%').append((b.toInt() and 0xff).toString(16).padStart(2, '0'))
            }
        }

        private fun unescape(v: String): String {
            val out = mutableListOf<Byte>()
            var i = 0
            while (i < v.length) {
                if (v[i] == '%' && i + 3 <= v.length) {
                    out += v.substring(i + 1, i + 3).toInt(16).toByte(); i += 3
                } else { out += v[i].code.toByte(); i++ }
            }
            return out.toByteArray().decodeToString()
        }
    }
}

internal val wire = Json { ignoreUnknownKeys = true; explicitNulls = false }

/** A phone the PC has paired with. Only the hash of its key is kept. */
@Serializable
data class Peer(val device: String, val name: String, val keyHash: String, val since: Long, val lastSync: Long? = null)

/** The PC's list of paired phones, kept by [save] as JSON. */
class Peers(text: String?, private val save: (String) -> Unit) {
    private val list = mutableListOf<Peer>().apply { text?.let { runCatching { addAll(wire.decodeFromString<List<Peer>>(it)) } } }

    @Synchronized fun all(): List<Peer> = list.toList()
    @Synchronized fun find(device: String): Peer? = list.firstOrNull { it.device == device }
    @Synchronized fun put(peer: Peer) { list.removeAll { it.device == peer.device }; list += peer; store() }
    @Synchronized fun remove(device: String): Boolean = list.removeAll { it.device == device }.also { if (it) store() }
    private fun store() = save(wire.encodeToString(list.toList()))
}

/** Hashing and randomness the protocol needs, from the platform. */
interface SyncCrypto {
    fun sha256Hex(bytes: ByteArray): String
    fun randomToken(): String
    /** Compares without leaking where two values differ. */
    fun same(a: String, b: String): Boolean
}

/**
 * The PC's side. [pair] accepts a phone that shows the secret of the offer on screen (once, within ten minutes);
 * [authorize] names the phone behind a request; [sync] exchanges changes; covers go over by hash.
 */
class SyncHost(
    private val device: String,
    private val name: String,
    private val record: RecordAccess,
    private val peers: Peers,
    private val covers: CoverFiles,
    private val crypto: SyncCrypto,
    private val now: () -> Long,
    private val onPaired: (Peer) -> Unit = {},
    /** After each sync and each cover received, with how many changes were new here. */
    private val onSynced: (Int) -> Unit = {},
) {
    private class Open(val secret: String, val until: Long)
    private var open: Open? = null

    /** A new pairing offer for the QR code. Any earlier offer stops working. */
    @Synchronized
    fun offer(hosts: List<String>, port: Int, fingerprint: String): PairingOffer {
        val secret = crypto.randomToken()
        open = Open(secret, now() + OFFER_MILLIS)
        return PairingOffer(hosts, port, device, name, fingerprint, secret)
    }

    @Synchronized
    fun closeOffer() { open = null }

    @Synchronized
    fun pair(request: PairRequest): PairReply {
        val offer = open?.takeIf { now() < it.until } ?: throw SyncRefused(403, "No pairing is open on the PC")
        if (!crypto.same(offer.secret, request.secret)) throw SyncRefused(403, "The pairing code is not this PC's")
        if (!Hlc.DEVICE.matches(request.device) || request.device == device) throw SyncRefused(400, "Bad device id")
        open = null
        val key = crypto.randomToken()
        val peer = Peer(request.device, request.name.take(64).ifBlank { "Phone" }, crypto.sha256Hex(key.encodeToByteArray()), now())
        peers.put(peer)
        onPaired(peer)
        return PairReply(device, name, key)
    }

    /** The paired phone that sent `Authorization: Library <device> <key>`. */
    fun authorize(header: String?): Peer {
        val parts = header?.split(' ')?.takeIf { it.size == 3 && it[0] == SCHEME } ?: throw SyncRefused(401, "Not paired")
        val peer = peers.find(parts[1]) ?: throw SyncRefused(401, "Not paired")
        if (!crypto.same(peer.keyHash, crypto.sha256Hex(parts[2].encodeToByteArray()))) throw SyncRefused(401, "Not paired")
        return peer
    }

    fun sync(peer: Peer, request: SyncRequest): SyncReply {
        if (request.changes.size > MAX_CHANGES) throw SyncRefused(413, "Too many changes in one request")
        val incoming = request.changes.map { runCatching { it.toChange() }.getOrElse { throw SyncRefused(400, "Bad change") } }
        val reply = record.use {
            val applied = receive(incoming)
            val sent = incoming.toSet()
            val batch = changesSince(request.after, PAGE)
            val wanted = coversInUse().filter { covers.read(it) == null }
            SyncReply(batch.changes.filter { it !in sent }.map(WireChange::of), batch.upTo, batch.changes.size >= PAGE, applied, wanted)
        }
        peers.put(peer.copy(lastSync = now()))
        onSynced(reply.applied)
        return reply
    }

    fun cover(sha: String): ByteArray? = if (SHA.matches(sha)) covers.read(sha) else null

    fun putCover(sha: String, bytes: ByteArray) {
        if (!SHA.matches(sha) || bytes.size > MAX_COVER || !covers.write(sha, bytes)) throw SyncRefused(400, "Bad cover")
        onSynced(0)
    }

    fun unpair(peer: Peer) { peers.remove(peer.device); onPaired(peer) }

    companion object {
        const val SCHEME = "Library"
        const val OFFER_MILLIS = 10 * 60 * 1000L
        const val PAGE = 2000L
        const val MAX_CHANGES = 20_000
        const val MAX_COVER = 4 * 1024 * 1024
        internal val SHA = Regex("[0-9a-f]{64}")
    }
}

/** How the phone talks to the PC: one call per request, over a connection that trusts only the pinned certificate. */
interface SyncLink {
    /** Posts JSON and returns the JSON reply; throws [SyncRefused] for an HTTP error status. */
    fun post(path: String, body: String, auth: String?): String
    fun get(path: String, auth: String?): ByteArray?
    fun put(path: String, bytes: ByteArray, auth: String?)
}

/** The phone's pairing with the PC, as the phone keeps it. */
@Serializable
data class Pairing(
    val device: String,
    val name: String,
    val hosts: List<String>,
    val port: Int,
    val fingerprint: String,
    val key: String,
    /** The PC's sequence number this phone has every change up to. */
    val pulled: Long = 0,
    /** This phone's sequence number the PC has every change up to. */
    val pushed: Long = 0,
    val lastSync: Long? = null,
) {
    fun auth(me: String) = "${SyncHost.SCHEME} $me $key"

    fun encode(): String = wire.encodeToString(this)

    companion object {
        fun decode(text: String?): Pairing? = text?.let { runCatching { wire.decodeFromString<Pairing>(it) }.getOrNull() }
    }
}

/** What one sync did, for Settings. */
data class SyncResult(val received: Int, val sent: Int, val coversIn: Int, val coversOut: Int)

/** The phone's side: pairing from a scanned offer, and a sync that runs every page and cover there is. */
class SyncClient(private val me: String, private val myName: String, private val record: RecordAccess, private val covers: CoverFiles) {
    fun pair(offer: PairingOffer, link: SyncLink): Pairing {
        val reply = wire.decodeFromString<PairReply>(link.post("/pair", wire.encodeToString(PairRequest(offer.secret, me, myName)), null))
        if (reply.device != offer.device) throw SyncRefused(409, "A different PC answered")
        return Pairing(reply.device, reply.name, offer.hosts, offer.port, offer.fingerprint, reply.key)
    }

    /** Runs one sync and returns the pairing with its new sequence numbers; [SyncRefused] 401 means the PC unpaired. */
    fun sync(pairing: Pairing, link: SyncLink, now: Long): Pair<Pairing, SyncResult> {
        val auth = pairing.auth(me)
        var pulled = pairing.pulled
        var pushed = pairing.pushed
        var received = 0
        var sent = 0
        var wanted: List<String> = emptyList()
        do {
            val out = record.use { changesSince(pushed, SyncHost.PAGE) }
            val reply = wire.decodeFromString<SyncReply>(link.post("/sync", wire.encodeToString(SyncRequest(pulled, out.changes.map(WireChange::of))), auth))
            sent += reply.applied
            pushed = out.upTo
            received += record.use { receive(reply.changes.map(WireChange::toChange)) }
            pulled = reply.upTo
            wanted = reply.wanted
        } while (reply.more || out.changes.size >= SyncHost.PAGE)
        var coversOut = 0
        wanted.forEach { sha -> covers.read(sha)?.let { link.put("/cover/$sha", it, auth); coversOut++ } }
        var coversIn = 0
        record.use { coversInUse() }.filter { covers.read(it) == null }.forEach { sha ->
            link.get("/cover/$sha", auth)?.let { if (covers.write(sha, it)) coversIn++ }
        }
        return pairing.copy(pulled = pulled, pushed = pushed, lastSync = now) to SyncResult(received, sent, coversIn, coversOut)
    }

    /** Tells the PC to forget this phone. The phone forgets the PC whether or not the PC is reachable. */
    fun unpair(pairing: Pairing, link: SyncLink) {
        link.post("/unpair", "{}", pairing.auth(me))
    }
}
