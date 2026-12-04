package com.example.velashelf.phone

import android.content.Context
import com.example.velashelf.phone.LanServer.Response
import com.example.velashelf.update.ApkInstaller
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File

/**
 * "Install an App from Your Phone": the phone sends an APK over the home Wi-Fi, and Android's own
 * installer asks on the TV whether to install it. Nothing installs without that confirmation.
 */
class PhoneApps(private val context: Context) {

    sealed interface Status {
        data object Waiting : Status
        data object Connected : Status
        data class Receiving(val name: String, val percent: Int) : Status
        /** Handed to Android's installer, which is asking on the TV. */
        data class Confirming(val app: String) : Status
        data class Failed(val message: String) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Waiting)
    val status: StateFlow<Status> = _status

    private val server = LanServer("PhoneApps") { request ->
        when {
            request.method == "GET" && request.path == "/" -> {
                if (_status.value == Status.Waiting) _status.value = Status.Connected
                Response.html(PAGE.replace("{{CODE}}", request.query["k"].orEmpty()))
            }
            request.method == "POST" && request.path == "/apk" -> receive(request)
            else -> Response.text(404, "Not found")
        }
    }

    private fun receive(request: LanServer.Request): Response {
        fun fail(message: String, status: Int = 400): Response {
            _status.value = Status.Failed(message)
            return Response.json(JSONObject().put("error", message).toString(), status)
        }
        val name = request.query["name"].orEmpty().substringAfterLast('/').take(80).ifBlank { "app.apk" }
        if (request.length > MAX_BYTES) return fail("That file is too big for this TV.", 413)
        if (!ApkInstaller.allowed(context)) {
            ApkInstaller.askToAllow(context)
            return fail("Allow VelaShelf to install apps on the TV's screen, then send it again.", 403)
        }
        // A file of its own, so two phones sending at once can't write into each other's.
        val file = File.createTempFile("from-phone-", ".apk", context.cacheDir)
        // Whatever happens, the upload doesn't stay behind: an app can run to gigabytes, and the
        // installer keeps its own copy of one it takes.
        try {
            val size = request.length.coerceAtLeast(1)
            var shown = -1
            val complete = try {
                file.outputStream().use { out ->
                    request.copyBody(out, MAX_BYTES) { read ->
                        val percent = (read * 100 / size).toInt()
                        if (percent != shown) {
                            shown = percent
                            _status.value = Status.Receiving(name, percent)
                        }
                    }
                }
            } catch (e: java.io.IOException) {
                false // the phone went quiet or left the Wi-Fi part-way
            }
            if (!complete) return fail("The file didn't arrive in full. Try sending it again.")
            // Only an Android app goes on to the installer.
            val info = runCatching { context.packageManager.getPackageArchiveInfo(file.path, 0) }.getOrNull()
                ?: return fail("$name isn't an Android app.", 415)
            val label = info.applicationInfo?.let { app ->
                app.sourceDir = file.path
                app.publicSourceDir = file.path
                runCatching { app.loadLabel(context.packageManager).toString() }.getOrNull()
            } ?: info.packageName
            if (!ApkInstaller.install(context, file, ApkInstaller.JOB_PHONE)) return fail("Android's installer didn't take $label.")
            _status.value = Status.Confirming(label)
            return Response.json(JSONObject().put("ok", true).put("app", label).toString())
        } finally {
            file.delete()
        }
    }

    val address: String? get() = server.address

    fun start() {
        // Leftovers from a time VelaShelf was closed mid-upload.
        context.cacheDir.listFiles { f -> f.name.startsWith("from-phone-") && f.name.endsWith(".apk") }?.forEach { it.delete() }
        server.start()
    }

    fun stop() = server.stop()

    private companion object {
        /** Big games run to a couple of gigabytes; more than that won't fit a TV anyway. */
        const val MAX_BYTES = 2L * 1024 * 1024 * 1024

        val PAGE = """
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Install an app on VelaShelf</title>
<style>${LanServer.STYLE}
label.btn input{display:none}
progress{width:100%;height:10px;margin-top:16px;display:none}
#state{margin-top:12px;font-size:15px;min-height:20px}
</style></head><body><div class="wrap">
<h1>Install an app on your TV</h1>
<p>Choose an Android app (an .apk file) on this phone. It goes straight to the TV over your Wi-Fi, and the TV asks before installing it. Only install apps you trust.</p>
<div class="card">
<label class="btn">Choose an App…<input id="f" type="file" accept=".apk,application/vnd.android.package-archive"></label>
<progress id="p" max="100" value="0"></progress>
<div id="state"></div>
</div></div>
<script>
const f=document.getElementById('f'),p=document.getElementById('p'),state=document.getElementById('state');
f.addEventListener('change',()=>{
  const file=f.files[0];f.value='';
  if(!file)return;
  const x=new XMLHttpRequest();
  x.open('POST','/apk?k={{CODE}}&name='+encodeURIComponent(file.name));
  x.setRequestHeader('Content-Type','application/vnd.android.package-archive');
  p.style.display='block';p.value=0;state.className='';state.textContent='Sending '+file.name+'…';
  x.upload.onprogress=e=>{if(e.lengthComputable)p.value=Math.round(e.loaded*100/e.total)};
  x.onload=()=>{
    let j={};try{j=JSON.parse(x.responseText)}catch(_){}
    p.style.display='none';
    if(x.status==200){state.textContent='Sent. Confirm on the TV to install '+(j.app||'it')+' ✓';state.className='ok'}
    else{state.textContent=j.error||'The TV didn\'t take that file.';state.className='bad'}
  };
  x.onerror=()=>{p.style.display='none';state.textContent='Couldn\'t reach the TV. Is the install page still open?';state.className='bad'};
  x.send(file);
});
</script></body></html>
""".trimIndent()
    }
}
