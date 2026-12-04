package com.example.velashelf.phone

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder

/**
 * A tiny web server on the home network, for the pages a phone opens from a QR code on the TV
 * (send photos, type a search, back up settings). It runs only while its screen is open.
 *
 * Every request must carry a code that only the TV shows (in the QR code's address), so only
 * someone who can see the screen gets in.
 */
class LanServer(private val name: String, private val handle: (Request) -> Response) {

    class Request(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        private val head: String,
        private val input: InputStream,
    ) {
        /** The request's Content-Length, or -1 without one. */
        val length: Long = head.lineSequence().firstOrNull { it.startsWith("content-length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toLongOrNull() ?: -1

        /**
         * Streams the body into [out], for uploads too big to hold in memory; false when it's
         * missing, cut short or bigger than [max] bytes. [progress] hears the bytes so far.
         */
        fun copyBody(out: OutputStream, max: Long, progress: (Long) -> Unit = {}): Boolean {
            if (length <= 0 || length > max) return false
            val buffer = ByteArray(64 * 1024)
            var read = 0L
            while (read < length) {
                val n = input.read(buffer, 0, minOf(buffer.size.toLong(), length - read).toInt())
                if (n < 0) return false
                out.write(buffer, 0, n)
                read += n
                progress(read)
            }
            return true
        }

        /** The whole body, or null when it's missing, cut short or bigger than [max] bytes. */
        fun body(max: Long): ByteArray? {
            if (length < 0 || length > max) return null
            val buffer = ByteArray(length.toInt())
            var read = 0
            while (read < buffer.size) {
                val n = input.read(buffer, read, buffer.size - read)
                if (n < 0) return null
                read += n
            }
            return buffer
        }
    }

    class Response(val status: Int, val type: String, val body: ByteArray, val headers: Map<String, String> = emptyMap()) {
        companion object {
            fun text(status: Int, text: String) = Response(status, "text/plain; charset=utf-8", text.toByteArray())
            fun html(page: String) = Response(200, "text/html; charset=utf-8", page.toByteArray())
            fun json(text: String, status: Int = 200) = Response(status, "application/json", text.toByteArray())
        }
    }

    /**
     * The code every request needs; it's part of [address]. Eight characters from a secure random
     * source: some 850 billion possibilities, and [MAX_WRONG_CODES] guesses before the page shuts.
     */
    val code: String = java.security.SecureRandom().let { random ->
        (1..8).map { CODE_LETTERS[random.nextInt(CODE_LETTERS.length)] }.joinToString("")
    }

    /** Requests that came with a code, but the wrong one. */
    private val wrongCodes = java.util.concurrent.atomic.AtomicInteger()

    /** The address to open on the phone, or null if the TV has no network address. */
    var address: String? = null
        private set

    private var server: ServerSocket? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start() {
        val ip = localAddress() ?: return
        val socket = (8765..8775).firstNotNullOfOrNull { port -> runCatching { ServerSocket(port) }.getOrNull() }
            ?: runCatching { ServerSocket(0) }.getOrNull() ?: return
        server = socket
        address = "http://$ip:${socket.localPort}/?k=$code"
        scope.launch {
            while (true) {
                val client = try {
                    socket.accept()
                } catch (e: SocketException) {
                    break // stopped
                }
                launch { client.use { serve(it) } }
            }
        }
    }

    fun stop() {
        runCatching { server?.close() }
        scope.cancel()
    }

    private fun serve(socket: Socket) {
        socket.soTimeout = 30_000
        val input = BufferedInputStream(socket.getInputStream())
        val out = socket.getOutputStream()
        try {
            val head = readHead(input) ?: return
            val (method, target) = head.lineSequence().first().split(" ").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "/") }
            val query = target.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate {
                URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
            }
            val given = query["k"]
            val response = if (given != code) {
                // Someone trying codes: after a few dozen wrong ones the page closes, and the TV's
                // dialog has to be opened again (with a new code) to use it. A request with no
                // code at all, like a browser's favicon.ico, isn't a guess.
                if (given != null && wrongCodes.incrementAndGet() >= MAX_WRONG_CODES) {
                    Log.w(name, "too many wrong codes; closing")
                    respond(out, Response.text(403, "Closed after too many wrong codes. Open the page again from the TV."))
                    stop()
                    return
                }
                Response.text(403, "This page needs the code shown on the TV.")
            } else {
                handle(Request(method, target.substringBefore('?'), query, head, input))
            }
            respond(out, response)
        } catch (e: Exception) {
            Log.d(name, "request failed: ${e.message}")
        }
    }

    /** The request line and headers, up to the blank line; the body is left in [input]. */
    private fun readHead(input: InputStream): String? {
        val bytes = ByteArrayOutputStream()
        var matched = 0
        val end = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
        while (matched < 4) {
            val b = input.read()
            if (b < 0 || bytes.size() > 16 * 1024) return null
            bytes.write(b)
            matched = if (b.toByte() == end[matched]) matched + 1 else if (b.toByte() == end[0]) 1 else 0
        }
        return bytes.toString("ISO-8859-1")
    }

    private fun respond(out: OutputStream, r: Response) {
        val reason = when (r.status) { 200 -> "OK"; 403 -> "Forbidden"; 404 -> "Not Found"; 413 -> "Too Large"; 415 -> "Unsupported"; else -> "Bad Request" }
        val extra = r.headers.entries.joinToString("") { "${it.key}: ${it.value}\r\n" }
        out.write("HTTP/1.1 ${r.status} $reason\r\nContent-Type: ${r.type}\r\nContent-Length: ${r.body.size}\r\nCache-Control: no-store\r\n${extra}Connection: close\r\n\r\n".toByteArray())
        out.write(r.body)
        out.flush()
    }

    /** The TV's address on the home network: Ethernet or Wi-Fi, IPv4. */
    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .sortedBy { if (it.name.startsWith("eth")) 0 else if (it.name.startsWith("wlan")) 1 else 2 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    companion object {
        /** No look-alikes (0/o, 1/l/i), so the code can be typed from the screen too. */
        private const val CODE_LETTERS = "abcdefghjkmnpqrstuvwxyz23456789"
        private const val MAX_WRONG_CODES = 30

        /** [text] made safe to put inside HTML. */
        fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

        /** The look the phone pages share, matching the TV's. */
        const val STYLE = """
:root{color-scheme:light dark}
body{margin:0;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;background:#f4f2f7;color:#1d1b22}
@media (prefers-color-scheme:dark){body{background:#141218;color:#ece8f3}.card{background:#211e27!important}input[type=search]{background:#141218!important;color:#ece8f3}}
.wrap{max-width:520px;margin:0 auto;padding:28px 18px}
h1{font-size:24px;margin:0 0 6px}p{margin:0 0 18px;opacity:.75;line-height:1.45}
.card{background:#fff;border-radius:18px;padding:20px;box-shadow:0 4px 18px #0001;margin-bottom:16px}
.btn{display:block;width:100%;box-sizing:border-box;text-align:center;padding:16px;border:0;border-radius:14px;background:linear-gradient(135deg,#FF8A5B,#EA4C7E 55%,#7B3AD6);color:#fff;font-weight:600;font-size:17px;text-decoration:none;font-family:inherit}
.btn.quiet{background:#8882;color:inherit}
.ok{color:#2a9d62}.bad{color:#d0453f}
"""
    }
}
