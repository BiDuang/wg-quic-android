package io.github.wgquic.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.wgquic.android.R
import io.github.wgquic.android.config.ConfigParser
import io.github.wgquic.android.model.ConnectionState
import io.github.wgquic.android.model.SavedTunnel
import io.github.wgquic.android.model.TunnelRuntimeSnapshot
import io.github.wgquic.android.nativebridge.WgQuicNative
import io.github.wgquic.android.ui.components.Formatters
import io.github.wgquic.android.ui.components.QrCodeGenerator
import io.github.wgquic.android.ui.components.StatusBadge
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TunnelListScreen(
    tunnels: List<SavedTunnel>,
    runtime: TunnelRuntimeSnapshot,
    onToggleTunnel: (String) -> Unit,
    onDisconnect: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onCreateNew: () -> Unit,
    onEditTunnel: (String) -> Unit,
    onScanQr: () -> Unit,
    onImportConf: (name: String, content: String, onSuccess: (SavedTunnel) -> Unit, onError: (String) -> Unit) -> Unit,
    onDuplicateTunnel: (String) -> Unit,
    onDeleteTunnel: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showAddSheet by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<SavedTunnel?>(null) }
    var qrCandidate by remember { mutableStateOf<SavedTunnel?>(null) }
    var exportCandidate by remember { mutableStateOf<SavedTunnel?>(null) }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val fileName = queryDisplayName(context, uri) ?: "wg-quic"
        val content = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (content.isNullOrBlank()) {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.msg_parse_error, "Empty file"))
            }
            return@rememberLauncherForActivityResult
        }
        onImportConf(
            fileName,
            content,
            { saved ->
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.msg_imported, saved.name))
                }
            },
            { err ->
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.msg_parse_error, err))
                }
            },
        )
    }

    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        val tunnel = exportCandidate ?: return@rememberLauncherForActivityResult
        exportCandidate = null
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                it.write(ConfigParser.serialize(tunnel.config))
            }
        }.onSuccess {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.msg_exported))
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddSheet = true },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = {
                    Text(
                        text = stringResource(R.string.cd_add_tunnel),
                        maxLines = 1,
                        softWrap = false,
                    )
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "hero_banner") {
                ConnectionHeroCard(
                    runtime = runtime,
                    onInspect = { runtime.activeTunnelId?.let(onOpenDetail) },
                    onDisconnect = onDisconnect,
                )
            }

            if (!WgQuicNative.isLoaded) {
                item(key = "native_warning") {
                    NativeEngineMissingCard()
                }
            }

            if (tunnels.isEmpty()) {
                item(key = "empty_state") {
                    EmptyTunnelsState(
                        onCreate = onCreateNew,
                        onImportFile = { importFileLauncher.launch(arrayOf("*/*")) },
                        onScanQr = onScanQr,
                    )
                }
            } else {
                items(tunnels, key = { it.id }) { tunnel ->
                    val isThisActive = runtime.activeTunnelId == tunnel.id &&
                        (runtime.state == ConnectionState.CONNECTED || runtime.state == ConnectionState.CONNECTING)
                    val isThisError = runtime.activeTunnelId == tunnel.id &&
                        runtime.state == ConnectionState.ERROR
                    TunnelCard(
                        tunnel = tunnel,
                        isChecked = isThisActive,
                        isConnecting = runtime.activeTunnelId == tunnel.id && runtime.state == ConnectionState.CONNECTING,
                        errorMessage = if (isThisError) runtime.errorMessage else null,
                        onClick = { onOpenDetail(tunnel.id) },
                        onToggle = { onToggleTunnel(tunnel.id) },
                        onEdit = { onEditTunnel(tunnel.id) },
                        onDuplicate = { onDuplicateTunnel(tunnel.id) },
                        onShowQr = { qrCandidate = tunnel },
                        onExport = {
                            exportCandidate = tunnel
                            exportFileLauncher.launch("${tunnel.name}.conf")
                        },
                        onDelete = { deleteCandidate = tunnel },
                    )
                }
            }
        }
    }

    if (showAddSheet) {
        val sheetState = rememberModalBottomSheetState()
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
            ) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_import_file)) },
                    leadingContent = { Icon(Icons.Outlined.FileOpen, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        importFileLauncher.launch(arrayOf("*/*"))
                    },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_scan_qr)) },
                    leadingContent = { Icon(Icons.Outlined.QrCodeScanner, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        onScanQr()
                    },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_import_clipboard)) },
                    leadingContent = { Icon(Icons.Outlined.ContentPaste, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                        if (clip.isNullOrBlank()) {
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.msg_clipboard_empty))
                            }
                        } else {
                            onImportConf(
                                "clipboard",
                                clip,
                                { saved ->
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.msg_imported, saved.name)
                                        )
                                    }
                                },
                                { err ->
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.msg_parse_error, err)
                                        )
                                    }
                                },
                            )
                        }
                    },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_create_manual)) },
                    leadingContent = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        onCreateNew()
                    },
                )
            }
        }
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.delete_tunnel_title)) },
            text = { Text(stringResource(R.string.delete_tunnel_message, target.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteTunnel(target.id)
                        deleteCandidate = null
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
        )
    }

    qrCandidate?.let { target ->
        val rawConf = remember(target) { ConfigParser.serialize(target.config) }
        val bitmap = remember(rawConf) { QrCodeGenerator.generateBitmap(rawConf) }
        AlertDialog(
            onDismissRequest = { qrCandidate = null },
            title = { Text(stringResource(R.string.qr_dialog_title)) },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (bitmap != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(12.dp)
                        ) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = target.name,
                                modifier = Modifier.size(220.dp),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.qr_dialog_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(target.name, rawConf))
                        scope.launch {
                            snackbarHostState.showSnackbar(context.getString(R.string.msg_copied))
                        }
                    }
                ) {
                    Text(stringResource(R.string.cd_copy), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { qrCandidate = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
                }
            },
        )
    }
}

@Composable
private fun ConnectionHeroCard(
    runtime: TunnelRuntimeSnapshot,
    onInspect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val isActive = runtime.state == ConnectionState.CONNECTED || runtime.state == ConnectionState.CONNECTING
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(enabled = runtime.activeTunnelId != null, onClick = onInspect),
        color = containerColor,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = if (isActive) 2.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusBadge(state = runtime.state)
                if (isActive) {
                    FilledTonalButton(
                        onClick = onDisconnect,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.action_disconnect),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            if (isActive && !runtime.activeTunnelName.isNullOrBlank()) {
                Text(
                    text = runtime.activeTunnelName,
                    style = MaterialTheme.typography.titleLarge,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (runtime.state == ConnectionState.DISCONNECTED) {
                Text(
                    text = stringResource(R.string.banner_no_active_tunnel),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(visible = runtime.state == ConnectionState.CONNECTED) {
                val rxTotal = runtime.status?.stats?.wgRxBytes ?: 0L
                val txTotal = runtime.status?.stats?.wgTxBytes ?: 0L
                val rttUs = runtime.status?.stats?.quicSmoothedRttUs ?: 0L
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "↓ ${Formatters.formatRate(runtime.rxBytesPerSec)} · ${Formatters.formatBytes(rxTotal)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "↑ ${Formatters.formatRate(runtime.txBytesPerSec)} · ${Formatters.formatBytes(txTotal)}" +
                            if (rttUs > 0L) "  ·  ${Formatters.formatRttUs(rttUs)}" else "",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (runtime.state == ConnectionState.ERROR && !runtime.errorMessage.isNullOrBlank()) {
                Text(
                    text = runtime.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun NativeEngineMissingCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.native_lib_missing_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = stringResource(R.string.native_lib_missing_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun TunnelCard(
    tunnel: SavedTunnel,
    isChecked: Boolean,
    isConnecting: Boolean,
    errorMessage: String?,
    onClick: () -> Unit,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onShowQr: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val primaryEndpoint = tunnel.config.peers.firstOrNull()?.endpoint?.ifBlank { "—" } ?: "—"

    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = if (isChecked) 3.dp else 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.VpnKey,
                    contentDescription = null,
                    tint = if (isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tunnel.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (tunnel.config.peers.size > 1) {
                            "$primaryEndpoint · ${stringResource(R.string.peer_count_format, tunnel.config.peers.size)}"
                        } else {
                            primaryEndpoint
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = isChecked,
                    onCheckedChange = { onToggle() },
                    enabled = !isConnecting,
                )
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_options),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_edit)) },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                            onClick = { menuExpanded = false; onEdit() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_duplicate)) },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                            onClick = { menuExpanded = false; onDuplicate() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_show_qr)) },
                            leadingIcon = { Icon(Icons.Outlined.QrCode2, null) },
                            onClick = { menuExpanded = false; onShowQr() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_export)) },
                            leadingIcon = { Icon(Icons.Outlined.FileUpload, null) },
                            onClick = { menuExpanded = false; onExport() },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.action_delete),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = { menuExpanded = false; onDelete() },
                        )
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(end = 10.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyTunnelsState(
    onCreate: () -> Unit,
    onImportFile: () -> Unit,
    onScanQr: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = stringResource(R.string.tunnels_empty_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.tunnels_empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = onImportFile) {
                    Text(
                        text = stringResource(R.string.action_import_file),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                FilledTonalButton(onClick = onScanQr) {
                    Text(
                        text = stringResource(R.string.action_scan_qr),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            TextButton(onClick = onCreate) {
                Text(
                    text = stringResource(R.string.action_create_manual),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
}
