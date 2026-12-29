package com.example.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.BuildConfig
import com.example.core.DeviceTelemetrySnapshot
import com.example.data.local.GpsPingEntity
import com.example.data.security.TechnicianSession
import com.example.ui.components.FleetOpsSubTopBar
import com.example.ui.components.openExternalUrl
import org.json.JSONObject

private val ALLOWED_WEBVIEW_HOSTS = setOf(
    "fleetops-dispatch-master-data-console.onrender.com",
)

/**
 * Restricted read-only native-to-WebView bridge exposed only to trusted FleetOps hosts.
 * Never exposes refresh tokens, secrets, or arbitrary file/command access.
 */
class FleetOpsNativeBridge(
    private val sessionProvider: () -> TechnicianSession?,
    private val telemetryProvider: () -> DeviceTelemetrySnapshot,
    private val latestPingProvider: () -> GpsPingEntity?,
    private val deviceIdProvider: () -> String,
    private val isShiftActiveProvider: () -> Boolean,
    private val onRequestSync: () -> Unit,
) {
    @JavascriptInterface
    fun getDeviceContext(): String {
        val sess = sessionProvider()
        val tel = telemetryProvider()
        val ping = latestPingProvider()
        return JSONObject().apply {
            put("appVersion", BuildConfig.VERSION_NAME)
            put("versionCode", BuildConfig.VERSION_CODE)
            put("deviceId", deviceIdProvider())
            put("employeeId", sess?.employeeId.orEmpty())
            put("shiftActive", isShiftActiveProvider())
            put("batteryPercent", tel.batteryPercent)
            put("isCharging", tel.isCharging)
            put("isBatterySaver", tel.isBatterySaver)
            put("networkType", tel.networkType)
            put("gpsEnabled", tel.gpsEnabled)
            if (ping != null) {
                put("lastLat", ping.latitude)
                put("lastLng", ping.longitude)
                put("lastAccuracyM", ping.accuracyMeters)
                put("lastGpsTimestampMs", ping.deviceTimestampMs)
            }
        }.toString()
    }

    @JavascriptInterface
    fun triggerNativeSync() {
        onRequestSync()
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebConsoleScreen(
    url: String,
    session: TechnicianSession?,
    telemetry: DeviceTelemetrySnapshot,
    latestPing: GpsPingEntity?,
    deviceId: String,
    isShiftActive: Boolean,
    onRequestSync: () -> Unit,
    onBack: () -> Unit,
) {
    var progress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Scaffold(
        topBar = {
            FleetOpsSubTopBar(
                title = "FleetOps Web Console",
                subtitle = Uri.parse(url).host,
                onBack = onBack,
                trailing = {
                    IconButton(onClick = { webViewRef?.reload() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reload")
                    }
                }
            )
        }
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            if (progress in 1..99) {
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewRef = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.javaScriptCanOpenWindowsAutomatically = false

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val target = request?.url ?: return false
                                return if (target.scheme == "https" && target.host in ALLOWED_WEBVIEW_HOSTS) {
                                    false
                                } else {
                                    openExternalUrl(ctx, target.toString())
                                    true
                                }
                            }
                        }
                        loadUrl(url)
                    }
                }
            )
        }
    }
}
