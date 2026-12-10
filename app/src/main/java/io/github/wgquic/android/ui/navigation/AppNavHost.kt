package io.github.wgquic.android.ui.navigation

import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.wgquic.android.R
import io.github.wgquic.android.ui.screens.AppSelectorScreen
import io.github.wgquic.android.ui.screens.LogsScreen
import io.github.wgquic.android.ui.screens.QrScannerScreen
import io.github.wgquic.android.ui.screens.SettingsScreen
import io.github.wgquic.android.ui.screens.TunnelDetailScreen
import io.github.wgquic.android.ui.screens.TunnelEditorScreen
import io.github.wgquic.android.ui.screens.TunnelListScreen
import io.github.wgquic.android.ui.viewmodel.MainViewModel

private sealed class TopDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
) {
    data object Tunnels : TopDestination("tunnels", R.string.nav_tunnels, Icons.Outlined.Shield)
    data object Logs : TopDestination("logs", R.string.nav_logs, Icons.Outlined.Description)
    data object Settings : TopDestination("settings", R.string.nav_settings, Icons.Outlined.Settings)
}

private val topDestinations = listOf(
    TopDestination.Tunnels,
    TopDestination.Logs,
    TopDestination.Settings,
)

@Composable
fun AppNavHost(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val context = LocalContext.current

    val tunnels by viewModel.tunnels.collectAsStateWithLifecycle()
    val runtime by viewModel.runtime.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBottomBar = topDestinations.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    topDestinations.forEach { dest ->
                        val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = stringResource(dest.labelRes)) },
                            label = { Text(stringResource(dest.labelRes)) },
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopDestination.Tunnels.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(TopDestination.Tunnels.route) {
                TunnelListScreen(
                    tunnels = tunnels,
                    runtime = runtime,
                    onToggleTunnel = viewModel::toggleTunnel,
                    onDisconnect = viewModel::disconnect,
                    onOpenDetail = { id -> navController.navigate("detail/$id") },
                    onCreateNew = { navController.navigate("editor/new") },
                    onEditTunnel = { id -> navController.navigate("editor/$id") },
                    onScanQr = { navController.navigate("qr_scanner") },
                    onImportConf = viewModel::importConf,
                    onDuplicateTunnel = { id -> viewModel.duplicateTunnel(id) },
                    onDeleteTunnel = viewModel::deleteTunnel,
                )
            }

            composable(TopDestination.Logs.route) {
                LogsScreen(
                    logs = logs,
                    onClearLogs = viewModel::clearLogs,
                )
            }

            composable(TopDestination.Settings.route) {
                SettingsScreen(
                    settings = settings,
                    onSetThemeMode = viewModel::setThemeMode,
                    onSetDynamicColor = viewModel::setDynamicColor,
                    onSetLanguage = viewModel::setLanguage,
                    onSetAutoReconnect = viewModel::setAutoReconnect,
                    onSetRestoreOnBoot = viewModel::setRestoreOnBoot,
                    onSetDisableTunOffload = viewModel::setDisableTunOffload,
                    onSetVerboseLogging = viewModel::setVerboseLogging,
                )
            }

            composable(
                route = "detail/{tunnelId}",
                arguments = listOf(navArgument("tunnelId") { type = NavType.StringType }),
            ) { entry ->
                val tunnelId = entry.arguments?.getString("tunnelId") ?: ""
                val tunnel = tunnels.firstOrNull { it.id == tunnelId }
                TunnelDetailScreen(
                    tunnel = tunnel,
                    runtime = runtime,
                    onBack = { navController.popBackStack() },
                    onEdit = { id -> navController.navigate("editor/$id") },
                    onConfigureApps = { id -> navController.navigate("apps/$id") },
                    onToggleConnect = viewModel::toggleTunnel,
                    onRedial = viewModel::redialActive,
                )
            }

            composable(
                route = "editor/{tunnelId}",
                arguments = listOf(navArgument("tunnelId") { type = NavType.StringType }),
            ) { entry ->
                val tunnelId = entry.arguments?.getString("tunnelId") ?: "new"
                val existing = if (tunnelId == "new") null else tunnels.firstOrNull { it.id == tunnelId }
                key(entry.id, tunnelId) {
                    TunnelEditorScreen(
                        editorKey = entry.id,
                        existingTunnel = existing,
                        onBack = { navController.popBackStack() },
                        onSave = { saved ->
                            viewModel.saveTunnel(saved) {
                                Toast.makeText(context, R.string.msg_saved, Toast.LENGTH_SHORT).show()
                                navController.popBackStack()
                            }
                        },
                    )
                }
            }

            composable("qr_scanner") {
                QrScannerScreen(
                    onBack = { navController.popBackStack() },
                    onQrScanned = { raw ->
                        viewModel.importConf(
                            suggestedName = "qr-tunnel",
                            confText = raw,
                            onSuccess = { saved ->
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.msg_imported, saved.name),
                                    Toast.LENGTH_SHORT,
                                ).show()
                                navController.popBackStack()
                            },
                            onError = { err ->
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.msg_parse_error, err),
                                    Toast.LENGTH_LONG,
                                ).show()
                                navController.popBackStack()
                            },
                        )
                    },
                )
            }

            composable(
                route = "apps/{tunnelId}",
                arguments = listOf(navArgument("tunnelId") { type = NavType.StringType }),
            ) { entry ->
                val tunnelId = entry.arguments?.getString("tunnelId") ?: ""
                val tunnel = tunnels.firstOrNull { it.id == tunnelId }
                if (tunnel != null) {
                    key(entry.id, tunnelId) {
                        AppSelectorScreen(
                            initialConfig = tunnel.splitTunnel,
                            onBack = { navController.popBackStack() },
                            onSave = { splitCfg ->
                                viewModel.updateSplitTunnel(tunnelId, splitCfg) {
                                    Toast.makeText(context, R.string.msg_saved, Toast.LENGTH_SHORT).show()
                                    navController.popBackStack()
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
