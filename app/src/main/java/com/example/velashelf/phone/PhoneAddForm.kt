package com.example.velashelf.phone

import com.example.velashelf.phone.LanServer.Response
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * Adds a Live TV playlist or stream from a phone: a page with the whole form (playlist or stream,
 * name, address, and a guide address for a playlist), whose Add button sends it straight to the
 * TV. Long addresses are pasted on the phone instead of typed with the remote.
 *
 * [taken] says whether a playlist address is already saved, so the phone can say so at once.
 * The first add waits on the TV for the streams notice, and the phone says so.
 */
class PhoneAddForm(
    private val taken: (String) -> Boolean,
    /** True until the streams notice has been accepted on the TV; adds then wait for it there. */
    private val waitsForNotice: () -> Boolean,
    /** True when playlists need Premium; the TV then offers it, and the phone says so. */
    private val needsPremium: () -> Boolean = { false },
) {

    /** What the phone asked to add. [guide] is blank for a stream, or a playlist without one. */
    data class Submission(val playlist: Boolean, val name: String, val url: String, val guide: String)

    private val _added = MutableSharedFlow<Submission>(extraBufferCapacity = 8)
    /** Each add from the phone, once. */
    val added: SharedFlow<Submission> = _added

    private val _connected = MutableStateFlow(false)
    /** True once a phone has opened the page. */
    val connected: StateFlow<Boolean> = _connected

    private val server = LanServer("PhoneAddForm") { request ->
        when {
            request.method == "GET" && request.path == "/" -> {
                _connected.value = true
                Response.html(PAGE.replace("{{CODE}}", request.query["k"].orEmpty()))
            }
            request.method == "POST" && request.path == "/add" -> {
                val body = request.body(MAX_BYTES) ?: return@LanServer reply("That's too long.")
                val json = runCatching { JSONObject(body.toString(Charsets.UTF_8)) }.getOrNull()
                    ?: return@LanServer reply("The TV couldn't read that.")
                val playlist = json.optString("kind") == "playlist"
                val name = json.optString("name").oneLine().take(60)
                val url = json.optString("url").oneLine()
                val guide = if (playlist) json.optString("guide").oneLine() else ""
                val problem = when {
                    url.isBlank() -> "Enter the address."
                    playlist && !url.isWebAddress() -> "A playlist address starts with http:// or https://."
                    !playlist && STREAM_SCHEMES.none { url.startsWith(it) } ->
                        "A stream address starts with http://, https://, udp://, rtp://, rtsp:// or rtmp://."
                    guide.isNotBlank() && !guide.isWebAddress() -> "A guide address starts with http:// or https://."
                    playlist && taken(url) -> "This playlist is already on the TV."
                    else -> null
                }
                if (problem != null) return@LanServer reply(problem)
                val waiting = waitsForNotice()
                if (!_added.tryEmit(Submission(playlist, name, url, guide))) return@LanServer reply("The TV is busy. Try again in a moment.")
                if (playlist && needsPremium()) return@LanServer reply("Playlists are part of VelaShelf Premium. Get it on the TV, then add this again.")
                Response.json("""{"ok":true,"waiting":$waiting}""")
            }
            else -> Response.text(404, "Not found")
        }
    }

    val address: String? get() = server.address

    fun start() = server.start()

    fun stop() = server.stop()

    private fun reply(error: String) = Response.json(JSONObject().put("ok", false).put("error", error).toString())

    private fun String.oneLine() = replace(Regex("[\\r\\n\\t]"), " ").trim()

    private fun String.isWebAddress() = startsWith("http://") || startsWith("https://")

    private companion object {
        const val MAX_BYTES = 16 * 1024L
        val STREAM_SCHEMES = listOf("http://", "https://", "udp://", "rtp://", "rtsp://", "rtmp://")

        val PAGE = """
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Add to VelaShelf Live TV</title>
<style>${LanServer.STYLE}
label{display:block;font-size:14px;opacity:.75;margin:14px 0 6px}
input.f{width:100%;box-sizing:border-box;font-size:17px;padding:14px;border-radius:12px;border:1px solid #8884;background:#fff;color:#1d1b22;font-family:inherit}
@media (prefers-color-scheme:dark){input.f{background:#141218;color:#ece8f3}}
.seg{display:flex;gap:8px;margin-bottom:4px}
.seg button{flex:1;padding:12px;border-radius:12px;border:1px solid #8886;background:transparent;color:inherit;font-size:16px;font-family:inherit}
.seg button.on{background:#8883;font-weight:600}
#state{font-size:15px;min-height:22px;margin-top:12px}
.btn{margin-top:18px}
</style></head><body><div class="wrap">
<h1>Add to Live TV</h1>
<p>Paste or type here, then Add to TV. It shows up in VelaShelf straight away.</p>
<div class="card">
<div class="seg"><button id="kp" class="on" type="button">M3U Playlist</button><button id="ks" type="button">Single Stream</button></div>
<form id="form">
<label for="name">Name (optional)</label>
<input id="name" class="f" maxlength="60" autocomplete="off">
<label for="url" id="urlLabel">Playlist address</label>
<input id="url" class="f" type="url" maxlength="2048" placeholder="https://…/playlist.m3u" autocomplete="off" autocapitalize="off" autocorrect="off" spellcheck="false">
<div id="guideBox">
<label for="guide">Program guide (EPG) address (optional)</label>
<input id="guide" class="f" type="url" maxlength="2048" placeholder="Leave empty to use the guide the playlist names" autocomplete="off" autocapitalize="off" autocorrect="off" spellcheck="false">
</div>
<button class="btn" id="add" type="submit">Add to TV</button>
<div id="state"></div>
</form>
</div></div>
<script>
let kind='playlist';
const ${'$'}=id=>document.getElementById(id);
function pick(k){kind=k;${'$'}('kp').className=k=='playlist'?'on':'';${'$'}('ks').className=k=='stream'?'on':'';
  ${'$'}('guideBox').style.display=k=='playlist'?'':'none';
  ${'$'}('urlLabel').textContent=k=='playlist'?'Playlist address':'Stream address';
  ${'$'}('url').placeholder=k=='playlist'?'https://…/playlist.m3u':'http://… or udp://@239.0.0.1:1234';
  ${'$'}('url').type=k=='playlist'?'url':'text';}
${'$'}('kp').onclick=()=>pick('playlist');${'$'}('ks').onclick=()=>pick('stream');
${'$'}('form').addEventListener('submit',e=>{e.preventDefault();
  const s=${'$'}('state');s.className='';s.textContent='Sending…';${'$'}('add').disabled=true;
  fetch('/add?k={{CODE}}',{method:'POST',headers:{'Content-Type':'application/json'},
    body:JSON.stringify({kind,name:${'$'}('name').value,url:${'$'}('url').value,guide:${'$'}('guide').value})})
  .then(r=>r.json()).then(j=>{
    if(j.ok){s.className='ok';s.textContent=j.waiting?'Sent. To finish, accept the notice on the TV (only asked the first time).':'Added on the TV ✓ Add another, or put the phone down.';${'$'}('name').value='';${'$'}('url').value='';${'$'}('guide').value=''}
    else{s.className='bad';s.textContent=j.error}})
  .catch(()=>{s.className='bad';s.textContent='Couldn\'t reach the TV. Is Live TV settings still open on it?'})
  .finally(()=>{${'$'}('add').disabled=false});
});
</script></body></html>
""".trimIndent()
    }
}
