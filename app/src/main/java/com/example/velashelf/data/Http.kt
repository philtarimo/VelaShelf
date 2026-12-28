package com.example.velashelf.data

import java.net.HttpURLConnection
import java.net.URL

/** Minimal blocking HTTP GET helpers; call from Dispatchers.IO. */
object Http {
    // Who is asking and how to reach them, as Wikimedia's and MET Norway's policies ask of every app.
    private val USER_AGENT = "VelaShelf/${com.example.velashelf.BuildConfig.VERSION_NAME} (Android TV launcher; +https://play.google.com/store/apps/details?id=${com.example.velashelf.BuildConfig.APPLICATION_ID})"

    fun getString(url: String, timeoutMs: Int = 8000, maxBytes: Int = 25 * 1024 * 1024, headers: Map<String, String> = emptyMap()): String =
        getBytes(url, timeoutMs, maxBytes, headers).toString(Charsets.UTF_8)

    fun getBytes(url: String, timeoutMs: Int = 15000, maxBytes: Int = 25 * 1024 * 1024, headers: Map<String, String> = emptyMap()): ByteArray =
        stream(url, timeoutMs, headers) { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > maxBytes) error("Response too large")
            }
            out.toByteArray()
        }

    /** Opens [url] and hands its body to [read] as a stream, for files too big to hold in memory. */
    fun <T> stream(url: String, timeoutMs: Int = 15000, headers: Map<String, String> = emptyMap(), read: (java.io.InputStream) -> T): T {
        var target = url
        // Follow redirects by hand so http → https hops (which HttpURLConnection refuses) work too.
        repeat(5) {
            val conn = URL(target).openConnection() as HttpURLConnection
            conn.connectTimeout = 6000
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", USER_AGENT)
            headers.forEach { (name, value) -> conn.setRequestProperty(name, value) }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    target = URL(URL(target), conn.getHeaderField("Location") ?: error("Redirect without location")).toString()
                    return@repeat
                }
                if (code !in 200..299) error("HTTP $code from $target")
                return conn.inputStream.use(read)
            } finally {
                conn.disconnect()
            }
        }
        error("Too many redirects")
    }
}
