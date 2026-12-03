package com.example.velashelf.ambient

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import kotlin.random.Random

/**
 * "Send photos from your phone": while its screen is open, VelaShelf serves one small web page on
 * the home network. Scanning the QR code on the TV opens it on a phone, which sends the chosen
 * photos straight to the TV over Wi-Fi; no account, no cloud. A code that only the TV shows (in the
 * QR code's address) is needed for every request, so only someone who can see the screen can send.
 */
class PhotoDrop(private val context: Context) {

    /** The address to open on the phone, or null if the TV has no network address. */
    val address: String? get() = _address
    private var _address: String? = null

    private val _received = MutableStateFlow(0)
    /** Photos added since this screen opened. */
    val received: StateFlow<Int> = _received

    private val code = (1..6).map { "abcdefghjkmnpqrstuvwxyz23456789".random() }.joinToString("")
    private var server: ServerSocket? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start() {
        val ip = localAddress() ?: return
        val socket = (8765..8775).firstNotNullOfOrNull { port -> runCatching { ServerSocket(port) }.getOrNull() }
            ?: runCatching { ServerSocket(0) }.getOrNull() ?: return
        server = socket
        _address = "http://$ip:${socket.localPort}/?k=$code"
        scope.launch {
            while (true) {
                val client = try {
                    socket.accept()
                } catch (e: SocketException) {
                    break // stopped
                }
                launch { client.use { handle(it) } }
            }
        }
    }

    fun stop() {
        runCatching { server?.close() }
        scope.cancel()
    }

    private fun handle(socket: Socket) {
        socket.soTimeout = 30_000
        val input = BufferedInputStream(socket.getInputStream())
        val out = socket.getOutputStream()
        try {
            val head = readHead(input) ?: return
            val requestLine = head.lineSequence().first()
            val (method, target) = requestLine.split(" ").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "/") }
            val path = target.substringBefore('?')
            val query = target.substringAfter('?', "").split('&').associate {
                URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
            }
            if (query["k"] != code) return respond(out, 403, "text/plain", "This page needs the code shown on the TV.".toByteArray())
            when {
                method == "GET" && path == "/" -> respond(out, 200, "text/html; charset=utf-8", PAGE.replace("{{CODE}}", code).toByteArray())
                method == "POST" && path == "/upload" -> {
                    val length = head.lineSequence().firstOrNull { it.startsWith("content-length:", ignoreCase = true) }
                        ?.substringAfter(':')?.trim()?.toLongOrNull() ?: -1
                    if (length <= 0) return respond(out, 400, "text/plain", "Empty".toByteArray())
                    if (length > MAX_BYTES) return respond(out, 413, "text/plain", "Too large".toByteArray())
                    val body = readExactly(input, length.toInt()) ?: return respond(out, 400, "text/plain", "Incomplete".toByteArray())
                    val ok = runBlocking { GalleryLibrary.importPhoto(context, body) }
                    if (ok) _received.value++
                    respond(out, if (ok) 200 else 415, "application/json", """{"ok":$ok}""".toByteArray())
                }
                else -> respond(out, 404, "text/plain", "Not found".toByteArray())
            }
        } catch (e: Exception) {
            Log.d("PhotoDrop", "request failed: ${e.message}")
        }
    }

    /** The request line and headers, up to the blank line; the body is left in [input]. */
    private fun readHead(input: InputStream): String? {
        val bytes = java.io.ByteArrayOutputStream()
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

    private fun readExactly(input: InputStream, length: Int): ByteArray? {
        val buffer = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(buffer, read, length - read)
            if (n < 0) return null
            read += n
        }
        return buffer
    }

    private fun respond(out: OutputStream, status: Int, type: String, body: ByteArray) {
        val reason = when (status) { 200 -> "OK"; 403 -> "Forbidden"; 404 -> "Not Found"; 413 -> "Too Large"; 415 -> "Unsupported"; else -> "Bad Request" }
        out.write("HTTP/1.1 $status $reason\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(body)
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

    private companion object {
        /** A phone photo can be large; anything bigger than this isn't a photo. */
        const val MAX_BYTES = 40L * 1024 * 1024

        /** The page the phone opens: pick photos, send them one by one, see them arrive. */
        val PAGE = """
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Send photos to VelaShelf</title>
<style>
:root{color-scheme:light dark}
body{margin:0;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;background:#f4f2f7;color:#1d1b22}
@media (prefers-color-scheme:dark){body{background:#141218;color:#ece8f3}.card{background:#211e27!important}}
.wrap{max-width:520px;margin:0 auto;padding:28px 18px}
h1{font-size:24px;margin:0 0 6px}p{margin:0 0 18px;opacity:.75;line-height:1.45}
.card{background:#fff;border-radius:18px;padding:20px;box-shadow:0 4px 18px #0001}
label.pick{display:block;text-align:center;padding:18px;border-radius:14px;background:linear-gradient(135deg,#FF8A5B,#EA4C7E 55%,#7B3AD6);color:#fff;font-weight:600;font-size:17px}
input{display:none}
#list{margin-top:16px;font-size:15px}
.row{display:flex;justify-content:space-between;padding:7px 0;border-bottom:1px solid #8882}
.ok{color:#2a9d62}.bad{color:#d0453f}
</style></head><body><div class="wrap">
<h1>Send photos to your TV</h1>
<p>Choose photos and they'll appear in VelaShelf's Gallery, under My Photos. They go straight to the TV over your Wi-Fi.</p>
<div class="card">
<label class="pick">Choose Photos<input id="f" type="file" accept="image/*" multiple></label>
<div id="list"></div>
</div></div>
<script>
const f=document.getElementById('f'),list=document.getElementById('list');
f.addEventListener('change',async()=>{
  for(const file of f.files){
    const row=document.createElement('div');row.className='row';
    row.innerHTML='<span></span><span>Sending…</span>';row.firstChild.textContent=file.name;list.prepend(row);
    try{
      const r=await fetch('/upload?k={{CODE}}',{method:'POST',body:file,headers:{'Content-Type':file.type||'application/octet-stream'}});
      row.lastChild.textContent=r.ok?'On the TV ✓':(r.status==413?'Too large':'Not a photo');
      row.lastChild.className=r.ok?'ok':'bad';
    }catch(e){row.lastChild.textContent='Couldn\'t reach the TV';row.lastChild.className='bad';}
  }
  f.value='';
});
</script></body></html>
""".trimIndent()
    }
}
