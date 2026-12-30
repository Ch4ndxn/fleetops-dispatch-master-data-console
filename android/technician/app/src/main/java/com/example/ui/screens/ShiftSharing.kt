package com.example.ui.screens


import com.example.service.LiveShift

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.core.DeviceTelemetrySnapshot

import com.example.data.security.TechnicianSession
import com.example.service.TrackingServiceState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun displayTime(ms:Long) = SimpleDateFormat("dd MMM yyyy HH:mm:ss Z",Locale.ENGLISH).format(Date(ms))

@Composable
internal fun ShiftSharing(session: TechnicianSession, phone:DeviceTelemetrySnapshot, gps:TrackingServiceState, onEndShift: () -> Unit) {
    val context=LocalContext.current
    val live by LiveShift.display.collectAsState()
    val store=(context.applicationContext as com.example.FleetOpsApp).container.sessionStore
    ElevatedCard(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Shift history · 7 days",style=MaterialTheme.typography.titleMedium)
            Text(when {
                session.isOfflineSandbox -> "Offline demo · no sharing"
                live.viewer.isEmpty() -> "Sync inactive · end this shift and start again to reconnect."
                else -> live.message
            })
            if(phone.gpsEnabled && gps.fixTimeMs>0L) Text("Last GPS fix · "+displayTime(gps.fixTimeMs))
            if (!session.isOfflineSandbox && store.historyEnabled(session.employeeId)) {
                TextButton(onClick={
                    store.rememberHistory(session.employeeId,false)
                    LiveShift.stop()
                    onEndShift()
                }) { Text("Withdraw consent and end shift") }
            }
        }
    }
}
