package com.example.ui.screens.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppControlSort
import com.example.data.FormatUtils
import com.example.data.InstalledAppInfo
import com.example.ui.components.AppIconThumbnail
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppControlScreen(
    apps: List<InstalledAppInfo>,
    isLoading: Boolean,
    shizukuReady: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLaunchApp: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onForceStop: (String) -> Unit,
    onClearCache: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }
    val palette = LocalSenseiPalette.current
    var search by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var sortOption by remember { mutableStateOf(AppControlSort.SIZE_DESC) }
    var sortMenu by remember { mutableStateOf(false) }
    var selectedApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var pendingUninstall by remember { mutableStateOf<InstalledAppInfo?>(null) }

    val filtered = remember(apps, search, showSystem, sortOption) {
        val q = search.trim().lowercase()
        val base = apps.filter { app ->
            (showSystem || !app.isSystemApp) &&
                (q.isEmpty() || app.appLabel.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }
        when (sortOption) {
            AppControlSort.SIZE_DESC -> base.sortedByDescending { it.totalBytes }
            AppControlSort.CACHE_DESC -> base.sortedByDescending { it.cacheBytes }
            AppControlSort.NAME_ASC -> base.sortedBy { it.appLabel.lowercase() }
            AppControlSort.UPDATED_DESC -> base.sortedByDescending { it.lastUpdatedMillis }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ToolTopBar(
            title = stringResource(R.string.tool_app_control),
            subtitle = stringResource(
                R.string.app_control_subtitle_fmt,
                filtered.size,
                FormatUtils.formatBytes(filtered.sumOf { it.totalBytes }),
            ),
            isBusy = isLoading,
            onBack = onBack,
            onScan = onRefresh,
        )
        if (isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier
                    .weight(1f)
                    .testTag("app_control_search"),
                placeholder = { Text(stringResource(R.string.search_apps_hint)) },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_clear_search),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = palette.hairline,
                ),
            )
            Box {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                    onClick = { sortMenu = true },
                    modifier = Modifier.heightIn(min = 52.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = stringResource(R.string.action_sort),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    AppControlSort.entries.forEach { opt ->
                        DropdownMenuItem(
                            text = { Text(opt.label) },
                            leadingIcon = {
                                if (opt == sortOption) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            onClick = {
                                sortOption = opt
                                sortMenu = false
                            },
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = !showSystem,
                onClick = { showSystem = false },
                label = {
                    Text(
                        stringResource(
                            R.string.app_control_user_apps_fmt,
                            apps.count { !it.isSystemApp },
                        ),
                    )
                },
            )
            FilterChip(
                selected = showSystem,
                onClick = { showSystem = true },
                label = {
                    Text(stringResource(R.string.app_control_include_system_fmt, apps.size))
                },
            )
        }

        if (!shizukuReady) {
            Text(
                text = stringResource(R.string.app_control_visibility_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(filtered, key = { it.packageName }) { app ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedApp = app }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIconThumbnail(packageName = app.packageName, size = 42.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            app.appLabel,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "v${app.versionName} · ${app.packageName}",
                            style = MonoDataSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = FormatUtils.formatBytes(app.totalBytes),
                            style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                        if (app.cacheBytes > 0L) {
                            Text(
                                text = stringResource(
                                    R.string.app_control_cache_fmt,
                                    FormatUtils.formatBytes(app.cacheBytes),
                                ),
                                style = MonoDataSmall,
                                color = palette.apps,
                            )
                        }
                    }
                }
                HorizontalDivider(
                    color = palette.hairline.copy(alpha = 0.4f),
                    modifier = Modifier.padding(start = 70.dp),
                )
            }
        }
    }

    selectedApp?.let { app ->
        AppDetailBottomSheet(
            app = app,
            shizukuReady = shizukuReady,
            onDismiss = { selectedApp = null },
            onLaunchApp = onLaunchApp,
            onOpenAppInfo = onOpenAppInfo,
            onForceStop = onForceStop,
            onClearCache = onClearCache,
            onUninstallClick = { target ->
                if (shizukuReady) {
                    pendingUninstall = target
                } else {
                    onUninstallApp(target.packageName)
                }
                selectedApp = null
            },
        )
    }

    pendingUninstall?.let { app ->
        AppUninstallConfirmDialog(
            app = app,
            onConfirm = {
                onUninstallApp(app.packageName)
                pendingUninstall = null
            },
            onDismiss = { pendingUninstall = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailBottomSheet(
    app: InstalledAppInfo,
    shizukuReady: Boolean,
    onDismiss: () -> Unit,
    onLaunchApp: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onForceStop: (String) -> Unit,
    onClearCache: (String) -> Unit,
    onUninstallClick: (InstalledAppInfo) -> Unit,
) {
    val palette = LocalSenseiPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconThumbnail(packageName = app.packageName, size = 48.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(app.appLabel, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${app.packageName} · v${app.versionName}",
                        style = MonoDataSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = palette.cardElevated,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AppStatLine(
                        stringResource(R.string.app_stat_code),
                        FormatUtils.formatBytes(app.codeBytes),
                    )
                    AppStatLine(
                        stringResource(R.string.app_stat_data),
                        FormatUtils.formatBytes(app.dataBytes),
                    )
                    AppStatLine(
                        stringResource(R.string.app_stat_cache),
                        FormatUtils.formatBytes(app.cacheBytes),
                    )
                    AppStatLine(
                        stringResource(R.string.app_stat_total),
                        FormatUtils.formatBytes(app.totalBytes),
                    )
                    AppStatLine(
                        stringResource(R.string.app_stat_updated),
                        FormatUtils.formatDate(app.lastUpdatedMillis),
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (app.isLaunchable) {
                    Button(
                        onClick = {
                            onLaunchApp(app.packageName)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_launch))
                    }
                }
                OutlinedButton(
                    onClick = {
                        onOpenAppInfo(app.packageName)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_app_info))
                }
            }
            if (shizukuReady) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            onForceStop(app.packageName)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            Icons.Rounded.StopCircle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_force_stop))
                    }
                    OutlinedButton(
                        onClick = {
                            onClearCache(app.packageName)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_clear_cache))
                    }
                }
            }
            if (!app.isSystemApp) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { onUninstallClick(app) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_uninstall))
                }
            }
        }
    }
}

@Composable
fun AppUninstallConfirmDialog(
    app: InstalledAppInfo,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_uninstall_title, app.appLabel)) },
        text = { Text(stringResource(R.string.app_uninstall_body, app.packageName)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    stringResource(R.string.action_uninstall),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
