package com.example.service

import android.content.Context
import com.example.FleetOpsApp
import com.example.core.DeviceTelemetryCollector
import com.example.data.remote.SupabaseClientProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Keep encrypted credentials only for the shift the technician started. */
object LiveShift {
    data class Display(val viewer:String="",val message:String="")
    private data class Keys(val employee:String,val start:Long,val viewer:String,val write:String)
    private val scope = CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val state=MutableStateFlow(Display())
    val display=state.asStateFlow()
    private var active:Keys?=null
    private var worker:Job?=null
    private val http=OkHttpClient.Builder().followRedirects(false).callTimeout(12,TimeUnit.SECONDS).build()
    private fun secret()=UUID.randomUUID().toString().replace("-","")
    private var sessionStore:com.example.data.security.SecureSessionStore?=null
    @Volatile private var updates:Channel<Unit>?=null
    fun onFix() { updates?.trySend(Unit) }

    @Synchronized fun authorize(context:Context) {
        val store=(context.applicationContext as FleetOpsApp).container.sessionStore
        val user=store.loadSession() ?: return
        val start=store.getShiftStartedAtMs() ?: return
        if (!store.isShiftActive() || user.isOfflineSandbox || !SupabaseClientProvider.isConfigured || active!=null) return
        sessionStore=store
        store.saveSharing(JSONObject().put("employee",user.employeeId).put("start",start)
            .put("monitorV2",true).put("viewer",secret()).put("writer",secret()).toString())
    }

    @Synchronized fun start(context:Context) {
        if(active!=null) return
        val app=context.applicationContext as FleetOpsApp
        val store=app.container.sessionStore
        val user=store.loadSession() ?: return
        val start=store.getShiftStartedAtMs() ?: return
        if(!store.isShiftActive() || user.isOfflineSandbox || !SupabaseClientProvider.isConfigured ||
            !GpsTrackingService.state.value.isRunning) return
        val saved=store.loadSharing() ?: return
        val keys=runCatching {
            val data=JSONObject(saved)
            if (!data.optBoolean("monitorV2")) return
            Keys(data.getString("employee"),data.getLong("start"),data.getString("viewer"),data.getString("writer"))
        }.getOrNull() ?: return
        if(keys.employee!=user.employeeId || keys.start!=start) return
        sessionStore=store
        val wake=Channel<Unit>(Channel.CONFLATED)
        updates=wake
        active=keys
        state.value=Display(keys.viewer,"Connecting…")
        worker=scope.launch {
            var legacy=false
            val collector=DeviceTelemetryCollector(app)
            try {
                while(isActive && store.isShiftActive() && store.getShiftStartedAtMs()==keys.start &&
                    store.loadSession()?.employeeId==keys.employee && GpsTrackingService.state.value.isRunning) {
                    val message=runCatching {
                        val phone=collector.capture()
                        val fix=GpsTrackingService.state.value
                        val body=JSONObject().put("p_charging",phone.isCharging)
                        if(phone.batteryPercent in 0..100) body.put("p_battery",phone.batteryPercent)
                        val fresh=phone.gpsEnabled && (phone.hasFineLocation || phone.hasCoarseLocation) &&
                            fix.fixTimeMs>=keys.start && phone.capturedAtMs-fix.fixTimeMs in 0L..300000L &&
                            fix.lastLatitude!=null && fix.lastLongitude!=null
                        if(fresh) body.put("p_lat",fix.lastLatitude).put("p_lng",fix.lastLongitude)
                            .put("p_fix_ms",fix.fixTimeMs).put("p_accuracy",fix.lastAccuracyMeters)
                        val health=JSONObject()
                            .put("gps",phone.gpsEnabled).put("permission",phone.locationPermissionSummary)
                            .put("network",phone.networkType).put("saver",phone.isBatterySaver)
                            .put("model",phone.deviceModel).put("android",phone.androidVersion)
                            .put("app",phone.appVersion).put("background",phone.hasBackgroundLocation)
                        if(fresh) health.put("speed",fix.speedKmh)
                        body.put("p_start",keys.start).put("p_health",health)
                        ensureActive()
                        check(store.isShiftActive() && store.getShiftStartedAtMs()==keys.start)
                        if(!legacy) legacy = !send(keys,body)
                        if(legacy) {
                            body.remove("p_health")
                            body.remove("p_start")
                            check(send(keys,body))
                        }
                        if(legacy) "Code-only sharing · send your code to dispatch"
                        else if(fresh) "Sharing shift GPS and device health" else "Sharing battery · waiting for GPS"
                    }.getOrElse { "Update failed · retrying automatically" }
                    synchronized(this@LiveShift) { if(active===keys) state.value=Display(keys.viewer,message) }
                    withTimeoutOrNull(15_000L) { wake.receive() }
                }
            } finally {
                synchronized(this@LiveShift) { if(active===keys) stop() }
            }
        }
    }

    @Synchronized fun stop() {
        sessionStore?.saveSharing(null)
        sessionStore=null
        updates=null
        val keys=active ?: return
        active=null
        worker?.cancel()
        worker=null
        state.value=Display()
        scope.launch {
            repeat(3) {
                if(runCatching { send(keys,JSONObject().put("p_end",true)) }.isSuccess) return@launch
                delay(3000)
            }
        }
    }

    private fun send(keys:Keys,body:JSONObject): Boolean {
        body.put("p_view",keys.viewer).put("p_write",keys.write).put("p_employee",keys.employee)
        val rpc=if(!body.has("p_start")) "fleet_share_write" else "fleet_monitor_write"
        val request=Request.Builder()
            .url(SupabaseClientProvider.supabaseUrl+"/rest/v1/rpc/$rpc")
            .header("apikey",SupabaseClientProvider.supabaseAnonKey)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(request).execute().use {
            val response=it.body?.string().orEmpty()
            if(rpc=="fleet_monitor_write" && it.code==404 &&
                runCatching { JSONObject(response).optString("code") }.getOrNull()=="PGRST202") return false
            check(it.isSuccessful && response.trim()=="true")
            return true
        }
    }
}
