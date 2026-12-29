package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.GeoMath
import com.example.data.local.GpsPingEntity
import com.example.data.local.TicketEntity
import com.example.data.repository.SyncStatusState
import com.example.ui.components.openExternalUrl
import com.example.ui.components.openMapsNavigation
import org.json.JSONArray
import org.json.JSONObject

private data class Site(val key:String, val jobs:List<TicketEntity>, val meters:Double?) {
    val first = jobs.first()
    val name = first.centreName.ifBlank { "Unnamed DC" }
    val mine = jobs.count { it.assignedTechId.isNotBlank() }
    val mapped = first.centreId.isNotBlank() && first.centreLat in -90.0..90.0 &&
        first.centreLng in -180.0..180.0 && (first.centreLat != 0.0 || first.centreLng != 0.0)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    tickets: List<TicketEntity>, latestPing: GpsPingEntity?, radiusKm:Int,
    onRadiusChange:(Int)->Unit, syncState:SyncStatusState, onRefresh:()->Unit,
    onOpenTicket:(String)->Unit, onOpenWebConsole:()->Unit
) {
    val context = LocalContext.current
    var radius by remember { mutableStateOf(false) }
    var focus by remember { mutableStateOf<String?>(null) }
    var reset by remember { mutableIntStateOf(0) }
    val sites = remember(tickets,latestPing) {
        tickets.filter { !it.isDemo && it.status.uppercase() !in setOf("RESOLVED","CLOSED","CANCELLED","COMPLETED") }
            .groupBy { it.centreId.ifBlank { "missing:" + it.centreName.trim().lowercase() } }
            .map { (key,jobs) ->
                val t = jobs.first()
                val meters = latestPing?.takeIf { t.centreId.isNotBlank() }?.let {
                    GeoMath.distanceMeters(it.latitude,it.longitude,t.centreLat,t.centreLng)
                }
                Site(key,jobs,meters)
            }.sortedWith(compareByDescending<Site>{ it.mapped }.thenBy { it.meters ?: Double.MAX_VALUE }
                .thenByDescending { it.jobs.size }.thenBy { it.name })
    }
    val shown = sites.filter { !radius || latestPing == null || !it.mapped || (it.meters ?: Double.MAX_VALUE) <= radiusKm*1000 }
    val pins = shown.filter { it.mapped }
    val missing = shown.size-pins.size
    Column(Modifier.fillMaxSize().padding(horizontal=12.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Active ticket DCs",style=MaterialTheme.typography.titleMedium)
                Text("${shown.size} DCs · ${shown.sumOf { it.jobs.size }} tickets · ${pins.size} mapped",
                    style=MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick=onRefresh,enabled=syncState.status!="SYNCING") {
                Text(if(syncState.status=="SYNCING") "Refreshing…" else "Refresh")
            }
        }
        if(syncState.status=="ERROR") Text("Refresh failed. Check your connection and retry.",color=MaterialTheme.colorScheme.error)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            FilterChip(selected=!radius || latestPing==null,onClick={ radius=false; reset++ },label={Text("All DCs")})
            listOf(5,10,25,50).forEach { km ->
                FilterChip(selected=radius && latestPing!=null && radiusKm==km,
                    enabled=latestPing!=null, onClick={onRadiusChange(km);radius=true;reset++},
                    label={Text("$km km")},modifier=Modifier.testTag("map_radius_$km"))
            }
        }
        if(pins.isNotEmpty()) {
            StreetMap(pins,latestPing,reset,Modifier.fillMaxWidth().weight(1.2f)) { focus=it }
        } else {
            Text(when {
                syncState.status=="SYNCING" -> "Loading dispatch tickets…"
                missing>0 -> "No mapped DCs in this view. See tickets below."
                radius && latestPing!=null -> "No DCs in range. Select All DCs."
                else -> "No active tickets assigned to you or available in your city."
            },Modifier.padding(vertical=10.dp))
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("● Assigned to me",color=Color(0xff477ec9),style=MaterialTheme.typography.labelMedium)
                Text("● Unassigned",color=Color(0xffc45a23),style=MaterialTheme.typography.labelMedium)
            }
            TextButton(onClick={reset++}) { Text("Fit pins") }
            TextButton(onClick=onOpenWebConsole) { Text("Console") }
        }
        if(latestPing==null) Text("Start your shift for GPS distances.",style=MaterialTheme.typography.bodySmall)
        if(missing>0) Text("$missing DCs without coordinates listed below",style=MaterialTheme.typography.bodySmall)
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(shown,key={it.key}) { site ->
                Row(Modifier.fillMaxWidth().clickable { focus=site.key }.padding(vertical=12.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(site.name,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodyMedium)
                        Text(listOfNotNull("${site.jobs.size} active", "${site.mine} mine",
                            if(!site.mapped) "Coordinates missing" else site.meters?.let {GeoMath.formatDistance(it)}
                        ).joinToString(" · "),style=MaterialTheme.typography.bodySmall)
                    }
                    Text("View ›",color=MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider()
            }
        }
    }
    sites.firstOrNull { it.key==focus }?.let { site ->
        ModalBottomSheet(onDismissRequest={focus=null}) {
            Column(Modifier.fillMaxWidth().padding(horizontal=20.dp).navigationBarsPadding()) {
                Text(site.name,style=MaterialTheme.typography.titleLarge)
                Text("${site.jobs.size} active tickets · ${site.mine} assigned to you")
                if(site.mapped) Button(onClick={
                    openMapsNavigation(context,site.first.centreLat,site.first.centreLng,site.name)
                }) {Text("Navigate to DC")}
                else Text("Coordinates missing in the center master.",color=MaterialTheme.colorScheme.error)
                LazyColumn(Modifier.heightIn(max=360.dp)) {
                    items(site.jobs,key={it.ticketId}) { job ->
                        Column(Modifier.fillMaxWidth().clickable { focus=null; onOpenTicket(job.ticketId) }.padding(vertical=14.dp)) {
                            Text("${job.ticketId} · ${job.vehicleRegNo}",fontWeight=FontWeight.Bold)
                            Text(job.issueDescription,style=MaterialTheme.typography.bodyMedium)
                            Text(job.status.replace('_',' ')+" · "+job.priority,style=MaterialTheme.typography.labelMedium)
                        }
                        HorizontalDivider()
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private const val MAP_URL="https://appassets.androidplatform.net/dc/index.html"

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun StreetMap(sites:List<Site>,gps:GpsPingEntity?,reset:Int,modifier:Modifier,select:(String)->Unit) {
    val currentSites by rememberUpdatedState(sites)
    val onSelect by rememberUpdatedState(select)
    var loaded by remember { mutableStateOf(false) }
    var mapView by remember { mutableStateOf<WebView?>(null) }
    AndroidView(modifier=modifier, factory={ context ->
        WebView(context).apply {
            settings.javaScriptEnabled=true
            settings.allowFileAccess=false
            settings.allowContentAccess=false
            settings.userAgentString += " FleetOpsTechnician/1.0.1 (github.com/Ch4ndxn/fleetops-dispatch-master-data-console)"
            webViewClient=object:WebViewClient() {
                override fun shouldInterceptRequest(view:WebView,req:WebResourceRequest):WebResourceResponse? {
                    val uri=req.url
                    if(uri.scheme=="https" && uri.host=="tile.openstreetmap.org") return null
                    val file=uri.lastPathSegment.orEmpty()
                    if(uri.host=="appassets.androidplatform.net" && file in setOf("index.html","dc.js","leaflet.js","leaflet.css")) {
                        val type=when(file.substringAfterLast('.')) {
                            "html" -> "text/html"
                            "css" -> "text/css"
                            else -> "application/javascript"
                        }
                        return WebResourceResponse(type,"UTF-8",context.assets.open("dc/$file"))
                    }
                    return WebResourceResponse("text/plain","UTF-8",null)
                }
                override fun shouldOverrideUrlLoading(view:WebView,req:WebResourceRequest):Boolean {
                    val uri=req.url
                    if(uri.scheme=="fleetops" && uri.host=="dc")
                        uri.lastPathSegment?.toIntOrNull()?.let { currentSites.getOrNull(it)?.let { site -> onSelect(site.key) } }
                    if(uri.toString()=="https://www.openstreetmap.org/copyright") openExternalUrl(context,uri.toString())
                    return true
                }
                override fun onPageFinished(view:WebView,url:String) { if(url==MAP_URL) loaded=true }
            }
            mapView=this
            loadUrl(MAP_URL)
        }
    },onReset=null,onRelease={ it.stopLoading();it.destroy() })
    LaunchedEffect(loaded,sites,gps,reset) {
        if(loaded) {
            val arr=JSONArray()
            sites.forEachIndexed { i,s ->
                arr.put(JSONObject().put("name",s.name).put("index",i).put("mine",s.mine>0)
                    .put("lat",s.first.centreLat).put("lng",s.first.centreLng).put("count",s.jobs.size))
            }
            val payload=JSONObject().put("sites",arr)
            if(gps!=null) payload.put("gps",JSONArray().put(gps.latitude).put(gps.longitude))
            mapView?.evaluateJavascript("window.renderDCs($payload)",null)
        }
    }
    LaunchedEffect(reset,loaded) { if(loaded) mapView?.evaluateJavascript("window.fitDCs()",null) }
}
