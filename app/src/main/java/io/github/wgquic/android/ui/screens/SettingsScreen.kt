package io.github.wgquic.android.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.wgquic.android.BuildConfig
import io.github.wgquic.android.R
import io.github.wgquic.android.data.ReleaseInfo
import io.github.wgquic.android.data.UpdateCheckResult
import io.github.wgquic.android.data.UpdateChecker
import io.github.wgquic.android.model.AppLanguage
import io.github.wgquic.android.model.AppSettings
import io.github.wgquic.android.model.ThemeMode
import io.github.wgquic.android.nativebridge.WgQuicNative
import io.github.wgquic.android.ui.components.CollapsibleCard
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit,
    onSetRestoreOnBoot: (Boolean) -> Unit,
    onSetDisableTunOffload: (Boolean) -> Unit,
    onSetVerboseLogging: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var checkingUpdate by remember { mutableStateOf(false) }
    var updateStatusText by remember { mutableStateOf<String?>(null) }
    var availableRelease by remember { mutableStateOf<ReleaseInfo?>(null) }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    fun runUpdateCheck() {
        if (checkingUpdate) return
        checkingUpdate = true
        updateStatusText = context.getString(R.string.about_checking_update)
        scope.launch {
            val result = UpdateChecker.checkForUpdate(BuildConfig.VERSION_NAME)
            checkingUpdate = false
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    updateStatusText = context.getString(R.string.about_update_available, result.release.tagName)
                    availableRelease = result.release
                }
                is UpdateCheckResult.UpToDate -> {
                    val msg = context.getString(R.string.about_up_to_date)
                    updateStatusText = msg
                    snackbarHostState.showSnackbar(msg)
                }
                UpdateCheckResult.NoRelease -> {
                    val msg = context.getString(R.string.about_no_release)
                    updateStatusText = msg
                    snackbarHostState.showSnackbar(msg)
                }
                is UpdateCheckResult.Error -> {
                    val msg = context.getString(R.string.about_update_failed)
                    updateStatusText = "$msg (${result.message})"
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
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
            // Tier 1: Appearance & Language
            item(key = "appearance_card") {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_section_appearance),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.setting_theme),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            val themeOptions = listOf(
                                ThemeMode.SYSTEM to R.string.theme_system,
                                ThemeMode.LIGHT to R.string.theme_light,
                                ThemeMode.DARK to R.string.theme_dark,
                            )
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                themeOptions.forEachIndexed { idx, (mode, labelRes) ->
                                    SegmentedButton(
                                        selected = settings.themeMode == mode,
                                        onClick = { onSetThemeMode(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(idx, themeOptions.size),
                                    ) {
                                        Text(
                                            text = stringResource(labelRes),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            ToggleSettingRow(
                                title = stringResource(R.string.setting_dynamic_color),
                                subtitle = stringResource(R.string.setting_dynamic_color_desc),
                                checked = settings.dynamicColor,
                                onCheckedChange = onSetDynamicColor,
                            )
                        }

                        HorizontalDivider()

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.setting_language),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            val langOptions = listOf(
                                AppLanguage.SYSTEM to R.string.lang_system,
                                AppLanguage.ENGLISH to R.string.lang_en,
                                AppLanguage.SIMPLIFIED_CHINESE to R.string.lang_zh,
                            )
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                langOptions.forEachIndexed { idx, (lang, labelRes) ->
                                    SegmentedButton(
                                        selected = settings.language == lang,
                                        onClick = { onSetLanguage(lang) },
                                        shape = SegmentedButtonDefaults.itemShape(idx, langOptions.size),
                                    ) {
                                        Text(
                                            text = stringResource(labelRes),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Tier 2: Connection behavior
            item(key = "connection_card") {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_section_connection),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        ToggleSettingRow(
                            title = stringResource(R.string.setting_auto_reconnect),
                            subtitle = stringResource(R.string.setting_auto_reconnect_desc),
                            checked = settings.autoReconnectOnNetworkChange,
                            onCheckedChange = onSetAutoReconnect,
                        )
                        HorizontalDivider()
                        ToggleSettingRow(
                            title = stringResource(R.string.setting_boot_start),
                            subtitle = stringResource(R.string.setting_boot_start_desc),
                            checked = settings.restoreOnBoot,
                            onCheckedChange = onSetRestoreOnBoot,
                        )
                    }
                }
            }

            // Tier 3 (Collapsible): Advanced engine / troubleshooting options
            item(key = "advanced_card") {
                CollapsibleCard(
                    title = stringResource(R.string.settings_section_advanced),
                ) {
                    ToggleSettingRow(
                        title = stringResource(R.string.setting_disable_tun_offload),
                        subtitle = stringResource(R.string.setting_disable_tun_offload_desc),
                        checked = settings.disableTunOffload,
                        onCheckedChange = onSetDisableTunOffload,
                    )
                    HorizontalDivider()
                    ToggleSettingRow(
                        title = stringResource(R.string.setting_debug_logging),
                        subtitle = stringResource(R.string.setting_debug_logging_desc),
                        checked = settings.verboseLogging,
                        onCheckedChange = onSetVerboseLogging,
                    )
                }
            }

            // Tier 4: About & Update Check
            item(key = "about_card") {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_section_about),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                        AboutInfoRow(stringResource(R.string.about_version), BuildConfig.VERSION_NAME)
                        AboutInfoRow(stringResource(R.string.about_native_engine), WgQuicNative.version())
                        AboutInfoRow(stringResource(R.string.about_license), "MIT")

                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !checkingUpdate, onClick = ::runUpdateCheck)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.about_check_update),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                if (!updateStatusText.isNullOrBlank()) {
                                    Text(
                                        text = updateStatusText!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (checkingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        AboutLinkRow(
                            title = stringResource(R.string.about_source_code),
                            subtitle = "BiDuang/wg-quic-android",
                            onClick = { openUrl(UpdateChecker.REPO_URL) },
                        )
                        AboutLinkRow(
                            title = stringResource(R.string.about_upstream_core),
                            subtitle = "RC-CHN/wg-quic",
                            onClick = { openUrl(UpdateChecker.UPSTREAM_URL) },
                        )
                    }
                }
            }
        }
    }

    availableRelease?.let { release ->
        AlertDialog(
            onDismissRequest = { availableRelease = null },
            title = { Text(stringResource(R.string.about_update_dialog_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = release.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (release.notes.isNotBlank()) {
                        Text(
                            text = release.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val url = release.apkDownloadUrl ?: release.pageUrl
                        availableRelease = null
                        openUrl(url)
                    }
                ) {
                    Text(
                        text = stringResource(R.string.about_update_download),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { availableRelease = null }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
        )
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AboutInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AboutLinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}
