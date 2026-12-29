package com.example.service

import android.content.Context
import com.example.FleetOpsApp
import com.example.core.DeviceTelemetryCollector
import com.example.data.remote.SupabaseClientProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/** In-memory consent. A process restart always requires a new explicit opt-in. */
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
    @Synchronized fun start(context:Context) {
        if(active!=null) return
        val app=context.applicationContext as FleetOpsApp
        val store=app.container.sessionStore
        val user=store.loadSession() ?: return
        val start=store.getShiftStartedAtMs() ?: return
        if(!store.isShiftActive() || user.isOfflineSandbox || !SupabaseClientProvider.isConfigured ||
            !GpsTrackingService.state.value.isRunning) return
        val keys=Keys(user.employeeId,start,secret(),secret())
        active=keys
        state.value=Display(keys.viewer,"Connecting…")
        worker=scope.launch {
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
                        ensureActive()
                        check(store.isShiftActive() && store.getShiftStartedAtMs()==keys.start)
                        send(keys,body)
                        if(fresh) "Sharing phone battery and GPS" else "Sharing battery · waiting for GPS"
                    }.getOrElse { "Update failed · retrying in 30 seconds" }
                    synchronized(this@LiveShift) { if(active===keys) state.value=Display(keys.viewer,message) }
                    delay(30000)
                }
            } finally {
                synchronized(this@LiveShift) { if(active===keys) stop() }
            }
        }
    }

    @Synchronized fun stop() {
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

    private fun send(keys:Keys,body:JSONObject) {
        body.put("p_view",keys.viewer).put("p_write",keys.write).put("p_employee",keys.employee)
        val request=Request.Builder()
            .url(SupabaseClientProvider.supabaseUrl+"/rest/v1/rpc/fleet_share_write")
            .header("apikey",SupabaseClientProvider.supabaseAnonKey)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(request).execute().use { check(it.isSuccessful && it.body?.string()?.trim()=="true") }
    }
}
