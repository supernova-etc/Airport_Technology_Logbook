package com.atlogbook.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.atlogbook.app.data.local.UserRole
import com.atlogbook.app.data.local.UserSession
import com.atlogbook.app.ui.screens.AdminScreen
import com.atlogbook.app.ui.screens.EditLogbookScreen
import com.atlogbook.app.ui.screens.HistoryScreen
import com.atlogbook.app.ui.screens.LogbookDetailScreen
import com.atlogbook.app.ui.screens.LogbookFormScreen
import com.atlogbook.app.ui.screens.LoginScreen
import com.atlogbook.app.ui.screens.SettingsScreen
import com.atlogbook.app.ui.theme.ATLogbookTheme
import com.atlogbook.app.ui.viewmodel.ATLogbookViewModelFactory
import com.atlogbook.app.ui.viewmodel.AdminViewModel
import com.atlogbook.app.ui.viewmodel.AuthState
import com.atlogbook.app.ui.viewmodel.AuthViewModel
import com.atlogbook.app.ui.viewmodel.EditLogbookViewModel
import com.atlogbook.app.ui.viewmodel.HistoryViewModel
import com.atlogbook.app.ui.viewmodel.LogbookFormViewModel
import com.atlogbook.app.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed class BottomNavRoute(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    data object InputLogbook : BottomNavRoute(
        route = "input_logbook",
        label = "Input Logbook",
        icon = Icons.Default.EditNote
    )

    data object History : BottomNavRoute(
        route = "riwayat_sync",
        label = "Riwayat & Sync",
        icon = Icons.Default.History
    )

    data object Admin : BottomNavRoute(
        route = "admin",
        label = "Admin",
        icon = Icons.Default.AdminPanelSettings
    )

    data object Settings : BottomNavRoute(
        route = "pengaturan",
        label = "Pengaturan",
        icon = Icons.Default.Settings
    )
}

private const val ROUTE_LOGBOOK_DETAIL = "logbook_detail"
private const val ROUTE_LOGBOOK_EDIT = "logbook_edit"

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as ATLogbookApplication).container
        val viewModelFactory = ATLogbookViewModelFactory(container)

        setContent {
            ATLogbookTheme {
                ATLogbookAppEntry(viewModelFactory = viewModelFactory)
            }
        }
    }
}

@Composable
private fun ATLogbookAppEntry(
    viewModelFactory: ATLogbookViewModelFactory
) {
    val authViewModel: AuthViewModel = viewModel(factory = viewModelFactory)
    val authState by authViewModel.authState.collectAsStateWithLifecycle()

    when (val current = authState) {
        AuthState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }
        AuthState.Unauthenticated -> {
            LoginScreen(authViewModel = authViewModel)
        }
        is AuthState.Authenticated -> {
            key(current.session.username, current.session.role) {
                ATLogbookMainScaffold(
                    userSession = current.session,
                    viewModelFactory = viewModelFactory,
                    onSendHeartbeat = authViewModel::sendHeartbeat,
                    onLogoutClick = authViewModel::logout
                )
            }
        }
    }
}

@Composable
private fun ATLogbookMainScaffold(
    userSession: UserSession,
    viewModelFactory: ATLogbookViewModelFactory,
    onSendHeartbeat: (String) -> Unit,
    onLogoutClick: () -> Unit
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val formViewModel: LogbookFormViewModel = viewModel(factory = viewModelFactory)
    val editViewModel: EditLogbookViewModel = viewModel(factory = viewModelFactory)
    val historyViewModel: HistoryViewModel = viewModel(factory = viewModelFactory)
    val settingsViewModel: SettingsViewModel = viewModel(factory = viewModelFactory)
    val adminViewModel: AdminViewModel = viewModel(factory = viewModelFactory)

    val unsyncedCount by historyViewModel.unsyncedCount.collectAsStateWithLifecycle()
    val selectedDetailItem by historyViewModel.selectedDetailItem.collectAsStateWithLifecycle()
    val deletingKeys by historyViewModel.deletingKeys.collectAsStateWithLifecycle()

    // Keep user's online/login status updated while the app is open
    LaunchedEffect(userSession.username) {
        while (true) {
            onSendHeartbeat(userSession.username)
            delay(120_000L)
        }
    }

    val showSnackbar: (String) -> Unit = remember(snackbarHostState, scope) {
        { message ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    val destinations = remember(userSession.role) {
        buildList {
            add(BottomNavRoute.InputLogbook)
            add(BottomNavRoute.History)
            if (userSession.role == UserRole.ADMIN) {
                add(BottomNavRoute.Admin)
            }
            add(BottomNavRoute.Settings)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val hideBottomBar = currentDestination?.route == ROUTE_LOGBOOK_DETAIL ||
        currentDestination?.route == ROUTE_LOGBOOK_EDIT

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (!hideBottomBar) {
                NavigationBar {
                    destinations.forEach { item ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route == item.route
                        } == true

                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                if (item == BottomNavRoute.History && unsyncedCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge {
                                                Text(text = unsyncedCount.toString())
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = item.label
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.label
                                    )
                                }
                            },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BottomNavRoute.InputLogbook.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(BottomNavRoute.InputLogbook.route) {
                LogbookFormScreen(
                    viewModel = formViewModel,
                    onShowSnackbar = showSnackbar
                )
            }
            composable(BottomNavRoute.History.route) {
                HistoryScreen(
                    viewModel = historyViewModel,
                    isAdmin = userSession.role == UserRole.ADMIN,
                    onItemClick = { item ->
                        historyViewModel.selectDetailItem(item.uniqueKey)
                        navController.navigate(ROUTE_LOGBOOK_DETAIL)
                    },
                    onEditClick = { item ->
                        editViewModel.startEditing(item)
                        navController.navigate(ROUTE_LOGBOOK_EDIT)
                    },
                    onShowSnackbar = showSnackbar
                )
            }
            composable(ROUTE_LOGBOOK_DETAIL) {
                LogbookDetailScreen(
                    item = selectedDetailItem,
                    isDeleting = selectedDetailItem?.uniqueKey in deletingKeys,
                    onBackClick = {
                        historyViewModel.clearSelectedDetailItem()
                        navController.popBackStack()
                    },
                    onEditClick = { item ->
                        editViewModel.startEditing(item)
                        navController.navigate(ROUTE_LOGBOOK_EDIT)
                    },
                    onRetryClick = { localId ->
                        historyViewModel.retryItem(localId)
                    },
                    onDeleteClick = { item ->
                        historyViewModel.deleteItem(item) {
                            navController.popBackStack()
                        }
                    }
                )
            }
            composable(ROUTE_LOGBOOK_EDIT) {
                EditLogbookScreen(
                    viewModel = editViewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onSavedSuccess = { message ->
                        historyViewModel.refreshRemoteLogbooks()
                        showSnackbar(message)
                        navController.popBackStack()
                    },
                    onShowSnackbar = showSnackbar
                )
            }
            if (userSession.role == UserRole.ADMIN) {
                composable(BottomNavRoute.Admin.route) {
                    AdminScreen(
                        viewModel = adminViewModel,
                        currentUsername = userSession.username,
                        onShowSnackbar = showSnackbar
                    )
                }
            }
            composable(BottomNavRoute.Settings.route) {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    userSession = userSession,
                    onLogoutClick = onLogoutClick,
                    onShowSnackbar = showSnackbar
                )
            }
        }
    }
}
