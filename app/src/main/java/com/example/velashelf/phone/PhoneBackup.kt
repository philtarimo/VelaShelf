package com.example.velashelf.phone

import com.example.velashelf.phone.LanServer.Response
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * Save & Restore with a phone, for TVs without a file manager or USB port to spare: the phone saves
 * the backup as a file, and later sends it back to this TV or to another one. Nothing leaves the
 * home network.
 */
class PhoneBackup(
    private val export: suspend () -> String,
    /** Restores the backup; returns an error message, or null when it worked. */
    private val restore: suspend (String) -> String?,
) {
    private val _status = MutableStateFlow<String?>(null)
    /** What the phone last did, for the TV to say. */
    val status: StateFlow<String?> = _status

    private val server = LanServer("PhoneBackup") { request ->
        when {
            request.method == "GET" && request.path == "/" -> {
                if (_status.value == null) _status.value = "Phone connected."
                Response.html(PAGE.replace("{{CODE}}", request.query["k"].orEmpty()))
            }
            request.method == "GET" && request.path == "/VelaShelf-backup.json" -> {
                val json = runBlocking { export() }
                _status.value = "Backup saved to your phone."
                Response(200, "application/json", json.toByteArray(), mapOf("Content-Disposition" to "attachment; filename=\"VelaShelf-backup.json\""))
            }
            request.method == "POST" && request.path == "/restore" -> {
                val body = request.body(MAX_BYTES) ?: return@LanServer Response.json("""{"error":"That file is too big to be a backup."}""", 413)
                val error = runBlocking { restore(body.toString(Charsets.UTF_8)) }
                _status.value = if (error == null) "Restored from your phone. Everything is back as it was saved." else "Couldn't restore: $error"
                if (error == null) Response.json("""{"ok":true}""")
                else Response.json(JSONObject().put("error", error).toString(), 400)
            }
            else -> Response.text(404, "Not found")
        }
    }

    val address: String? get() = server.address

    fun start() = server.start()

    fun stop() = server.stop()

    private companion object {
        const val MAX_BYTES = 4L * 1024 * 1024

        val PAGE = """
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Back up VelaShelf</title>
<style>${LanServer.STYLE}
label.btn input{display:none}
h2{font-size:18px;margin:0 0 6px}
#state{margin-top:12px;font-size:15px;min-height:20px}
</style></head><body><div class="wrap">
<h1>Back up your TV</h1>
<p>Keep VelaShelf's setup (viewers, layouts, looks, glances, shortcuts and Live TV sources) on this phone, and bring it back here or on another TV. The parent PIN stays on each TV.</p>
<div class="card">
<h2>Save</h2>
<p>Saves a file called VelaShelf-backup.json to your phone.</p>
<a class="btn" href="/VelaShelf-backup.json?k={{CODE}}" download="VelaShelf-backup.json">Save Backup to This Phone</a>
</div>
<div class="card">
<h2>Restore</h2>
<p>Choose a backup saved earlier. It replaces everything set up on the TV now.</p>
<label class="btn quiet">Restore from a Backup…<input id="f" type="file" accept=".json,application/json,text/plain"></label>
<div id="state"></div>
</div></div>
<script>
const f=document.getElementById('f'),state=document.getElementById('state');
f.addEventListener('change',async()=>{
  const file=f.files[0];f.value='';
  if(!file)return;
  if(!confirm('Replace everything set up on the TV with this backup?'))return;
  state.textContent='Restoring…';state.className='';
  try{
    const r=await fetch('/restore?k={{CODE}}',{method:'POST',body:await file.text(),headers:{'Content-Type':'application/json'}});
    const j=await r.json().catch(()=>({}));
    state.textContent=r.ok?'Restored. Look at the TV ✓':(j.error||'The TV couldn\'t restore that file.');
    state.className=r.ok?'ok':'bad';
  }catch(e){state.textContent='Couldn\'t reach the TV. Is Save & Restore still open?';state.className='bad';}
});
</script></body></html>
""".trimIndent()
    }
}
