package ua.olex.library.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/**
 * The catalogues' network over the platform's HTTPS client. Only https addresses are fetched; answers above [limit] bytes are
 * refused, so a wrong address cannot fill the memory. It blocks while it waits: call it off the main thread.
 */
class HttpWeb(private val limit: Int = 8 * 1024 * 1024) : Web {
    override suspend fun get(url: String): String = request(url, null).decodeToString()
    override suspend fun postJson(url: String, body: String): String = request(url, body).decodeToString()

    /** The bytes at [url], such as a cover picture. */
    suspend fun bytes(url: String): ByteArray = request(url, null)

    private fun request(url: String, json: String?): ByteArray {
        val address = URI(url)
        require(address.scheme == "https") { "Only https addresses are fetched" }
        val connection = address.toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "Library/1 (personal app)")
            connection.setRequestProperty("Accept", "application/json, image/*")
            if (json != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(json.encodeToByteArray()) }
            }
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("The catalogue answered $code")
            return connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > limit) throw IOException("The answer is too large")
                }
                out.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }
}
