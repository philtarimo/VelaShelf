package com.example.velashelf.phone

import com.example.velashelf.phone.LanServer.Response
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Shows a long text from the TV (a crash report) on a phone, where it can be read in full,
 * copied or saved, and passed on to whoever is fixing it.
 */
class PhoneText(private val title: String, private val fileName: String, private val text: () -> String) {

    private val _opened = MutableStateFlow(false)
    val opened: StateFlow<Boolean> = _opened

    private val server = LanServer("PhoneText") { request ->
        val code = request.query["k"].orEmpty()
        when {
            request.method == "GET" && request.path == "/" -> {
                _opened.value = true
                Response.html(
                    PAGE.replace("{{TITLE}}", LanServer.escape(title)).replace("{{FILE}}", LanServer.escape(fileName))
                        .replace("{{CODE}}", code).replace("{{TEXT}}", LanServer.escape(text())),
                )
            }
            request.method == "GET" && request.path == "/$fileName" ->
                Response(200, "text/plain; charset=utf-8", text().toByteArray(), mapOf("Content-Disposition" to "attachment; filename=\"$fileName\""))
            else -> Response.text(404, "Not found")
        }
    }

    val address: String? get() = server.address

    fun start() = server.start()

    fun stop() = server.stop()

    private companion object {
        val PAGE = """
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{{TITLE}}</title>
<style>${LanServer.STYLE}
pre{white-space:pre-wrap;word-break:break-word;font-size:12px;line-height:1.45;max-height:60vh;overflow:auto;margin:0 0 16px}
.row{display:flex;gap:12px}
</style></head><body><div class="wrap">
<h1>{{TITLE}}</h1>
<p>From VelaShelf on your TV. Copy it or save it to pass it on; nothing has been sent anywhere.</p>
<div class="card"><pre id="t">{{TEXT}}</pre>
<div class="row"><button class="btn" id="copy">Copy</button><a class="btn quiet" href="/{{FILE}}?k={{CODE}}" download="{{FILE}}">Save</a></div>
</div></div>
<script>
document.getElementById('copy').addEventListener('click',async e=>{
  const t=document.getElementById('t').textContent;
  try{await navigator.clipboard.writeText(t);e.target.textContent='Copied ✓'}
  catch(_){const r=document.createRange();r.selectNodeContents(document.getElementById('t'));const s=getSelection();s.removeAllRanges();s.addRange(r);e.target.textContent='Selected: copy it'}
});
</script></body></html>
""".trimIndent()
    }
}
