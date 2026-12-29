package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.*
import com.example.data.remote.SupabaseClientProvider
import com.example.data.security.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Read the same PostgREST tables as the dispatch console. No anonymous writes. */
internal class DispatchSync(private val db: AppDatabase, private val sessions: SecureSessionStore) {
    private val client = OkHttpClient.Builder().followRedirects(false).build()
    private val mutex = Mutex()

    private fun rows(table: String, columns: String, filters: Map<String,String>): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        while (true) {
            val url = SupabaseClientProvider.supabaseUrl.toHttpUrl().newBuilder()
                .addPathSegments("rest/v1/$table")
                .addQueryParameter("select", columns).addQueryParameter("order","id.asc")
                .addQueryParameter("limit","500").addQueryParameter("offset",result.size.toString())
            filters.forEach { (k,v) -> url.addQueryParameter(k,v) }
            val request = Request.Builder().url(url.build())
                .header("apikey",SupabaseClientProvider.supabaseAnonKey).build()
            val page = client.newCall(request).execute().use {
                check(it.isSuccessful) { "$table refresh failed (HTTP ${it.code})" }
                JSONArray(it.body!!.string())
            }
            for (i in 0 until page.length()) result.add(page.getJSONObject(i))
            if (page.length() < 500) return result
        }
    }
    private fun JSONObject.field(key:String) = if (isNull(key)) "" else getString(key).trim()
    private fun time(value:String):Long {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        val normalized = value.replace(Regex("[.][0-9]+"),"").replace("Z","+0000")
            .replace(Regex("([+-][0-9]{2}):([0-9]{2})$"), "$1$2")
        return runCatching { fmt.parse(normalized)!!.time }.getOrDefault(0L)
    }

    suspend fun clear() = mutex.withLock { db.ticketDao().clearRemote() }

    suspend fun sync(session: TechnicianSession) = mutex.withLock {
        check(!session.isOfflineSandbox && session.userId.matches(Regex("[a-zA-Z0-9_-]+")))
        val centers = rows("centers","id,name,city,latitude,longitude",mapOf("active" to "eq.true"))
            .associateBy { it.field("name").lowercase() }
        val data = rows("tickets",
            "ticket_id,vehicle_number,vendor,location,center_name,issue,category,status,priority,affected_spare,assigned_technician_id,created_at,updated_at",
            mapOf("status" to "not.in.(Closed,Resolved)",
                "or" to "(assigned_technician_id.eq.${session.userId},assigned_technician_id.is.null)"))
        val tickets = data.mapNotNull { item ->
            val center = centers[item.field("center_name").lowercase()]
            val unassigned = item.isNull("assigned_technician_id")
            val siteCity = center?.field("city").orEmpty().ifBlank { item.field("location") }
            val local = siteCity.equals(session.city, true) ||
                (siteCity.equals("Delhi NCR", true) && session.city.lowercase() in setOf("delhi","faridabad","noida","gurugram","ghaziabad"))
            if (unassigned && (session.city.isBlank() || !local)) return@mapNotNull null
            val created = time(item.field("created_at"))
            val status = when (item.field("status").lowercase()) {
                "closed","resolved" -> return@mapNotNull null
                "in progress","in progess" -> "IN_PROGRESS"
                "pending spares" -> "PENDING_SPARES"
                "paused" -> "PAUSED"
                else -> "ASSIGNED"
            }
            TicketEntity(ticketId=item.field("ticket_id"),vehicleRegNo=item.field("vehicle_number"),
                oem=item.field("vendor"),vehicleModel="",centreId=center?.field("id").orEmpty(),
                centreName=item.field("center_name"),centreAddress=item.field("location"),
                centreLat=center?.getDouble("latitude") ?: 0.0,centreLng=center?.getDouble("longitude") ?: 0.0,
                issueDescription=item.field("issue"),issueCategory=item.field("category"),
                priority=item.field("priority").uppercase(),createdAtMs=created,slaDeadlineMs=0L,
                requiredSpare=item.field("affected_spare"),assignedTechId=if(unassigned) "" else session.employeeId,
                assignedTechName=if(unassigned) "Unassigned" else session.fullName,
                status=if(unassigned && status != "PAUSED") "OPEN" else status,selfAssignable=unassigned,updatedAtMs=time(item.field("updated_at")))
        }
        val needed = tickets.map { it.centreId }.toSet()
        val sites = centers.values.filter { it.field("id") in needed || it.field("city").equals(session.city,true) }.map {
            CentreEntity(it.field("id"),it.field("name"),it.field("id"),it.field("city"),"","",
                it.getDouble("latitude"),it.getDouble("longitude"),pocName="",pocPhone="")
        }
        check(sessions.loadSession()?.userId == session.userId)
        db.withTransaction {
            db.ticketDao().clearRemote()
            db.centreDao().clearRemote()
            db.ticketDao().upsertAll(tickets)
            db.centreDao().upsertAll(sites)
        }
    }
}
