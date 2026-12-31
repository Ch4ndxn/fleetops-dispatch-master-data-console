package com.example.data.remote

import com.example.BuildConfig
import com.squareup.moshi.Moshi
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface SupabaseApi {
    // --- GoTrue Auth ---
    @POST("auth/v1/token?grant_type=password")
    suspend fun signInWithPassword(
        @Header("apikey") apiKey: String,
        @Body request: AuthTokenRequest,
    ): Response<AuthTokenResponse>

    @POST("auth/v1/token?grant_type=refresh_token")
    suspend fun refreshSession(
        @Header("apikey") apiKey: String,
        @Body request: AuthTokenRequest,
    ): Response<AuthTokenResponse>

    @POST("auth/v1/logout")
    suspend fun logout(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
    ): Response<ResponseBody>

    // --- Technician Master ---
    @GET("rest/v1/technicians")
    suspend fun fetchTechnicianByUserId(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Query("user_id") userIdFilter: String,
        @Query("select") select: String = "*",
    ): Response<List<TechnicianProfileDto>>

    @GET("rest/v1/technicians")
    suspend fun fetchActiveTechnicians(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Query("status") isActiveFilter: String = "eq.Active",
        @Query("select") select: String = "technician_id:id,employee_id,full_name:name,city,region:zone,vendor,reporting_manager:assigned_stm,specialization:specialisation",
        @Query("order") order: String = "name.asc",
    ): Response<List<TechnicianProfileDto>>

    // --- Background GPS History (Idempotent merge-duplicates by operation_id) ---
    @POST("rest/v1/technician_gps_history")
    suspend fun pushGpsHistory(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Header("Prefer") prefer: String = "resolution=ignore-duplicates",
        @Body pings: List<GpsLocationPayloadDto>,
    ): Response<ResponseBody>

    // --- Last Known Location (monotonic upsert — never overwrite newer on DB trigger) ---
    @POST("rest/v1/technician_last_location")
    suspend fun upsertLastKnownLocation(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Header("Prefer") prefer: String = "resolution=merge-duplicates",
        @Body location: LastKnownLocationDto,
    ): Response<ResponseBody>

    // --- Device Telemetry & Heartbeat ---
    @POST("rest/v1/technician_device_telemetry")
    suspend fun upsertDeviceTelemetry(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Header("Prefer") prefer: String = "resolution=merge-duplicates",
        @Body telemetry: DeviceTelemetryDto,
    ): Response<ResponseBody>

    // --- Remote Config & OTA Release Metadata ---
    @GET("rest/v1/fleetops_remote_config")
    suspend fun fetchRemoteConfig(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Query("limit") limit: Int = 1,
    ): Response<List<RemoteConfigDto>>

    // --- Generic Idempotent Outbox Sync ---
    @POST("rest/v1/technician_sync_events")
    suspend fun pushSyncEvents(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Header("Prefer") prefer: String = "resolution=ignore-duplicates",
        @Body events: List<GenericSyncPayloadDto>,
    ): Response<ResponseBody>

    // --- Supabase Storage upload (Job Card photos & PDFs) ---
    @PUT("storage/v1/object/{bucket}/{path}")
    suspend fun uploadStorageObject(
        @Header("apikey") apiKey: String,
        @Header("Authorization") bearer: String,
        @Header("x-upsert") upsert: String = "true",
        @Path("bucket") bucket: String,
        @Path("path", encoded = true) path: String,
        @Body body: RequestBody,
    ): Response<ResponseBody>
}

object SupabaseClientProvider {
    // Optional public client settings packaged before APK signing, never downloaded.
    private var deploymentUrl: String? = null
    private var deploymentKey: String? = null
    fun loadDeployment(context: android.content.Context) {
        val config = runCatching {
            context.assets.open("fleet-client.json").bufferedReader().use {
                org.json.JSONObject(it.readText())
            }
        }.getOrNull() ?: return
        val url = config.optString("url")
        val key = config.optString("publishable")
        if (url.startsWith("https://") && url.endsWith(".supabase.co") && key.startsWith("sb_publishable_")) {
            deploymentUrl = url
            deploymentKey = key
        }
    }

    val supabaseUrl: String
        get() = deploymentUrl ?: runCatching {
            val field = BuildConfig::class.java.getField("SUPABASE_URL")
            (field.get(null) as? String).orEmpty().trim().trimEnd('/')
        }.getOrDefault("")

    val supabaseAnonKey: String
        get() = deploymentKey ?: runCatching {
            val field = BuildConfig::class.java.getField("SUPABASE_ANON_KEY")
            (field.get(null) as? String).orEmpty().trim()
        }.getOrDefault("")

    val isConfigured: Boolean
        get() = supabaseUrl.startsWith("https://") &&
            supabaseAnonKey.length > 10 &&
            !supabaseAnonKey.startsWith("MY_")

    @Volatile
    private var cachedApi: SupabaseApi? = null

    fun getApi(): SupabaseApi? {
        if (!isConfigured) return null
        return cachedApi ?: synchronized(this) {
            cachedApi ?: buildApi("$supabaseUrl/").also { cachedApi = it }
        }
    }

    private fun buildApi(baseUrl: String): SupabaseApi {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.NONE else HttpLoggingInterceptor.Level.NONE
        }
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val original = chain.request()
                val request = if (original.header("Authorization")?.startsWith("Bearer sb_publishable_") == true)
                    original.newBuilder().removeHeader("Authorization").build() else original
                chain.proceed(request)
            }
            .addInterceptor(logging)
            .build()
        val moshi = Moshi.Builder().build()
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(SupabaseApi::class.java)
    }
}
