package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.core.LocalAppLabels
import com.example.core.labelsFor
import com.example.ui.FleetOpsViewModel
import com.example.ui.navigation.FleetOpsRoutes
import com.example.ui.screens.AppUpdatesScreen
import com.example.ui.screens.AttendanceHistoryScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.HelpSupportScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.JobCardScreen
import com.example.ui.screens.JobsScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.MapScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ProfileRoutes
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RequisitionsScreen
import com.example.ui.screens.RoutePlanScreen
import com.example.ui.screens.SpareBagScreen
import com.example.ui.screens.StockTransfersScreen
import com.example.ui.screens.SyncStatusScreen
import com.example.ui.screens.TicketDetailScreen
import com.example.ui.screens.WebConsoleScreen
import com.example.ui.theme.FleetOpsTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FleetOpsTheme {
                FleetOpsRootApp()
            }
        }
    }
}

private data class BottomNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

@Composable
private fun FleetOpsRootApp(vm: FleetOpsViewModel = viewModel()) {
    val context = LocalContext.current
    val session by vm.session.collectAsStateWithLifecycle()
    val authLoading by vm.authLoading.collectAsStateWithLifecycle()
    val authError by vm.authError.collectAsStateWithLifecycle()
    val technicianDirectory by vm.technicianDirectory.collectAsStateWithLifecycle()
    val directoryLoading by vm.directoryLoading.collectAsStateWithLifecycle()
    val language by vm.language.collectAsStateWithLifecycle()
    val isShiftActive by vm.isShiftActive.collectAsStateWithLifecycle()
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val trackingState by vm.trackingState.collectAsStateWithLifecycle()
    val syncState by vm.syncState.collectAsStateWithLifecycle()
    val pendingOfflineCount by vm.pendingOfflineCount.collectAsStateWithLifecycle()
    val centres by vm.centres.collectAsStateWithLifecycle()
    val tickets by vm.tickets.collectAsStateWithLifecycle()
    val latestPing by vm.latestPing.collectAsStateWithLifecycle()
    val recentPings by vm.recentPings.collectAsStateWithLifecycle()
    val activeVisit by vm.activeVisit.collectAsStateWithLifecycle()
    val visits by vm.visits.collectAsStateWithLifecycle()
    val attendanceRecords by vm.attendanceRecords.collectAsStateWithLifecycle()
    val spareItems by vm.spareItems.collectAsStateWithLifecycle()
    val spareTransactions by vm.spareTransactions.collectAsStateWithLifecycle()
    val spareRequisitions by vm.spareRequisitions.collectAsStateWithLifecycle()
    val jobCards by vm.jobCards.collectAsStateWithLifecycle()
    val routeStops by vm.routeStops.collectAsStateWithLifecycle()
    val notifications by vm.notifications.collectAsStateWithLifecycle()
    val unreadNotifications by vm.unreadNotifications.collectAsStateWithLifecycle()
    val syncQueue by vm.syncQueue.collectAsStateWithLifecycle()
    val remoteConfig by vm.remoteConfig.collectAsStateWithLifecycle()
    val selectedJobsTab by vm.selectedJobsTab.collectAsStateWithLifecycle()
    val nearbyRadiusKm by vm.nearbyRadiusKm.collectAsStateWithLifecycle()

    val labels = remember(language) { labelsFor(language) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    CompositionLocalProvider(LocalAppLabels provides labels) {
        val activeSession = session
        if (activeSession == null) {
            LoginScreen(
                isSupabaseConfigured = vm.isSupabaseConfigured,
                technicians = technicianDirectory,
                isDirectoryLoading = directoryLoading,
                telemetry = telemetry,
                language = language,
                isLoading = authLoading,
                errorMessage = authError,
                onLanguageChange = vm::setLanguage,
                onRefreshDirectory = vm::refreshTechnicianDirectory,
                onSignIn = vm::signIn,
                onEnterOfflineMode = vm::enterOfflineFieldMode,
            )
            return@CompositionLocalProvider
        }

        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route

        val tabs = remember(labels) {
            listOf(
                BottomNavTab(FleetOpsRoutes.HOME, labels.home, Icons.Filled.Home, Icons.Outlined.Home, "tab_home"),
                BottomNavTab(FleetOpsRoutes.JOBS, labels.jobs, Icons.Filled.Build, Icons.Outlined.Build, "tab_jobs"),
                BottomNavTab(FleetOpsRoutes.MAP, labels.map, Icons.Filled.Map, Icons.Outlined.Map, "tab_map"),
                BottomNavTab(FleetOpsRoutes.SPARE_BAG, labels.spareBag, Icons.Filled.Inventory2, Icons.Outlined.Inventory2, "tab_spare_bag"),
                BottomNavTab(FleetOpsRoutes.PROFILE, labels.profile, Icons.Filled.Person, Icons.Outlined.Person, "tab_profile"),
            )
        }
        val showChrome = currentRoute in tabs.map { it.route }

        fun navigateTab(route: String) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }

        val todayIso = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        val todayAttendance = attendanceRecords.firstOrNull { it.dateIso == todayIso }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp && showChrome
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (showChrome && !useRail) {
                        NavigationBar {
                            tabs.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTab(tab.route) },
                                    icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1, softWrap = false) },
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail {
                            tabs.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTab(tab.route) },
                                    icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1, softWrap = false) },
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = FleetOpsRoutes.HOME,
                        modifier = Modifier.weight(1f),
                    ) {
                        composable(FleetOpsRoutes.HOME) {
                            HomeScreen(
                                session = activeSession,
                                isShiftActive = isShiftActive,
                                telemetry = telemetry,
                                trackingState = trackingState,
                                syncState = syncState,
                                pendingOfflineCount = pendingOfflineCount,
                                activeVisit = activeVisit,
                                todayAttendance = todayAttendance,
                                tickets = tickets,
                                routeStops = routeStops,
                                spareItems = spareItems,
                                unreadNotifications = unreadNotifications,
                                isDisclosureAccepted = vm.isDisclosureAccepted(),
                                onAcceptDisclosure = vm::acceptLocationDisclosure,
                                onStartShift = { vm.startShift(context) },
                                onEndShift = { vm.endShift(context) },
                                onOpenJobsFiltered = { idx ->
                                    vm.setJobsTab(idx)
                                    navigateTab(FleetOpsRoutes.JOBS)
                                },
                                onOpenNotifications = { navController.navigate(FleetOpsRoutes.NOTIFICATIONS) },
                                onOpenAttendance = { navController.navigate(FleetOpsRoutes.ATTENDANCE) },
                                onOpenRoutePlan = { navController.navigate(FleetOpsRoutes.ROUTE_PLAN) },
                                onOpenSpareBag = { navigateTab(FleetOpsRoutes.SPARE_BAG) },
                                onOpenSyncStatus = { navController.navigate(FleetOpsRoutes.SYNC_STATUS) },
                                onOpenDiagnostics = { navController.navigate(FleetOpsRoutes.DIAGNOSTICS) },
                                onOpenAppUpdates = { navController.navigate(FleetOpsRoutes.APP_UPDATES) },
                            )
                        }

                        composable(FleetOpsRoutes.JOBS) {
                            JobsScreen(
                                tickets = tickets,
                                latestPing = latestPing,
                                selectedTab = selectedJobsTab,
                                allowSelfAssignment = remoteConfig.allowSelfAssignment,
                                onSelectTab = vm::setJobsTab,
                                onOpenTicket = { id -> navController.navigate(FleetOpsRoutes.ticketDetail(id)) },
                                onAcceptNearby = { ticket ->
                                    vm.updateTicketStatus(ticket, "ACCEPTED", "Self-accepted nearby case")
                                },
                                onLoadDemo = vm::loadDemoSandbox,
                            )
                        }

                        composable(
                            route = FleetOpsRoutes.TICKET_DETAIL,
                            arguments = listOf(navArgument("ticketId") { type = NavType.StringType }),
                        ) { entry ->
                            val tid = entry.arguments?.getString("ticketId").orEmpty()
                            val ticket = tickets.firstOrNull { it.ticketId == tid }
                            val logs by vm.observeTicketLogs(tid).collectAsStateWithLifecycle(initialValue = emptyList())
                            TicketDetailScreen(
                                ticket = ticket,
                                logs = logs,
                                onBack = { navController.popBackStack() },
                                onTransition = { t, next, note, dx, rc, rep, sp, rem ->
                                    vm.updateTicketStatus(t, next, note, dx, rc, rep, sp, rem)
                                },
                                onOpenJobCard = { navController.navigate(FleetOpsRoutes.JOB_CARD) },
                                onOpenSpareBag = { navigateTab(FleetOpsRoutes.SPARE_BAG) },
                                onMarkPendingSpare = { t, spareName, dx ->
                                    vm.updateTicketStatus(t, "PENDING_SPARES", "Blocked waiting for spare: $spareName", diagnosis = dx, requiredSpare = spareName)
                                    vm.createRequisition(t.ticketId, t.vehicleRegNo, t.centreName, spareName, "", 1, dx, "Raised from Ticket Detail")
                                },
                            )
                        }

                        composable(FleetOpsRoutes.MAP) {
                            MapScreen(
                                centres = centres,
                                tickets = tickets,
                                routeStops = routeStops,
                                spareItems = spareItems,
                                latestPing = latestPing,
                                radiusKm = nearbyRadiusKm,
                                onRadiusChange = vm::setNearbyRadiusKm,
                                onViewTickets = { navigateTab(FleetOpsRoutes.JOBS) },
                                onOpenWebConsole = { navController.navigate(FleetOpsRoutes.WEB_CONSOLE) },
                            )
                        }

                        composable(FleetOpsRoutes.SPARE_BAG) {
                            SpareBagScreen(
                                items = spareItems,
                                tickets = tickets,
                                onConsumeSpare = vm::consumeSpare,
                                onOpenRequisitions = { navController.navigate(FleetOpsRoutes.REQUISITIONS) },
                                onOpenTransfers = { navController.navigate(FleetOpsRoutes.STOCK_TRANSFERS) },
                                onLoadDemo = vm::loadDemoSandbox,
                            )
                        }

                        composable(FleetOpsRoutes.PROFILE) {
                            ProfileScreen(
                                session = activeSession,
                                language = language,
                                pendingOfflineCount = pendingOfflineCount,
                                unreadNotifications = unreadNotifications,
                                onLanguageChange = vm::setLanguage,
                                onNavigate = { navController.navigate(it) },
                                onLogout = { vm.logout(context) },
                                routes = ProfileRoutes(
                                    notifications = FleetOpsRoutes.NOTIFICATIONS,
                                    attendance = FleetOpsRoutes.ATTENDANCE,
                                    jobCard = FleetOpsRoutes.JOB_CARD,
                                    requisitions = FleetOpsRoutes.REQUISITIONS,
                                    stockTransfers = FleetOpsRoutes.STOCK_TRANSFERS,
                                    routePlan = FleetOpsRoutes.ROUTE_PLAN,
                                    webConsole = FleetOpsRoutes.WEB_CONSOLE,
                                    diagnostics = FleetOpsRoutes.DIAGNOSTICS,
                                    syncStatus = FleetOpsRoutes.SYNC_STATUS,
                                    appUpdates = FleetOpsRoutes.APP_UPDATES,
                                    helpSupport = FleetOpsRoutes.HELP_SUPPORT,
                                ),
                            )
                        }

                        composable(FleetOpsRoutes.NOTIFICATIONS) {
                            NotificationsScreen(
                                notifications = notifications,
                                onBack = { navController.popBackStack() },
                                onMarkRead = vm::markNotificationRead,
                                onMarkAllRead = vm::markAllNotificationsRead,
                            )
                        }

                        composable(FleetOpsRoutes.ATTENDANCE) {
                            AttendanceHistoryScreen(
                                attendanceRecords = attendanceRecords,
                                visits = visits,
                                onBack = { navController.popBackStack() },
                                onRequestCorrection = vm::requestAttendanceCorrection,
                            )
                        }

                        composable(FleetOpsRoutes.JOB_CARD) {
                            JobCardScreen(
                                session = activeSession,
                                tickets = tickets,
                                drafts = jobCards,
                                onBack = { navController.popBackStack() },
                                onSaveDraft = vm::saveJobCard,
                            )
                        }

                        composable(FleetOpsRoutes.REQUISITIONS) {
                            RequisitionsScreen(
                                requisitions = spareRequisitions,
                                onBack = { navController.popBackStack() },
                                onCreate = { tid, veh, ctr, name, sku, qty, dx, rem ->
                                    vm.createRequisition(tid, veh, ctr, name, sku, qty, dx, rem)
                                },
                            )
                        }

                        composable(FleetOpsRoutes.STOCK_TRANSFERS) {
                            StockTransfersScreen(
                                items = spareItems,
                                transactions = spareTransactions,
                                onBack = { navController.popBackStack() },
                                onSubmitAction = vm::submitStockAction,
                            )
                        }

                        composable(FleetOpsRoutes.ROUTE_PLAN) {
                            RoutePlanScreen(
                                stops = routeStops,
                                onBack = { navController.popBackStack() },
                                onToggleStop = vm::toggleRouteStopCompleted,
                            )
                        }

                        composable(FleetOpsRoutes.DIAGNOSTICS) {
                            DiagnosticsScreen(
                                deviceId = vm.deviceId,
                                isSupabaseConfigured = vm.isSupabaseConfigured,
                                telemetry = telemetry,
                                trackingState = trackingState,
                                latestPing = latestPing,
                                pendingOfflineCount = pendingOfflineCount,
                                remoteConfig = remoteConfig,
                                lastSyncMs = syncState.lastSyncMs,
                                onBack = { navController.popBackStack() },
                                onRefresh = vm::refreshTelemetry,
                                onLoadDemo = vm::loadDemoSandbox,
                                onClearDemo = vm::clearDemoSandbox,
                            )
                        }

                        composable(FleetOpsRoutes.SYNC_STATUS) {
                            SyncStatusScreen(
                                syncState = syncState,
                                pendingQueue = syncQueue,
                                recentPings = recentPings,
                                onBack = { navController.popBackStack() },
                                onSyncNow = vm::syncNow,
                            )
                        }

                        composable(FleetOpsRoutes.APP_UPDATES) {
                            AppUpdatesScreen(
                                remoteConfig = remoteConfig,
                                pendingOfflineCount = pendingOfflineCount,
                                onBack = { navController.popBackStack() },
                                onCheckUpdates = vm::syncNow,
                                onOpenWebConsole = { navController.navigate(FleetOpsRoutes.WEB_CONSOLE) },
                            )
                        }

                        composable(FleetOpsRoutes.HELP_SUPPORT) {
                            HelpSupportScreen(onBack = { navController.popBackStack() })
                        }

                        composable(FleetOpsRoutes.WEB_CONSOLE) {
                            WebConsoleScreen(
                                url = vm.webAppUrl,
                                session = activeSession,
                                telemetry = telemetry,
                                latestPing = latestPing,
                                deviceId = vm.deviceId,
                                isShiftActive = isShiftActive,
                                onRequestSync = vm::syncNow,
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }
}
