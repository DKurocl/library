package ua.olex.library.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** The platform's SHA-256 and secure random, for the sync protocol. */
object JavaCrypto : SyncCrypto {
    private val random = SecureRandom()

    override fun sha256Hex(bytes: ByteArray): String = sha256(bytes)

    override fun randomToken(): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))

    override fun same(a: String, b: String): Boolean = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
}

fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** Covers as `<sha256>.jpg` in [dir], the folder the cover store uses. A file is kept only when its bytes match its name. */
class FolderCovers(private val dir: File) : CoverFiles {
    override fun read(sha: String): ByteArray? = file(sha).takeIf { it.isFile }?.readBytes()

    override fun write(sha: String, bytes: ByteArray): Boolean {
        if (sha256(bytes) != sha) return false
        val file = file(sha)
        if (file.isFile) return true
        dir.mkdirs()
        val part = File(dir, "$sha.part")
        part.writeBytes(bytes)
        return part.renameTo(file) || file.isFile
    }

    private fun file(sha: String) = File(dir, "$sha.jpg")
}

/** Trusts the one certificate whose SHA-256 is [fingerprint], the PC's own from the pairing code, and nothing else. */
class PinnedTrust(private val fingerprint: String) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("No certificate")
        if (sha256(leaf.encoded) != fingerprint) throw CertificateException("Not the paired PC")
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?): Unit =
        throw CertificateException("The phone does not accept connections")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

/**
 * HTTPS to the PC at each of [hosts] in turn until one answers, trusting only the pinned certificate. The host name is
 * an address, so it is checked by the certificate's fingerprint instead of its name. Blocking: call off the main thread.
 */
class PinnedLink(hosts: List<String>, private val port: Int, private val fingerprint: String) : SyncLink {
    private val order = hosts.toMutableList()
    private val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(PinnedTrust(fingerprint)), SecureRandom()) }

    /** The address that answered last, tried first next time. */
    val reached: String? get() = order.firstOrNull()

    override fun post(path: String, body: String, auth: String?): String =
        request(path, "POST", body.toByteArray(), "application/json", auth)!!.decodeToString()

    override fun get(path: String, auth: String?): ByteArray? = try {
        request(path, "GET", null, null, auth)
    } catch (e: SyncRefused) {
        if (e.status == 404) null else throw e
    }

    override fun put(path: String, bytes: ByteArray, auth: String?) {
        request(path, "PUT", bytes, "application/octet-stream", auth)
    }

    private fun request(path: String, method: String, body: ByteArray?, type: String?, auth: String?): ByteArray? {
        var last: Exception? = null
        for (host in order.toList()) {
            try {
                return once(host, path, method, body, type, auth).also { order.remove(host); order.add(0, host) }
            } catch (e: SyncRefused) {
                throw e
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IllegalStateException("No address for the PC")
    }

    private fun once(host: String, path: String, method: String, body: ByteArray?, type: String?, auth: String?): ByteArray? {
        val name = if (':' in host) "[$host]" else host
        val c = URI("https://$name:$port$path").toURL().openConnection() as HttpsURLConnection
        c.sslSocketFactory = tls.socketFactory
        c.setHostnameVerifier { _, session -> runCatching { sha256(session.peerCertificates[0].encoded) == fingerprint }.getOrDefault(false) }
        c.requestMethod = method
        c.connectTimeout = 4_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = false
        auth?.let { c.setRequestProperty("Authorization", it) }
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", type)
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            val status = c.responseCode
            if (status !in 200..299) {
                val message = c.errorStream?.let { readLimited(it, 4096).decodeToString() }.orEmpty()
                throw SyncRefused(status, message.ifBlank { "The PC answered $status" })
            }
            return if (status == HttpURLConnection.HTTP_NO_CONTENT) ByteArray(0) else readLimited(c.inputStream, MAX_REPLY)
        } finally {
            c.disconnect()
        }
    }

    private companion object {
        const val MAX_REPLY = 64 * 1024 * 1024
    }
}

/** Reads at most [limit] bytes and fails beyond that, so a bad peer cannot fill memory. */
fun readLimited(input: InputStream, limit: Int): ByteArray = input.use {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
        val n = it.read(buf)
        if (n < 0) break
        if (out.size() + n > limit) throw SyncRefused(413, "Too large")
        out.write(buf, 0, n)
    }
    out.toByteArray()
}
