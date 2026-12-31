package com.example

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.data.remote.SupabaseClientProvider as Backend
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val ROOT = "https://github.com/Ch4ndxn/fleetops-dispatch-master-data-console/releases/download/"
internal class Release(j: JSONObject) {
    val code = j.getInt("code")
    val version = j.getString("version")
    val minimum = j.getInt("minimum_code")
    val notes = j.optString("notes").take(600)
    val hash = j.getString("sha256")
    val required = BuildConfig.VERSION_CODE < minimum
    val url = ROOT + "technician-v$version/FleetOps-Technician-$version.apk"
    init {
        require(minimum in 1..code && version.matches(Regex("[0-9]+[.][0-9]+[.][0-9]+")))
        require(hash.matches(Regex("[a-f0-9]{64}")))
    }
}

internal class UpdateController(private val context: Context) {
    private val prefs = context.getSharedPreferences("ota_v1", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder().callTimeout(15,TimeUnit.SECONDS).build()
    private fun cached(): Release? = runCatching {
        require(System.currentTimeMillis()-prefs.getLong("at",0) in 0L..86400000L)
        Release(JSONObject(prefs.getString("policy","")!!))
    }.getOrNull()
    var release by mutableStateOf(cached())
    var status by mutableStateOf("Checking for updates…")
    var downloading by mutableStateOf(false)
    var later by mutableIntStateOf(prefs.getInt("later",0))
    var refresh by mutableIntStateOf(0)
    fun defer(code:Int) {
        later=code
        prefs.edit().putInt("later",code).apply()
    }
    private fun api(path:String, body:JSONObject?=null):String {
        check(Backend.isConfigured)
        val b=Request.Builder().url(Backend.supabaseUrl+"/rest/v1/"+path)
            .header("apikey",Backend.supabaseAnonKey)
        if(body!=null) b.post(body.toString().toRequestBody("application/json".toMediaType()))
        return client.newCall(b.build()).execute().use {
            check(it.isSuccessful)
            it.body?.string().orEmpty()
        }
    }
    // Empty policy intentionally pauses OTA. Only a missing table uses GitHub.
    private var reporting=false
    private fun readPolicy():JSONObject? {
        reporting=false
        if (Backend.isConfigured) {
            val request=Request.Builder().url(Backend.supabaseUrl+"/rest/v1/fleet_ota_policy?select=*&limit=1")
                .header("apikey",Backend.supabaseAnonKey).build()
            client.newCall(request).execute().use { response ->
                if(response.isSuccessful) { reporting=true; return JSONArray(response.body!!.string()).optJSONObject(0) }
                check(response.code==404)
            }
        }
        val url=ROOT.removeSuffix("download/")+"latest/download/fleet-ota.json"
        return client.newBuilder().followSslRedirects(false).build()
            .newCall(Request.Builder().url(url).build()).execute().use { response ->
                if(response.code==404) return null
                check(response.isSuccessful)
                JSONObject(response.body!!.string())
            }
    }
    suspend fun checkNow(employee:String?) {
        try {
            val raw=withContext(Dispatchers.IO) { readPolicy() }
            val next=raw?.let { Release(it) }
            prefs.edit().putString("policy",raw?.toString()).putLong("at",System.currentTimeMillis()).apply()
            release=next
            status=if(next!=null && next.code>BuildConfig.VERSION_CODE) "Update available" else "Up to date"
        } catch(e:CancellationException){ throw e }
        catch(e:Exception){ release=cached(); status="Could not check for updates. Retry when online." }
        if(reporting && !employee.isNullOrBlank()) withContext(Dispatchers.IO) {
            val id=prefs.getString("id",null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("id",it).apply() }
            runCatching { api("rpc/fleet_ota_report",JSONObject().put("installation",id)
                .put("employee",employee).put("build_code",BuildConfig.VERSION_CODE)
                .put("build_name",BuildConfig.VERSION_NAME)) }
        }
    }
    suspend fun install(r:Release) {
        if(downloading) return
        downloading=true
        try {
            if(Build.VERSION.SDK_INT>=26 && !context.packageManager.canRequestPackageInstalls()) {
                status="Allow installs from FleetOps, return and tap Update again."
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:"+context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
            status="Downloading and verifying APK…"
            val apk=withContext(Dispatchers.IO) {
                val dir=File(context.cacheDir,"ota").apply { mkdirs() }
                val file=File(dir,"release.apk")
                val digest=MessageDigest.getInstance("SHA-256")
                client.newBuilder().callTimeout(5,TimeUnit.MINUTES).followSslRedirects(false).build()
                    .newCall(Request.Builder().url(r.url).build()).execute().use { response ->
                        check(response.isSuccessful)
                        response.body!!.byteStream().use { input ->
                            file.outputStream().use { out ->
                                val buf=ByteArray(65536)
                                var total=0L
                                while(true) {
                                    ensureActive()
                                    val n=input.read(buf)
                                    if(n<0) break
                                    total+=n
                                    check(total<=250000000)
                                    digest.update(buf,0,n)
                                    out.write(buf,0,n)
                                }
                            }
                        }
                    }
                check(digest.digest().joinToString("") { "%02x".format(it) }==r.hash)
                @Suppress("DEPRECATION")
                val info=context.packageManager.getPackageArchiveInfo(file.path,0)
                @Suppress("DEPRECATION")
                check(info!=null && info.packageName==context.packageName && info.versionCode==r.code && info.versionName==r.version)
                file
            }
            check(release?.hash==r.hash)
            val uri=FileProvider.getUriForFile(context,context.packageName+".fileprovider",apk)
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            status="Confirm installation in Android."
        } catch(e:CancellationException){ throw e }
        catch(e:Exception){ status="Could not download, verify or open this APK. Retry or contact dispatch." }
        finally { downloading=false }
    }
}

@Composable
internal fun UpdateGate(u:UpdateController,employee:String?,active:Boolean,pending:Int,sync:()->Unit,end:()->Unit) {
    val scope=rememberCoroutineScope()
    LaunchedEffect(employee,u.refresh) {
        while(isActive) { u.checkNow(employee); delay(900000L) }
    }
    val r=u.release ?: return
    if(r.code<=BuildConfig.VERSION_CODE || (!r.required && u.later==r.code)) return
    AlertDialog(onDismissRequest={ if(!r.required && !u.downloading) u.defer(r.code) },
        title={ Text(if(r.required) "Update required" else "Update available") },
        text={ Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("FleetOps "+BuildConfig.VERSION_NAME+" → "+r.version)
            Text(r.notes)
            Text(u.status,Modifier.padding(vertical=12.dp))
            if(active) {
                Text("End your shift before installing.")
                OutlinedButton(onClick=end){ Text("End shift") }
            }
            if(pending>0) {
                Text("$pending offline records pending")
                OutlinedButton(onClick=sync){ Text("Sync now") }
            }
            TextButton(onClick={u.refresh++},enabled=!u.downloading){ Text("Check again") }
        }},
        confirmButton={ Button(enabled=!active && !u.downloading,onClick={scope.launch { u.install(r) }}){ Text("Update") } },
        dismissButton={ if(!r.required) TextButton(enabled=!u.downloading,onClick={u.defer(r.code)}){ Text("Later") } })
}

@Composable
internal fun UpdateDetails(u:UpdateController,back:()->Unit) {
    Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("App updates",style=MaterialTheme.typography.headlineSmall)
        Text("Installed • "+BuildConfig.VERSION_NAME+" ("+BuildConfig.VERSION_CODE+")")
        Text(u.status)
        u.release?.let { Text("Latest • "+it.version+"\n"+it.notes) }
        Button(onClick={u.defer(0);u.refresh++}) { Text("Check for updates") }
        Text("While signed in, FleetOps reports your employee ID, app version and a random installation ID to dispatch for update monitoring.")
        TextButton(onClick=back){ Text("Back") }
    }
}
