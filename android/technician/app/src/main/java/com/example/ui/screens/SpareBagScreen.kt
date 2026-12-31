package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.unit.dp
import com.example.FleetOpsApp
import com.example.data.remote.SupabaseClientProvider
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

private val stockClient=OkHttpClient.Builder().followRedirects(false).callTimeout(25,TimeUnit.SECONDS).build()
internal suspend fun stockCall(payload:JSONObject)=withContext(Dispatchers.IO) {
    val request=Request.Builder().url(SupabaseClientProvider.supabaseUrl+"/rest/v1/rpc/fleet_carry")
        .header("apikey",SupabaseClientProvider.supabaseAnonKey)
        .post(JSONObject().put("p",payload).toString().toRequestBody("application/json".toMediaType())).build()
    stockClient.newCall(request).execute().use {
        check(it.isSuccessful)
        JSONObject(it.body!!.string())
    }
}
private fun JSONObject.rows(key:String):List<JSONObject> {
    val list=optJSONArray(key) ?: return emptyList()
    return List(list.length()){list.getJSONObject(it)}
}

@Composable
fun SpareBagScreen(employee:String,onOpenRequisitions:()->Unit,onOpenTransfers:()->Unit) {
    key(employee){
        val app=LocalContext.current.applicationContext as FleetOpsApp
        val scope=rememberCoroutineScope()
        val prefs=remember { app.getSharedPreferences("stock_requests",0) }
        var inventory by remember { mutableStateOf(JSONObject()) }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        var filter by remember { mutableStateOf("") }
        var tab by remember { mutableStateOf("City stock") }
        var action by remember { mutableStateOf("Add") }
        var selected by remember { mutableStateOf<JSONObject?>(null) }
        var pending by remember { mutableStateOf(prefs.getString(employee,null)) }
        fun request(body:JSONObject=JSONObject(),quiet:Boolean=false){
            if(busy)return
            busy=true
            scope.launch {
                try{
                    val sending=body.has("request")
                    val device=app.container.sessionStore.stockKey(employee)
                    if(sending){
                        val saved=body.toString()
                        check(prefs.edit().putString(employee,saved).commit())
                        pending=saved
                    }
                    val result=stockCall(body.put("employee",employee).put("device",device))
                    if(sending){
                        prefs.edit().remove(employee).commit()
                        pending=null
                    }
                    if(result.has("error")){
                        message=result.getString("error")
                        if(!sending && !body.has("action"))inventory=JSONObject()
                    }else if(sending){
                        selected=null
                        message=result.getString("message")
                        inventory=JSONObject()
                        val updated=stockCall(JSONObject().put("employee",employee).put("device",device))
                        inventory=updated
                        if(body.optString("action")=="Add"){tab="My bag";filter=""}
                    }else{
                        inventory=result
                        if(!quiet)message=if(result.optBoolean("approved")) "Stock refreshed" else "Browse city inventory"
                    }
                }catch(e:CancellationException){throw e}
                catch(e:Exception){
                    selected=null
                    message=if(pending!=null)"Submission unconfirmed. Reconnect and retry this same entry." else "Refresh failed. Check your connection."
                }finally{busy=false}
            }
        }
        LaunchedEffect(employee){
            while(true){
                if(selected==null)request(quiet=true)
                delay(30000)
            }
        }
        val parts=inventory.rows("parts")
        val jobs=inventory.rows("jobs")
        val visible=parts.filter { (tab=="All" || (if(tab=="My bag") it.optDouble("bag") else it.optDouble("qty"))>0) &&
            (it.optString("name").contains(filter.trim(),true)||it.optString("sku").contains(filter.trim(),true)) }
        Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                Text(inventory.optString("city","Spare Bag"),style=MaterialTheme.typography.titleLarge)
                TextButton(onClick={request()},enabled=!busy){Text("Refresh")}
            }
            Text(employee+" · "+parts.count{it.optDouble("bag")>0}+" different parts carried",style=MaterialTheme.typography.labelMedium)
            if(parts.isNotEmpty()&&!inventory.optBoolean("approved")){
                val ref=inventory.optString("reference","")
                if(ref.isBlank())OutlinedButton(enabled=!busy,onClick={request(JSONObject().put("action","enrol"))}){Text("Request approval for this phone")}
                else Text("Pending dispatch approval · "+ref+" · Refresh after approval",style=MaterialTheme.typography.bodySmall)
            }
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
            pending?.let { raw ->
                val retry=JSONObject(raw)
                Text("Pending: "+retry.optString("ticket")+" · "+retry.optString("sku")+" × "+retry.optString("qty"))
                Button(onClick={request(retry)},enabled=!busy){Text("Retry same entry")}
            }
            OutlinedTextField(filter,{filter=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("Search part or code")})
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                listOf("City stock","My bag","All").forEach{label->
                    FilterChip(tab==label,{tab=label;filter=""},{Text(label)})
                }
            }
            if(tab=="My bag"&&jobs.isEmpty())Text("An assigned open ticket is needed to consume parts.",style=MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
                if(visible.isEmpty()&&!busy)item{Text(if(tab=="My bag") "No matching carried parts. Add parts from City stock." else "No matching stock. Try All or refresh.")}
                items(visible,key={it.getString("sku")}){part->
                    Card(Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp)){
                            Text(part.getString("name"),fontWeight=FontWeight.SemiBold)
                            Text(part.getString("sku"),style=MaterialTheme.typography.bodySmall)
                            val cityQty=part.getDouble("qty")
                            val held=part.getDouble("bag")
                            Text("City: "+(if(cityQty<0)"Check balance" else part.getString("qty"))+"    •    My bag: "+part.getString("bag"))
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                                val ready=!busy&&pending==null&&inventory.optBoolean("approved")
                                if(tab!="My bag") TextButton(onClick={action="Add";selected=part;message=""},enabled=cityQty>0&&ready){Text("Add to bag")}
                                if(held>0 && tab!="City stock"){
                                    TextButton(onClick={action="Consume";selected=part;message=""},enabled=ready&&jobs.isNotEmpty()){Text("Consume")}
                                    TextButton(onClick={action="Return";selected=part;message=""},enabled=ready){Text("Return")}
                                }
                            }
                        }
                    }
                }
                items(inventory.rows("recent")){r->Text(r.getString("line"),style=MaterialTheme.typography.bodySmall)}
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                TextButton(onClick=onOpenRequisitions){Text("Requests")}
                TextButton(onClick=onOpenTransfers){Text("Transfers")}
            }
        }
        selected?.let { part ->
            var ticket by remember { mutableStateOf("") }
            var qty by remember { mutableStateOf("1") }
            val consume=action=="Consume"
            val adding=action=="Add"
            val maximum=part.getString(if(adding)"qty" else "bag").toBigDecimal()
            var warranty by remember { mutableStateOf("") }
            var note by remember { mutableStateOf("") }
            val amount=qty.toBigDecimalOrNull()
            val valid=amount!=null && amount.signum()>0 && amount.scale() in 0..(if(part.optBoolean("fractional"))3 else 0) && amount<=maximum

            AlertDialog(onDismissRequest={if(!busy)selected=null},
                title={Text(action+" · "+part.getString("name"))},
                text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Text(if(adding)"Confirm only parts you are physically carrying." else if(consume)"Select the ticket for this repair." else "Return unused parts to city stock.")
                    Text("City: "+part.getString("qty")+" · My bag: "+part.getString("bag"))
                    if(consume)jobs.forEach{job->
                        val id=job.getString("ticket")
                        FilterChip(ticket==id,{ticket=id},{Text(id+" · "+job.optString("vehicle")+" · "+job.optString("center"))})
                    }
                    OutlinedTextField(qty,{v->if(v.length<=10 && v.all{it.isDigit()||it=='.'})qty=v},label={Text("Quantity")},singleLine=true,isError=!valid)
                    if(consume){
                    Text("Under warranty?")
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        listOf("Yes","No").forEach{v->FilterChip(warranty==v,{warranty=v},{Text(v)})}
                    }
                    }
                    OutlinedTextField(note,{note=it.take(160)},label={Text("Remarks (optional)")})
                    if(message.isNotBlank())Text(message)
                    if(valid&&amount!=null){
                        val city=part.getString("qty").toBigDecimal()
                        val carried=part.getString("bag").toBigDecimal()
                        val nextCity=if(adding)city-amount else if(consume)city else city+amount
                        Text("After: city "+nextCity.toPlainString()+" · bag "+(if(adding)carried+amount else carried-amount).toPlainString())
                    }
                }},
                confirmButton={Button(enabled=!busy&&pending==null&&valid&&(!consume||(ticket.isNotBlank()&&warranty.isNotBlank())),onClick={
                    request(JSONObject().put("request",UUID.randomUUID().toString()).put("ticket",ticket)
                        .put("sku",part.getString("sku")).put("qty",qty).put("version",part.getLong("version"))
                        .put("warranty",warranty).put("note",note).put("action",action))
                }){Text("Confirm")}},
                dismissButton={TextButton(enabled=!busy,onClick={selected=null}){Text("Cancel")}})
        }
    }
}
