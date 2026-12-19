package ua.olex.library.core

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.net.BindException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * The PC's TLS identity: an EC P-256 key and a self-signed certificate, made once and kept in [file]. The phone pins the
 * certificate's SHA-256 ([fingerprint]) from the pairing code, so no authority is involved.
 */
class SyncIdentity private constructor(val tls: SSLContext, val fingerprint: String) {
    companion object {
        private const val ALIAS = "pc"
        // The file is in the user's own app data; the password only satisfies the PKCS12 format.
        private val PASSWORD = "library-pc".toCharArray()

        fun open(file: File): SyncIdentity {
            val store = KeyStore.getInstance("PKCS12")
            if (file.isFile) file.inputStream().use { store.load(it, PASSWORD) } else {
                store.load(null, null)
                val (key, cert) = selfSigned("Library PC")
                store.setKeyEntry(ALIAS, key, PASSWORD, arrayOf(cert))
                file.parentFile?.mkdirs()
                val part = File(file.path + ".part")
                part.outputStream().use { store.store(it, PASSWORD) }
                check(part.renameTo(file)) { "The PC's certificate could not be saved" }
            }
            val cert = store.getCertificate(ALIAS) as X509Certificate
            val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, PASSWORD) }
            val tls = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, SecureRandom()) }
            return SyncIdentity(tls, sha256(cert.encoded))
        }

        /** A version 1 X.509 certificate for [name], valid for 30 years, signed by its own key (DER written here). */
        internal fun selfSigned(name: String): Pair<java.security.PrivateKey, X509Certificate> {
            val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            val ecdsaSha256 = seq(oid(1, 2, 840, 10045, 4, 3, 2))
            val dn = seq(set(seq(oid(2, 5, 4, 3), der(0x0c, name.toByteArray()))))
            val now = ZonedDateTime.now(ZoneOffset.UTC).minusDays(1)
            val time = DateTimeFormatter.ofPattern("yyMMddHHmmss'Z'")
            val serial = BigInteger(127, SecureRandom()).add(BigInteger.ONE).toByteArray()
            val tbs = seq(
                der(0x02, serial), ecdsaSha256, dn,
                seq(der(0x17, now.format(time).toByteArray()), der(0x17, now.plusYears(30).format(time).toByteArray())),
                dn, pair.public.encoded,
            )
            val signature = Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(tbs); sign() }
            val certificate = seq(tbs, ecdsaSha256, der(0x03, byteArrayOf(0) + signature))
            val cert = CertificateFactory.getInstance("X.509").generateCertificate(certificate.inputStream()) as X509Certificate
            cert.verify(pair.public)
            return pair.private to cert
        }

        private fun der(tag: Int, body: ByteArray): ByteArray {
            val n = body.size
            val length = when {
                n < 0x80 -> byteArrayOf(n.toByte())
                n < 0x100 -> byteArrayOf(0x81.toByte(), n.toByte())
                else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
            }
            return byteArrayOf(tag.toByte()) + length + body
        }

        private fun seq(vararg parts: ByteArray) = der(0x30, parts.fold(ByteArray(0)) { a, b -> a + b })
        private fun set(vararg parts: ByteArray) = der(0x31, parts.fold(ByteArray(0)) { a, b -> a + b })

        private fun oid(vararg arcs: Int): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(arcs[0] * 40 + arcs[1])
            arcs.drop(2).forEach { arc ->
                val bytes = mutableListOf(arc and 0x7f)
                var v = arc shr 7
                while (v > 0) { bytes.add(0, (v and 0x7f) or 0x80); v = v shr 7 }
                bytes.forEach(out::write)
            }
            return der(0x06, out.toByteArray())
        }
    }
}

/**
 * Serves [host] over HTTPS on the home network: `POST /pair`, `POST /sync`, `GET` and `PUT /cover/<sha256>`,
 * `POST /unpair`. Requests from addresses outside the local network are refused.
 */
class SyncServer(private val host: SyncHost, private val identity: SyncIdentity, private val preferredPort: Int = PORT) {
    private var server: HttpsServer? = null
    private val pool = Executors.newFixedThreadPool(4) { r -> Thread(r, "sync").apply { isDaemon = true } }

    val port: Int get() = server?.address?.port ?: 0

    fun start(): Int {
        val s = try {
            HttpsServer.create(InetSocketAddress(preferredPort), 16)
        } catch (_: BindException) {
            HttpsServer.create(InetSocketAddress(0), 16)
        }
        s.httpsConfigurator = HttpsConfigurator(identity.tls)
        s.executor = pool
        s.createContext("/") { exchange -> exchange.use { handle(it) } }
        s.start()
        server = s
        return port
    }

    fun stop() {
        server?.stop(0)
        server = null
        pool.shutdownNow()
    }

    /** A pairing code for this PC's addresses on the local network. */
    fun offer(): PairingOffer = host.offer(localAddresses(), port, identity.fingerprint)

    private fun handle(x: HttpExchange) {
        try {
            if (!x.remoteAddress.address.run { isSiteLocalAddress || isLoopbackAddress || isLinkLocalAddress }) throw SyncRefused(403, "Only the home network")
            val path = x.requestURI.path
            val method = x.requestMethod
            when {
                method == "POST" && path == "/pair" -> json(x, wire.encodeToString(host.pair(wire.decodeFromString<PairRequest>(body(x, 64 * 1024).decodeToString()))))
                method == "POST" && path == "/sync" -> {
                    val peer = host.authorize(x.requestHeaders.getFirst("Authorization"))
                    val request = runCatching { wire.decodeFromString<SyncRequest>(body(x, MAX_BODY).decodeToString()) }.getOrElse { throw SyncRefused(400, "Bad request") }
                    json(x, wire.encodeToString(host.sync(peer, request)))
                }
                method == "POST" && path == "/unpair" -> { host.unpair(host.authorize(x.requestHeaders.getFirst("Authorization"))); json(x, "{}") }
                path.startsWith("/cover/") -> {
                    host.authorize(x.requestHeaders.getFirst("Authorization"))
                    val sha = path.removePrefix("/cover/")
                    when (method) {
                        "GET" -> host.cover(sha)?.let { send(x, 200, "image/jpeg", it) } ?: throw SyncRefused(404, "No such cover")
                        "PUT" -> { host.putCover(sha, body(x, SyncHost.MAX_COVER)); send(x, 204, null, ByteArray(0)) }
                        else -> throw SyncRefused(405, "Not allowed")
                    }
                }
                else -> throw SyncRefused(404, "Not found")
            }
        } catch (e: SyncRefused) {
            send(x, e.status, "text/plain", (e.message ?: "").toByteArray())
        } catch (e: Exception) {
            send(x, 500, "text/plain", "The PC could not do that".toByteArray())
        }
    }

    private fun body(x: HttpExchange, limit: Int): ByteArray = readLimited(x.requestBody, limit)

    private fun json(x: HttpExchange, text: String) = send(x, 200, "application/json", text.toByteArray())

    private fun send(x: HttpExchange, status: Int, type: String?, bytes: ByteArray) {
        type?.let { x.responseHeaders.set("Content-Type", it) }
        x.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        if (bytes.isNotEmpty()) x.responseBody.use { it.write(bytes) }
    }

    companion object {
        const val PORT = 47130
        const val MAX_BODY = 32 * 1024 * 1024

        /** This PC's IPv4 addresses on the local network, the ones a phone on the same Wi-Fi can reach. */
        fun localAddresses(): List<String> = NetworkInterface.networkInterfaces().toList()
            .filter { runCatching { it.isUp && !it.isLoopback && !it.isVirtual }.getOrDefault(false) }
            .flatMap { it.inetAddresses().toList() }
            .filter { it is Inet4Address && it.isSiteLocalAddress }
            .map { it.hostAddress }
            .ifEmpty { listOf("127.0.0.1") }
    }
}
