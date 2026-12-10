package io.github.wgquic.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.wgquic.android.R
import io.github.wgquic.android.config.ConfigParser
import io.github.wgquic.android.config.ConfigValidator
import io.github.wgquic.android.model.InterfaceConfig
import io.github.wgquic.android.model.PeerConfig
import io.github.wgquic.android.model.SavedTunnel
import io.github.wgquic.android.model.TransportConfig
import io.github.wgquic.android.model.TunnelConfig
import io.github.wgquic.android.nativebridge.WgQuicNative
import io.github.wgquic.android.ui.components.CollapsibleCard
import io.github.wgquic.android.ui.components.InlineCollapsibleSection
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TunnelEditorScreen(
    editorKey: String,
    existingTunnel: SavedTunnel?,
    onBack: () -> Unit,
    onSave: (SavedTunnel) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val stateKey = "$editorKey:${existingTunnel?.id ?: "new"}"

    val initialConfig = remember(stateKey) {
        existingTunnel?.config ?: TunnelConfig(
            iface = InterfaceConfig(
                privateKey = WgQuicNative.generatePrivateKey(),
                addresses = emptyList(),
                mtu = TunnelConfig.DEFAULT_MTU,
            ),
            peers = listOf(PeerConfig(allowedIps = emptyList(), persistentKeepalive = 25)),
            transport = TransportConfig(),
        )
    }

    val initialName = remember(stateKey) { existingTunnel?.name ?: "" }
    val initialSerialized = remember(stateKey) { ConfigParser.serialize(initialConfig).trim() }

    var modeTab by remember(stateKey) { mutableIntStateOf(0) } // 0 = Form, 1 = Raw
    var tunnelName by remember(stateKey) { mutableStateOf(initialName) }
    var showDiscardDialog by remember(stateKey) { mutableStateOf(false) }
    var privateKey by remember(stateKey) { mutableStateOf(initialConfig.iface.privateKey) }
    var showPrivateKey by remember(stateKey) { mutableStateOf(false) }
    var addressesText by remember(stateKey) { mutableStateOf(initialConfig.iface.addresses.joinToString(", ")) }
    var dnsText by remember(stateKey) { mutableStateOf(initialConfig.iface.dns.joinToString(", ")) }
    var mtuText by remember(stateKey) { mutableStateOf(initialConfig.iface.mtu?.toString() ?: "") }
    // Preserve ListenPort/FwMark silently if imported from desktop .conf, without cluttering mobile UI.
    var preservedListenPort by remember(stateKey) { mutableStateOf(initialConfig.iface.listenPort) }
    var preservedFwMark by remember(stateKey) { mutableStateOf(initialConfig.iface.fwMark) }

    var congestion by remember(stateKey) { mutableStateOf(initialConfig.transport.congestion) }
    var fec by remember(stateKey) { mutableStateOf(initialConfig.transport.fec) }
    var obfs by remember(stateKey) { mutableStateOf(initialConfig.transport.obfs) }
    var fecDataShardsText by remember(stateKey) { mutableStateOf(initialConfig.transport.fecDataShards?.toString() ?: "") }
    var fecInterleaveText by remember(stateKey) { mutableStateOf(initialConfig.transport.fecInterleave?.toString() ?: "") }

    var peers by remember(stateKey) { mutableStateOf(initialConfig.peers.ifEmpty { listOf(PeerConfig(allowedIps = emptyList())) }) }
    var rawConfText by remember(stateKey) { mutableStateOf(ConfigParser.serialize(initialConfig)) }

    val derivedPubKey = remember(privateKey) { WgQuicNative.derivePublicKey(privateKey) }

    fun buildFormConfig(): TunnelConfig = TunnelConfig(
        iface = InterfaceConfig(
            privateKey = privateKey.trim(),
            addresses = ConfigParser.splitCsv(addressesText),
            listenPort = preservedListenPort,
            dns = ConfigParser.splitCsv(dnsText),
            mtu = mtuText.trim().toIntOrNull(),
            fwMark = preservedFwMark,
        ),
        peers = peers.map { p ->
            p.copy(
                publicKey = p.publicKey.trim(),
                presharedKey = p.presharedKey.trim(),
                endpoint = p.endpoint.trim(),
            )
        },
        transport = TransportConfig(
            carrier = "quic",
            congestion = congestion,
            fec = fec,
            obfs = obfs,
            fecDataShards = fecDataShardsText.trim().toIntOrNull(),
            fecInterleave = fecInterleaveText.trim().toIntOrNull(),
        ),
    )

    fun applyConfigToForm(cfg: TunnelConfig) {
        privateKey = cfg.iface.privateKey
        addressesText = cfg.iface.addresses.joinToString(", ")
        dnsText = cfg.iface.dns.joinToString(", ")
        mtuText = cfg.iface.mtu?.toString() ?: ""
        preservedListenPort = cfg.iface.listenPort
        preservedFwMark = cfg.iface.fwMark
        congestion = cfg.transport.congestion
        fec = cfg.transport.fec
        obfs = cfg.transport.obfs
        fecDataShardsText = cfg.transport.fecDataShards?.toString() ?: ""
        fecInterleaveText = cfg.transport.fecInterleave?.toString() ?: ""
        peers = cfg.peers.ifEmpty { listOf(PeerConfig()) }
    }

    fun handleSave() {
        val cleanName = tunnelName.trim()
        if (cleanName.isEmpty()) {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.msg_tunnel_name_required))
            }
            return
        }
        val finalConfig = if (modeTab == 1) {
            runCatching { ConfigParser.parse(rawConfText) }.getOrElse { err ->
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.msg_parse_error, err.message ?: "Invalid")
                    )
                }
                return
            }
        } else {
            val built = buildFormConfig()
            val validationError = ConfigValidator.validate(built)
            if (validationError != null) {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.msg_parse_error, validationError)
                    )
                }
                return
            }
            built
        }

        val nativeErr = WgQuicNative.validateConfig(ConfigParser.serialize(finalConfig))
        if (!nativeErr.isNullOrBlank()) {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.msg_parse_error, nativeErr))
            }
            return
        }

        val saved = if (existingTunnel != null) {
            existingTunnel.copy(name = cleanName, config = finalConfig)
        } else {
            SavedTunnel(name = cleanName, config = finalConfig)
        }
        onSave(saved)
    }

    val hasUnsavedChanges = if (modeTab == 1) {
        tunnelName.trim() != initialName.trim() || rawConfText.trim() != initialSerialized
    } else {
        tunnelName.trim() != initialName.trim() ||
            ConfigParser.serialize(buildFormConfig()).trim() != initialSerialized
    }

    fun requestExit() {
        if (hasUnsavedChanges) {
            showDiscardDialog = true
        } else {
            onBack()
        }
    }

    BackHandler(enabled = hasUnsavedChanges) {
        showDiscardDialog = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (existingTunnel == null) R.string.editor_new_title else R.string.editor_edit_title
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = ::requestExit) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    TextButton(onClick = { handleSave() }) {
                        Icon(Icons.Outlined.Check, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_save),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "name_and_mode") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = tunnelName,
                        onValueChange = { tunnelName = it },
                        label = { Text(stringResource(R.string.field_tunnel_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = modeTab == 0,
                            onClick = {
                                if (modeTab == 1) {
                                    runCatching { ConfigParser.parse(rawConfText) }
                                        .onSuccess { applyConfigToForm(it); modeTab = 0 }
                                        .onFailure { err ->
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    context.getString(R.string.msg_parse_error, err.message ?: "")
                                                )
                                            }
                                        }
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        ) {
                            Text(
                                text = stringResource(R.string.editor_tab_form),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        SegmentedButton(
                            selected = modeTab == 1,
                            onClick = {
                                if (modeTab == 0) {
                                    rawConfText = ConfigParser.serialize(buildFormConfig())
                                    modeTab = 1
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        ) {
                            Text(
                                text = stringResource(R.string.editor_tab_raw),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            if (modeTab == 1) {
                item(key = "raw_editor") {
                    OutlinedTextField(
                        value = rawConfText,
                        onValueChange = { rawConfText = it },
                        placeholder = { Text(stringResource(R.string.raw_conf_hint)) },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        minLines = 18,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                // Tier 1: Interface (essential fields visible, DNS & MTU folded)
                item(key = "interface_form") {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.detail_section_interface),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            OutlinedTextField(
                                value = privateKey,
                                onValueChange = { privateKey = it },
                                label = { Text(stringResource(R.string.field_private_key)) },
                                singleLine = true,
                                visualTransformation = if (showPrivateKey) VisualTransformation.None else PasswordVisualTransformation(),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                trailingIcon = {
                                    Row {
                                        IconButton(onClick = { showPrivateKey = !showPrivateKey }) {
                                            Icon(
                                                if (showPrivateKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                                contentDescription = stringResource(R.string.cd_toggle_visibility),
                                            )
                                        }
                                        IconButton(onClick = { privateKey = WgQuicNative.generatePrivateKey() }) {
                                            Icon(
                                                Icons.Outlined.AutoFixHigh,
                                                contentDescription = stringResource(R.string.cd_generate_key),
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (derivedPubKey.isNotBlank()) {
                                OutlinedTextField(
                                    value = derivedPubKey,
                                    onValueChange = {},
                                    readOnly = true,
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.field_public_key_derived)) },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    trailingIcon = {
                                        IconButton(onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("PublicKey", derivedPubKey))
                                            scope.launch {
                                                snackbarHostState.showSnackbar(context.getString(R.string.msg_copied))
                                            }
                                        }) {
                                            Icon(Icons.Outlined.ContentCopy, stringResource(R.string.cd_copy))
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            OutlinedTextField(
                                value = addressesText,
                                onValueChange = { addressesText = it },
                                label = { Text(stringResource(R.string.label_addresses)) },
                                placeholder = { Text(stringResource(R.string.field_addresses_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            InlineCollapsibleSection(
                                title = stringResource(R.string.editor_advanced_interface),
                            ) {
                                OutlinedTextField(
                                    value = dnsText,
                                    onValueChange = { dnsText = it },
                                    label = { Text(stringResource(R.string.label_dns)) },
                                    placeholder = { Text(stringResource(R.string.field_dns_hint)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = mtuText,
                                    onValueChange = { mtuText = it.filter(Char::isDigit) },
                                    label = { Text(stringResource(R.string.label_mtu)) },
                                    placeholder = { Text(stringResource(R.string.field_mtu_hint)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                // Tier 1: Peers (essential fields visible, PSK/Keepalive/FEC policy folded)
                itemsIndexed(peers, key = { _, peer -> peer.id }) { index, peer ->
                    PeerEditorCard(
                        index = index,
                        totalPeers = peers.size,
                        peer = peer,
                        canRemove = peers.size > 1,
                        onChange = { updated ->
                            peers = peers.toMutableList().also { it[index] = updated }
                        },
                        onRemove = {
                            peers = peers.toMutableList().also { it.removeAt(index) }
                        },
                    )
                }

                item(key = "add_peer_button") {
                    OutlinedButton(
                        onClick = { peers = peers + PeerConfig() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_add_peer),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                // Tier 3 (Collapsible): wg-quic transport directives
                item(key = "transport_advanced") {
                    CollapsibleCard(
                        title = stringResource(R.string.editor_advanced_transport),
                        subtitle = "$congestion · FEC $fec · $obfs",
                    ) {
                        Text(stringResource(R.string.label_congestion), style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("auto", "model", "reno", "cubic").forEach { mode ->
                                FilterChip(
                                    selected = congestion == mode,
                                    onClick = { congestion = mode },
                                    label = { Text(mode, maxLines = 1, softWrap = false) },
                                )
                            }
                        }

                        Text(stringResource(R.string.label_fec), style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("auto", "off").forEach { mode ->
                                FilterChip(
                                    selected = fec == mode,
                                    onClick = { fec = mode },
                                    label = { Text(mode, maxLines = 1, softWrap = false) },
                                )
                            }
                        }

                        Text(stringResource(R.string.label_obfs), style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("salamander", "none").forEach { mode ->
                                FilterChip(
                                    selected = obfs == mode,
                                    onClick = { obfs = mode },
                                    label = { Text(mode, maxLines = 1, softWrap = false) },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedTextField(
                                value = fecDataShardsText,
                                onValueChange = { fecDataShardsText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.field_fec_data_shards), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                placeholder = { Text("1-32") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = fecInterleaveText,
                                onValueChange = { fecInterleaveText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.field_fec_interleave), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                placeholder = { Text("1-4") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.discard_title)) },
            text = { Text(stringResource(R.string.discard_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        onBack()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_discard),
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(
                        text = stringResource(R.string.action_keep_editing),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeerEditorCard(
    index: Int,
    totalPeers: Int,
    peer: PeerConfig,
    canRemove: Boolean,
    onChange: (PeerConfig) -> Unit,
    onRemove: () -> Unit,
) {
    var allowedIpsInput by remember(peer.id) { mutableStateOf(peer.allowedIps.joinToString(", ")) }
    var keepaliveInput by remember(peer.id) { mutableStateOf(peer.persistentKeepalive?.takeIf { it > 0 }?.toString() ?: "") }

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (totalPeers > 1) {
                        stringResource(R.string.peer_header, index + 1)
                    } else {
                        stringResource(R.string.detail_section_peers)
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                if (canRemove) {
                    TextButton(onClick = onRemove) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete),
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_remove_peer),
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = peer.publicKey,
                onValueChange = { onChange(peer.copy(publicKey = it)) },
                label = { Text(stringResource(R.string.field_peer_public_key)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = peer.endpoint,
                onValueChange = { onChange(peer.copy(endpoint = it)) },
                label = { Text(stringResource(R.string.label_endpoint)) },
                placeholder = { Text(stringResource(R.string.field_endpoint_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = allowedIpsInput,
                onValueChange = {
                    allowedIpsInput = it
                    onChange(peer.copy(allowedIps = ConfigParser.splitCsv(it)))
                },
                label = { Text(stringResource(R.string.label_allowed_ips)) },
                placeholder = { Text(stringResource(R.string.field_allowed_ips_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            InlineCollapsibleSection(
                title = stringResource(R.string.editor_advanced_peer),
            ) {
                OutlinedTextField(
                    value = peer.presharedKey,
                    onValueChange = { onChange(peer.copy(presharedKey = it)) },
                    label = { Text(stringResource(R.string.field_preshared_key)) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    trailingIcon = {
                        IconButton(onClick = { onChange(peer.copy(presharedKey = WgQuicNative.generatePresharedKey())) }) {
                            Icon(Icons.Outlined.AutoFixHigh, stringResource(R.string.cd_generate_key))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = keepaliveInput,
                    onValueChange = { text ->
                        val digits = text.filter(Char::isDigit)
                        keepaliveInput = digits
                        onChange(peer.copy(persistentKeepalive = digits.toIntOrNull()))
                    },
                    label = { Text(stringResource(R.string.label_keepalive)) },
                    placeholder = { Text(stringResource(R.string.field_keepalive_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.label_fec_policy), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("latency", "balanced", "throughput").forEach { policy ->
                        FilterChip(
                            selected = peer.fecPolicy == policy,
                            onClick = { onChange(peer.copy(fecPolicy = policy)) },
                            label = { Text(policy, maxLines = 1, softWrap = false) },
                        )
                    }
                }
            }
        }
    }
}
