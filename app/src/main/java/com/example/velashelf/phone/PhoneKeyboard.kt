package com.example.velashelf.phone

import com.example.velashelf.phone.LanServer.Response
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Type on the phone, see it on the TV: a page with one text box, whose every keystroke goes
 * straight into the search line over the home Wi-Fi. No app to install, no account.
 */
class PhoneKeyboard(private val current: () -> String) {

    private val _text = MutableStateFlow<String?>(null)
    /** What's in the phone's box; null until the phone sends anything. */
    val text: StateFlow<String?> = _text

    private val _connected = MutableStateFlow(false)
    /** True once a phone has opened the page. */
    val connected: StateFlow<Boolean> = _connected

    private val server = LanServer("PhoneKeyboard") { request ->
        when {
            request.method == "GET" && request.path == "/" -> {
                _connected.value = true
                Response.html(PAGE.replace("{{CODE}}", request.query["k"].orEmpty()).replace("{{TEXT}}", LanServer.escape(current())))
            }
            request.method == "POST" && request.path == "/text" -> {
                val body = request.body(MAX_BYTES) ?: return@LanServer Response.text(413, "Too long")
                _text.value = body.toString(Charsets.UTF_8).replace(Regex("[\\r\\n\\t]"), " ").take(64)
                Response.json("""{"ok":true}""")
            }
            else -> Response.text(404, "Not found")
        }
    }

    val address: String? get() = server.address

    fun start() = server.start()

    fun stop() = server.stop()

    private companion object {
        const val MAX_BYTES = 1024L

        val PAGE = """
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Type on VelaShelf</title>
<style>${LanServer.STYLE}
input[type=search]{width:100%;box-sizing:border-box;font-size:22px;padding:16px;border-radius:14px;border:1px solid #8884;background:#fff;color:#1d1b22;font-family:inherit;margin-bottom:12px}
#state{font-size:14px;opacity:.7;min-height:20px}
</style></head><body><div class="wrap">
<h1>Type on your TV</h1>
<p>What you type here shows up in VelaShelf's search straight away.</p>
<div class="card">
<form id="form"><input id="q" type="search" value="{{TEXT}}" placeholder="Apps, channels, series and films" autocomplete="off" autocapitalize="off" enterkeyhint="search" autofocus></form>
<div id="state"></div>
</div></div>
<script>
const q=document.getElementById('q'),state=document.getElementById('state');
let sending=false,again=false;
function send(){
  if(sending){again=true;return}
  sending=true;
  fetch('/text?k={{CODE}}',{method:'POST',body:q.value,headers:{'Content-Type':'text/plain;charset=utf-8'}})
    .then(r=>{state.textContent=r.ok?'On the TV ✓':'The TV didn\'t take that';state.className=r.ok?'ok':'bad'})
    .catch(()=>{state.textContent='Couldn\'t reach the TV. Is the search still open?';state.className='bad'})
    .finally(()=>{sending=false;if(again){again=false;send()}});
}
q.addEventListener('input',send);
document.getElementById('form').addEventListener('submit',e=>{e.preventDefault();send();q.blur()});
q.focus();
</script></body></html>
""".trimIndent()
    }
}
