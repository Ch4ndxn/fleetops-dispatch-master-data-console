package com.example.data.local

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/** Remove only records explicitly flagged by the old local preview, before Room serves queries. */
internal object LegacyPreviewCleanup : RoomDatabase.Callback() {
    override fun onOpen(db: SupportSQLiteDatabase) {
        db.beginTransaction()
        try {
            for (table in listOf(
                "centres", "tickets", "spare_bag_items", "spare_transactions",
                "spare_requisitions", "job_cards", "route_stops", "centre_visits",
                "attendance_records", "notifications"
            )) {
                db.execSQL("DELETE FROM $table WHERE isDemo = 1")
            }
            db.execSQL("DELETE FROM gps_pings WHERE technicianId GLOB 'FO-DEMO-[0-9]*' OR technicianId GLOB 'DEMO:FO-DEMO-[0-9]*'")
            db.execSQL("DELETE FROM ticket_status_logs WHERE technicianId GLOB 'DEMO:*' OR technicianId GLOB 'FO-DEMO-[0-9]*'")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
