package com.example.velashelf.ambient

import android.content.Context
import com.example.velashelf.phone.LanServer
import com.example.velashelf.phone.LanServer.Response
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking

/**
 * "Send photos from your phone": while its screen is open, VelaShelf serves one small web page on
 * the home network. Scanning the QR code on the TV opens it on a phone, which sends the chosen
 * photos straight to the TV over Wi-Fi; no account, no cloud.
 */
class PhotoDrop(private val context: Context) {

    private val server = LanServer("PhotoDrop") { request ->
        when {
            request.method == "GET" && request.path == "/" -> Response.html(PAGE.replace("{{CODE}}", request.query["k"].orEmpty()))
            request.method == "POST" && request.path == "/upload" -> {
                if (request.length <= 0) return@LanServer Response.text(400, "Empty")
                if (request.length > MAX_BYTES) return@LanServer Response.text(413, "Too large")
                val body = request.body(MAX_BYTES) ?: return@LanServer Response.text(400, "Incomplete")
                val ok = runBlocking { GalleryLibrary.importPhoto(context, body) }
                if (ok) _received.value++
                Response.json("""{"ok":$ok}""", if (ok) 200 else 415)
            }
            else -> Response.text(404, "Not found")
        }
    }

    /** The address to open on the phone, or null if the TV has no network address. */
    val address: String? get() = server.address

    private val _received = MutableStateFlow(0)
    /** Photos added since this screen opened. */
    val received: StateFlow<Int> = _received

    fun start() = server.start()

    fun stop() = server.stop()

    private companion object {
        /** A phone photo can be large; anything bigger than this isn't a photo. */
        const val MAX_BYTES = 40L * 1024 * 1024

        /** The page the phone opens: pick photos, send them one by one, see them arrive. */
        val PAGE = """
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Send photos to VelaShelf</title>
<style>${LanServer.STYLE}
label.btn input{display:none}
#list{margin-top:16px;font-size:15px}
.row{display:flex;justify-content:space-between;padding:7px 0;border-bottom:1px solid #8882}
</style></head><body><div class="wrap">
<h1>Send photos to your TV</h1>
<p>Choose photos and they'll appear in VelaShelf's Gallery, under My Photos. They go straight to the TV over your Wi-Fi.</p>
<div class="card">
<label class="btn">Choose Photos<input id="f" type="file" accept="image/*" multiple></label>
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
