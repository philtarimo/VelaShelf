package com.example.velashelf.phone

import com.example.velashelf.phone.LanServer.Response
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Type on the phone, see it on the TV: a page with one text box, whose every keystroke goes
 * straight into a box on the TV over the home Wi-Fi. No app to install, no account. Used by
 * Search, and by form boxes for long things like playlist addresses.
 *
 * [current] is what the TV's box holds when the page opens. [title], [hint] and [placeholder] are
 * the page's words; [maxChars] how much it takes; [inputType] the HTML input type ("search", "url",
 * "text"), which picks the phone's keyboard.
 */
class PhoneKeyboard(
    private val current: () -> String,
    private val title: String = "Type on your TV",
    private val hint: String = "What you type here shows up in VelaShelf's search straight away.",
    private val placeholder: String = "Apps, channels, series and films",
    private val maxChars: Int = 64,
    private val inputType: String = "search",
) {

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
                Response.html(
                    PAGE.replace("{{TITLE}}", LanServer.escape(title))
                        .replace("{{HINT}}", LanServer.escape(hint))
                        .replace("{{PLACEHOLDER}}", LanServer.escape(placeholder))
                        .replace("{{TYPE}}", inputType)
                        .replace("{{ENTER}}", if (inputType == "search") "search" else "done")
                        .replace("{{MAX}}", maxChars.toString())
                        .replace("{{CODE}}", request.query["k"].orEmpty())
                        .replace("{{TEXT}}", LanServer.escape(current())),
                )
            }
            request.method == "POST" && request.path == "/text" -> {
                val body = request.body(maxChars * 4L + 64) ?: return@LanServer Response.text(413, "Too long")
                _text.value = body.toString(Charsets.UTF_8).replace(Regex("[\\r\\n\\t]"), " ").take(maxChars)
                Response.json("""{"ok":true}""")
            }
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
input.q{width:100%;box-sizing:border-box;font-size:20px;padding:16px;border-radius:14px;border:1px solid #8884;background:#fff;color:#1d1b22;font-family:inherit;margin-bottom:12px}
@media (prefers-color-scheme:dark){input.q{background:#141218;color:#ece8f3}}
#state{font-size:14px;opacity:.7;min-height:20px}
</style></head><body><div class="wrap">
<h1>{{TITLE}}</h1>
<p>{{HINT}}</p>
<div class="card">
<form id="form"><input id="q" class="q" type="{{TYPE}}" value="{{TEXT}}" maxlength="{{MAX}}" placeholder="{{PLACEHOLDER}}" autocomplete="off" autocapitalize="off" autocorrect="off" spellcheck="false" enterkeyhint="{{ENTER}}" autofocus></form>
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
    .catch(()=>{state.textContent='Couldn\'t reach the TV. Is the box still open on it?';state.className='bad'})
    .finally(()=>{sending=false;if(again){again=false;send()}});
}
q.addEventListener('input',send);
document.getElementById('form').addEventListener('submit',e=>{e.preventDefault();send();q.blur()});
q.focus();
</script></body></html>
""".trimIndent()
    }
}
