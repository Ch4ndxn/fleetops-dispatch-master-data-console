package com.example.ui.navigation

object FleetOpsRoutes {
    const val HOME = "home"
    const val JOBS = "jobs"
    const val MAP = "map"
    const val SPARE_BAG = "spare_bag"
    const val PROFILE = "profile"

    const val TICKET_DETAIL = "ticket_detail/{ticketId}"
    fun ticketDetail(ticketId: String): String = "ticket_detail/${android.net.Uri.encode(ticketId)}"

    const val NOTIFICATIONS = "notifications"
    const val ATTENDANCE = "attendance"
    const val JOB_CARD = "job_card"
    const val REQUISITIONS = "requisitions"
    const val STOCK_TRANSFERS = "stock_transfers"
    const val ROUTE_PLAN = "route_plan"
    const val APP_UPDATES = "app_updates"
    const val DIAGNOSTICS = "diagnostics"
    const val SYNC_STATUS = "sync_status"
    const val HELP_SUPPORT = "help_support"
    const val WEB_CONSOLE = "web_console"
}
