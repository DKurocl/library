package ua.olex.library.windows.games

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Fetches [url] into [to]; [progress] gets bytes so far and the total when known. Only https is fetched. */
fun interface Downloader {
    fun download(url: String, to: File, progress: (Long, Long?) -> Unit)
}

/** Who signed a Windows file (its Authenticode certificate's subject), or null when it is not validly signed. */
fun interface SignatureCheck {
    fun signer(file: File): String?
}

/** The PC's own HTTPS client; downloads go to a part file first, so a broken download never looks finished. */
object HttpDownloader : Downloader {
    override fun download(url: String, to: File, progress: (Long, Long?) -> Unit) {
        val address = URI(url)
        require(address.scheme == "https") { "Only https addresses are fetched" }
        val c = address.toURL().openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "Library/1 (personal app)")
            if (c.responseCode !in 200..299) throw IOException("The server answered ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 }
            to.parentFile?.mkdirs()
            val part = File(to.path + ".part")
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (done > MAX) throw IOException("The download is too large")
                        progress(done, total)
                    }
                }
            }
            to.delete()
            if (!part.renameTo(to)) throw IOException("The download could not be saved")
        } finally {
            c.disconnect()
        }
    }

    private const val MAX = 1024L * 1024 * 1024
}

/** Windows' own Authenticode check, through PowerShell's Get-AuthenticodeSignature. */
object WindowsSignatures : SignatureCheck {
    override fun signer(file: File): String? = runCatching { ask(file).takeIf { it.startsWith("Valid|") }?.substringAfter('|')?.takeIf { it.contains("CN=") } }.getOrNull()

    /** What Windows says about [file]: "Status|Subject", or an error's text. */
    fun ask(file: File): String {
        val script = "\$s = Get-AuthenticodeSignature -LiteralPath \$env:LIBRARY_FILE; " +
            "[Console]::Out.Write([string]\$s.Status + '|' + \$s.SignerCertificate.Subject)"
        return windowsPowerShell(script, mapOf("LIBRARY_FILE" to file.absolutePath))
    }
}

/**
 * Runs [script] in Windows PowerShell 5.1 and gives its output. PSModulePath is dropped: one inherited from
 * PowerShell 7 points 5.1 at modules it cannot load.
 */
internal fun windowsPowerShell(script: String, env: Map<String, String> = emptyMap()): String {
    val p = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", script)
        .apply { environment().remove("PSModulePath"); environment().putAll(env) }
        .redirectErrorStream(true).start()
    p.outputStream.close()
    val out = p.inputStream.bufferedReader().readText().trim()
    if (!p.waitFor(60, TimeUnit.SECONDS)) { p.destroy(); error("Windows PowerShell did not answer") }
    return out
}

/** Hex digest of [file]. */
fun File.digest(algorithm: String): String {
    val d = MessageDigest.getInstance(algorithm)
    inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) { val n = input.read(buffer); if (n < 0) break; d.update(buffer, 0, n) }
    }
    return d.digest().joinToString("") { "%02x".format(it) }
}
