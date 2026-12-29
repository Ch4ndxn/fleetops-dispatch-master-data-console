package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        GpsPingEntity::class,
        CentreEntity::class,
        TicketEntity::class,
        TicketStatusLogEntity::class,
        CentreVisitEntity::class,
        AttendanceRecordEntity::class,
        SpareBagItemEntity::class,
        SpareTransactionEntity::class,
        SpareRequisitionEntity::class,
        JobCardDraftEntity::class,
        RouteStopEntity::class,
        NotificationEntity::class,
        SyncQueueEntity::class,
        RemoteConfigEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun gpsDao(): GpsDao
    abstract fun centreDao(): CentreDao
    abstract fun ticketDao(): TicketDao
    abstract fun attendanceVisitDao(): AttendanceVisitDao
    abstract fun spareBagDao(): SpareBagDao
    abstract fun jobCardDao(): JobCardDao
    abstract fun routeDao(): RouteDao
    abstract fun notificationDao(): NotificationDao
    abstract fun syncQueueDao(): SyncQueueDao
    abstract fun remoteConfigDao(): RemoteConfigDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "fleetops_technician_db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
