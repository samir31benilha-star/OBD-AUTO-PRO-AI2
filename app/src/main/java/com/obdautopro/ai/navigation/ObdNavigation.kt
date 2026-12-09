package com.obdautopro.ai.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdautopro.ai.data.repository.AppSettings
import com.obdautopro.ai.domain.models.AiLanguage
import com.obdautopro.ai.ui.theme.AppStrings
import com.obdautopro.ai.ui.theme.LocalAppStrings
import com.obdautopro.ai.ui.theme.LocalizedUiStrings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsInputComponent
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SettingsInputComponent
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.obdautopro.ai.services.ObdAppContainer
import com.obdautopro.ai.ui.aimechanic.AiMechanicScreen
import com.obdautopro.ai.ui.aimechanic.AiMechanicViewModel
import com.obdautopro.ai.ui.connection.ConnectionScreen
import com.obdautopro.ai.ui.connection.ConnectionViewModel
import com.obdautopro.ai.ui.dashboard.DashboardScreen
import com.obdautopro.ai.ui.dashboard.DashboardViewModel
import com.obdautopro.ai.ui.diagnostics.CheckEngineScreen
import com.obdautopro.ai.ui.diagnostics.DiagnosticsScreen
import com.obdautopro.ai.ui.diagnostics.DiagnosticsViewModel
import com.obdautopro.ai.ui.diagnostics.FreezeFrameScreen
import com.obdautopro.ai.ui.diagnostics.Mode06Screen
import com.obdautopro.ai.ui.ecuio.EcuIoMonitorScreen
import com.obdautopro.ai.ui.ecuio.EcuIoMonitorViewModel
import com.obdautopro.ai.ui.ecuscan.FullEcuScanScreen
import com.obdautopro.ai.ui.ecuscan.FullEcuScanViewModel
import com.obdautopro.ai.ui.reports.ReportsScreen
import com.obdautopro.ai.ui.reports.ReportsViewModel
import com.obdautopro.ai.ui.sensors.LiveDataScreen
import com.obdautopro.ai.ui.sensors.LiveDataViewModel
import com.obdautopro.ai.ui.settings.SettingsScreen
import com.obdautopro.ai.ui.settings.SettingsViewModel
import com.obdautopro.ai.ui.theme.ObdColors
import com.obdautopro.ai.ui.trip.TripComputerScreen
import com.obdautopro.ai.ui.trip.TripViewModel
import kotlinx.coroutines.launch

sealed class ObdDestination(
    val route: String,
    val label: String,
    val drawerLabel: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    data object Dashboard : ObdDestination("dashboard", "Home", "Dashboard", Icons.Filled.Home, Icons.Outlined.Home)
    data object LiveData : ObdDestination("live_data", "Live", "Live Sensors", Icons.Filled.Timeline, Icons.Outlined.Timeline)
    data object EcuIoMonitor : ObdDestination("ecu_io", "ECU I/O", "ECU Input / Output", Icons.Filled.SettingsInputComponent, Icons.Outlined.SettingsInputComponent)
    data object FullEcuScan : ObdDestination("full_ecu_scan", "ECUs", "Full ECU Scan", Icons.Filled.Memory, Icons.Outlined.Memory)
    data object Diagnostics : ObdDestination("diagnostics", "DTCs", "DTC Diagnostics", Icons.Filled.Build, Icons.Outlined.Build)
    data object CheckEngine : ObdDestination("check_engine", "MIL", "Check Engine", Icons.Filled.CheckCircle, Icons.Outlined.CheckCircle)
    data object FreezeFrame : ObdDestination("freeze_frame", "Freeze", "Freeze Frame", Icons.Filled.Analytics, Icons.Outlined.Analytics)
    data object Mode06 : ObdDestination("mode_06", "Mode06", "Mode 06 Monitors", Icons.Filled.Speed, Icons.Outlined.Speed)
    data object AiMechanic : ObdDestination("ai_mechanic", "AI", "AI Mechanic", Icons.Filled.Psychology, Icons.Outlined.Psychology)
    data object Reports : ObdDestination("reports", "Reports", "Health Reports", Icons.Filled.Assessment, Icons.Outlined.Assessment)
    data object Trip : ObdDestination("trip", "Trip", "Trip Computer", Icons.Filled.Route, Icons.Outlined.Route)
    data object Settings : ObdDestination("settings", "Settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)

    fun localizedShortLabel(strings: LocalizedUiStrings): String = when (this) {
        Dashboard -> strings.homeLabel
        LiveData -> strings.liveLabel
        EcuIoMonitor -> "ECU I/O"
        FullEcuScan -> strings.ecusLabel
        Diagnostics -> strings.dtcsLabel
        CheckEngine -> "MIL"
        FreezeFrame -> strings.freezeFrameLabel
        Mode06 -> "Mode06"
        AiMechanic -> strings.aiLabel
        Reports -> strings.reportsLabel
        Trip -> strings.tripLabel
        Settings -> strings.settingsLabel
    }

    fun localizedDrawerLabel(strings: LocalizedUiStrings): String = when (this) {
        Dashboard -> strings.homeLabel
        LiveData -> strings.liveSensorExplorer
        EcuIoMonitor -> strings.ecuIoLabel
        FullEcuScan -> strings.ecusLabel
        Diagnostics -> strings.dtcsLabel
        CheckEngine -> strings.checkEngineLabel
        FreezeFrame -> strings.freezeFrameLabel
        Mode06 -> strings.mode06Label
        AiMechanic -> strings.aiLabel
        Reports -> strings.reportsLabel
        Trip -> strings.tripLabel
        Settings -> strings.settingsLabel
    }

    companion object {
        const val ROUTE_CONNECTION = "connection_manager"
        val bottomTabs = listOf(Dashboard, LiveData, FullEcuScan, Diagnostics, AiMechanic)
        val allMenuItems = listOf(
            Dashboard, LiveData, EcuIoMonitor, FullEcuScan, Diagnostics,
            CheckEngine, FreezeFrame, Mode06, AiMechanic, Reports, Trip, Settings
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ObdMainApp(
    container: ObdAppContainer,
    navController: NavHostController = rememberNavController()
) {
    val appSettings by container.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val strings = remember(appSettings.aiLanguage) { AppStrings.forLanguage(appSettings.aiLanguage) }
    val layoutDirection = if (appSettings.aiLanguage == AiLanguage.ARABIC) LayoutDirection.Rtl else LayoutDirection.Ltr

    val dashboardVm = remember {
        DashboardViewModel(
            repository = container.obdRepository,
            settingsRepository = container.settingsRepository,
            disconnectUseCase = container.disconnectAdapterUseCase,
            retryUseCase = container.retryConnectionUseCase,
            toggleDemoModeUseCase = container.toggleDemoModeUseCase
        )
    }
    val connectionVm = remember {
        ConnectionViewModel(
            repository = container.obdRepository,
            settingsRepository = container.settingsRepository,
            connectUseCase = container.connectAdapterUseCase,
            disconnectUseCase = container.disconnectAdapterUseCase,
            retryUseCase = container.retryConnectionUseCase
        )
    }
    val liveDataVm = remember { LiveDataViewModel(container.obdRepository, container.settingsRepository) }
    val ecuIoVm = remember { EcuIoMonitorViewModel(container.obdRepository) }
    val fullEcuVm = remember { FullEcuScanViewModel(container.obdRepository, container.settingsRepository) }
    val diagnosticsVm = remember { DiagnosticsViewModel(container.obdRepository, container.sendDiagnosticCommandUseCase) }
    val aiMechanicVm = remember { AiMechanicViewModel(container.obdRepository, container.settingsRepository) }
    val reportsVm = remember { ReportsViewModel(container.obdRepository) }
    val tripVm = remember { TripViewModel(container.obdRepository, container.settingsRepository) }
    val settingsVm = remember { SettingsViewModel(container.obdRepository, container.settingsRepository, container.toggleDemoModeUseCase) }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isConnectionScreen = currentDestination?.route == ObdDestination.ROUTE_CONNECTION

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    fun navigateToDestination(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val currentDestObj = ObdDestination.allMenuItems.firstOrNull { it.route == currentDestination?.route }
        ?: ObdDestination.Dashboard

    CompositionLocalProvider(
        LocalAppStrings provides strings,
        LocalLayoutDirection provides layoutDirection
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = !isConnectionScreen,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = ObdColors.CardSurface,
                    drawerContentColor = ObdColors.TextPrimary
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "OBD Auto Pro AI",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = ObdColors.Primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                        Text(
                            text = strings.smartDiagnosticTitle,
                            fontSize = 11.sp,
                            color = ObdColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = ObdColors.CardBorder)
                        Spacer(modifier = Modifier.height(8.dp))

                        ObdDestination.allMenuItems.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            val drawerLabel = dest.localizedDrawerLabel(strings)
                            NavigationDrawerItem(
                                selected = selected,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    navigateToDestination(dest.route)
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = drawerLabel
                                    )
                                },
                                label = { Text(drawerLabel) },
                                colors = NavigationDrawerItemDefaults.colors(
                                    selectedContainerColor = ObdColors.PrimaryContainer,
                                    selectedIconColor = ObdColors.Primary,
                                    selectedTextColor = ObdColors.Primary,
                                    unselectedIconColor = ObdColors.TextSecondary,
                                    unselectedTextColor = ObdColors.TextPrimary
                                ),
                                modifier = Modifier.testTag("drawer_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 600.dp

                Scaffold(
                    containerColor = ObdColors.Background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    topBar = {
                        if (!isConnectionScreen) {
                            TopAppBar(
                                title = {
                                    Text(
                                        text = currentDestObj.localizedDrawerLabel(strings),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ObdColors.TextPrimary
                                    )
                                },
                                navigationIcon = {
                                    IconButton(
                                        onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier.testTag("open_diagnostic_drawer_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Menu,
                                            contentDescription = "Open Diagnostic Menu",
                                            tint = ObdColors.Primary
                                        )
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = ObdColors.CardSurface
                                )
                            )
                        }
                    },
                    bottomBar = {
                        if (!useNavRail && !isConnectionScreen) {
                            NavigationBar(
                                containerColor = ObdColors.CardSurface,
                                windowInsets = WindowInsets.navigationBars,
                                modifier = Modifier.testTag("bottom_navigation_bar")
                            ) {
                                ObdDestination.bottomTabs.forEach { dest ->
                                    val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                    val shortLabel = dest.localizedShortLabel(strings)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateToDestination(dest.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = shortLabel
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = shortLabel,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = ObdColors.Primary,
                                            selectedTextColor = ObdColors.Primary,
                                            indicatorColor = ObdColors.PrimaryContainer,
                                            unselectedIconColor = ObdColors.TextSecondary,
                                            unselectedTextColor = ObdColors.TextSecondary
                                        ),
                                        modifier = Modifier.testTag("nav_tab_${dest.route}")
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
                        if (useNavRail && !isConnectionScreen) {
                            NavigationRail(
                                containerColor = ObdColors.CardSurface,
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .testTag("navigation_rail")
                            ) {
                                ObdDestination.allMenuItems.forEach { dest ->
                                    val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                    val shortLabel = dest.localizedShortLabel(strings)
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateToDestination(dest.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = shortLabel
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = shortLabel,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = ObdColors.Primary,
                                            selectedTextColor = ObdColors.Primary,
                                            indicatorColor = ObdColors.PrimaryContainer,
                                            unselectedIconColor = ObdColors.TextSecondary,
                                            unselectedTextColor = ObdColors.TextSecondary
                                        ),
                                        modifier = Modifier.testTag("nav_rail_${dest.route}")
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            NavHost(
                                navController = navController,
                                startDestination = ObdDestination.Dashboard.route
                            ) {
                                composable(ObdDestination.Dashboard.route) {
                                    DashboardScreen(
                                        viewModel = dashboardVm,
                                        onOpenConnectionManager = { navController.navigate(ObdDestination.ROUTE_CONNECTION) },
                                        onNavigateToLiveData = { navigateToDestination(ObdDestination.LiveData.route) },
                                        onNavigateToEcuIo = { navigateToDestination(ObdDestination.EcuIoMonitor.route) },
                                        onNavigateToFullEcuScan = { navigateToDestination(ObdDestination.FullEcuScan.route) },
                                        onNavigateToDiagnostics = { navigateToDestination(ObdDestination.Diagnostics.route) },
                                        onNavigateToCheckEngine = { navigateToDestination(ObdDestination.CheckEngine.route) },
                                        onNavigateToFreezeFrame = { navigateToDestination(ObdDestination.FreezeFrame.route) },
                                        onNavigateToMode06 = { navigateToDestination(ObdDestination.Mode06.route) },
                                        onNavigateToReports = { navigateToDestination(ObdDestination.Reports.route) },
                                        onNavigateToTrip = { navigateToDestination(ObdDestination.Trip.route) },
                                        onNavigateToAiMechanic = { navigateToDestination(ObdDestination.AiMechanic.route) }
                                    )
                                }
                                composable(ObdDestination.LiveData.route) { LiveDataScreen(viewModel = liveDataVm) }
                                composable(ObdDestination.EcuIoMonitor.route) { EcuIoMonitorScreen(viewModel = ecuIoVm) }
                                composable(ObdDestination.FullEcuScan.route) { FullEcuScanScreen(viewModel = fullEcuVm) }
                                composable(ObdDestination.Diagnostics.route) { DiagnosticsScreen(viewModel = diagnosticsVm) }
                                composable(ObdDestination.CheckEngine.route) { CheckEngineScreen(viewModel = diagnosticsVm) }
                                composable(ObdDestination.FreezeFrame.route) { FreezeFrameScreen(viewModel = diagnosticsVm) }
                                composable(ObdDestination.Mode06.route) { Mode06Screen(viewModel = diagnosticsVm) }
                                composable(ObdDestination.AiMechanic.route) { AiMechanicScreen(viewModel = aiMechanicVm) }
                                composable(ObdDestination.Reports.route) { ReportsScreen(viewModel = reportsVm) }
                                composable(ObdDestination.Trip.route) { TripComputerScreen(viewModel = tripVm) }
                                composable(ObdDestination.Settings.route) { SettingsScreen(viewModel = settingsVm) }
                                composable(ObdDestination.ROUTE_CONNECTION) {
                                    ConnectionScreen(
                                        viewModel = connectionVm,
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
