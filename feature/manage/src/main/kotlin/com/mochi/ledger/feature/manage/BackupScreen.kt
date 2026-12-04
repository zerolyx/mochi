package com.mochi.ledger.feature.manage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.FileLimits
import com.mochi.ledger.data.backup.BackupPayload
import com.mochi.ledger.data.backup.LegacyImportReport
import com.mochi.ledger.data.backup.MochiBackup
import com.mochi.ledger.data.backup.RestoreResult
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private class BackupUiStatus(
    val tab: androidx.compose.runtime.MutableState<String>,
    val lastExport: androidx.compose.runtime.MutableState<BackupPayload?>,
    val lastRestore: androidx.compose.runtime.MutableState<RestoreResult?>,
    val error: androidx.compose.runtime.MutableState<String?>,
    val busy: androidx.compose.runtime.MutableState<Boolean>,
)

private class BackupPasswordState(
    val exportPassword: androidx.compose.runtime.MutableState<String>,
    val exportPasswordConfirm: androidx.compose.runtime.MutableState<String>,
    val exportPasswordError: androidx.compose.runtime.MutableState<String?>,
    val restorePassword: androidx.compose.runtime.MutableState<String>,
    val legacyPassword: androidx.compose.runtime.MutableState<String>,
)

private class BackupPendingState(
    val pendingRestore: androidx.compose.runtime.MutableState<ByteArray?>,
    val pendingRestorePreview: androidx.compose.runtime.MutableState<String?>,
    val pendingLegacy: androidx.compose.runtime.MutableState<ByteArray?>,
    val legacyReport: androidx.compose.runtime.MutableState<LegacyImportReport?>,
)

private class BackupScreenState(
    val status: BackupUiStatus,
    val passwords: BackupPasswordState,
    val pending: BackupPendingState,
) {
    val tab get() = status.tab
    val lastExport get() = status.lastExport
    val lastRestore get() = status.lastRestore
    val error get() = status.error
    val busy get() = status.busy
    val exportPassword get() = passwords.exportPassword
    val exportPasswordConfirm get() = passwords.exportPasswordConfirm
    val exportPasswordError get() = passwords.exportPasswordError
    val restorePassword get() = passwords.restorePassword
    val legacyPassword get() = passwords.legacyPassword
    val pendingRestore get() = pending.pendingRestore
    val pendingRestorePreview get() = pending.pendingRestorePreview
    val pendingLegacy get() = pending.pendingLegacy
    val legacyReport get() = pending.legacyReport
}

@Composable
private fun rememberBackupScreenState(): BackupScreenState {
    val tab = rememberSaveable { mutableStateOf("export") }
    val lastExport = remember { mutableStateOf<BackupPayload?>(null) }
    val lastRestore = remember { mutableStateOf<RestoreResult?>(null) }
    val error = remember { mutableStateOf<String?>(null) }
    val busy = remember { mutableStateOf(false) }
    val exportPassword = rememberSaveable { mutableStateOf("") }
    val exportPasswordConfirm = rememberSaveable { mutableStateOf("") }
    val exportPasswordError = remember { mutableStateOf<String?>(null) }
    val restorePassword = rememberSaveable { mutableStateOf("") }
    val legacyPassword = rememberSaveable { mutableStateOf("") }
    val pendingRestore = remember { mutableStateOf<ByteArray?>(null) }
    val pendingRestorePreview = remember { mutableStateOf<String?>(null) }
    val pendingLegacy = remember { mutableStateOf<ByteArray?>(null) }
    val legacyReport = remember { mutableStateOf<LegacyImportReport?>(null) }
    return remember {
        BackupScreenState(
            status = BackupUiStatus(tab, lastExport, lastRestore, error, busy),
            passwords = BackupPasswordState(
                exportPassword,
                exportPasswordConfirm,
                exportPasswordError,
                restorePassword,
                legacyPassword,
            ),
            pending = BackupPendingState(pendingRestore, pendingRestorePreview, pendingLegacy, legacyReport),
        )
    }
}

@Composable
fun BackupScreen(
    onBack: () -> Unit,
    vm: DataAndSettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = rememberBackupScreenState()
    var autoBackupSummary by remember(context) { mutableStateOf<String?>(null) }
    var autoBackupChecked by remember(context) { mutableStateOf(false) }

    LaunchedEffect(context) {
        withFrameNanos { }
        autoBackupSummary = loadAutoBackupSummary(context)
        autoBackupChecked = true
    }

    val externalDir by vm.externalBackupTree.collectAsStateWithLifecycle()
    val externalStatus by vm.externalBackupStatus.collectAsStateWithLifecycle()
    val pickBackupDir = rememberExternalDirLauncher(context, vm, state, scope)
    val createDocument = rememberExportDocumentLauncher(context, vm, state, scope)
    val openDocument = rememberOpenBackupLauncher(context, state, scope)
    val openLegacy = rememberOpenLegacyLauncher(context, state, scope)
    val dateName = remember { SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA).format(Date()) }

    BackupScreenBody(
        onBack = onBack,
        state = state,
        autoBackupSummary = autoBackupSummary,
        autoBackupChecked = autoBackupChecked,
        externalDir = externalDir,
        externalStatus = externalStatus,
        onExportClick = { createDocument.launch("mochi-backup-$dateName.json") },
        onBackupExternal = {
            if (externalDir != null) {
                launchExternalBackupWrite(context, vm, state, scope, Uri.parse(externalDir))
            } else {
                pickBackupDir.launch(null)
            }
        },
        onChangeExternalDir = { pickBackupDir.launch(null) },
        onPickRestoreFile = { openDocument.launch(arrayOf("application/json", "text/plain", "*/*")) },
        onPickLegacyFile = { openLegacy.launch(arrayOf("application/json", "text/plain", "*/*")) },
    )

    BackupConfirmationDialogs(
        pendingRestore = state.pendingRestore.value,
        pendingRestorePreview = state.pendingRestorePreview.value,
        pendingLegacy = state.pendingLegacy.value,
        onConfirmRestore = { bytes ->
            state.pendingRestore.value = null
            scope.launch {
                state.busy.value = true
                vm.restoreBackup(bytes, state.restorePassword.value.takeIf { it.isNotBlank() }?.toCharArray())
                    .onSuccess { state.lastRestore.value = it }
                    .onFailure { state.error.value = it.message }
                state.busy.value = false
            }
        },
        onDismissRestore = { state.pendingRestore.value = null },
        onConfirmLegacy = { bytes ->
            state.pendingLegacy.value = null
            scope.launch {
                state.busy.value = true
                state.error.value = null
                vm.importLegacyBackup(bytes, state.legacyPassword.value.takeIf { it.isNotBlank() }?.toCharArray())
                    .onSuccess { state.legacyReport.value = it }
                    .onFailure { state.error.value = it.message }
                state.busy.value = false
            }
        },
        onDismissLegacy = { state.pendingLegacy.value = null },
    )
}

private suspend fun loadAutoBackupSummary(context: Context): String? = withContext(Dispatchers.IO) {
    File(context.filesDir, "backups")
        .listFiles()
        ?.filter { it.isFile && it.name.startsWith("mochi-auto-") }
        ?.maxByOrNull { it.lastModified() }
        ?.let {
            val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(it.lastModified()))
            "最近生成：$date · ${it.length() / 1024} KB"
        }
}

private fun launchExternalBackupWrite(
    context: Context,
    vm: DataAndSettingsViewModel,
    state: BackupScreenState,
    scope: kotlinx.coroutines.CoroutineScope,
    treeUri: Uri,
) {
    scope.launch {
        state.busy.value = true
        state.error.value = null
        writeExternalBackupFile(context, vm, treeUri, state.exportPassword.value)
            .onFailure { failure ->
                state.error.value = failure.message ?: "应用外备份失败"
                vm.setExternalBackupStatus("最近失败：${failure.message ?: "写入失败"}")
            }
        state.busy.value = false
    }
}

@Composable
private fun rememberExternalDirLauncher(
    context: Context,
    vm: DataAndSettingsViewModel,
    state: BackupScreenState,
    scope: kotlinx.coroutines.CoroutineScope,
) = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
    uri ?: return@rememberLauncherForActivityResult
    runCatching {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(uri, flags)
    }
    launchExternalBackupWrite(context, vm, state, scope, uri)
}

@Composable
private fun rememberExportDocumentLauncher(
    context: Context,
    vm: DataAndSettingsViewModel,
    state: BackupScreenState,
    scope: kotlinx.coroutines.CoroutineScope,
) = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
    uri ?: return@rememberLauncherForActivityResult
    scope.launch {
        state.busy.value = true
        state.error.value = null
        exportToDocument(context, vm, uri, state.exportPassword.value)
            .onSuccess { state.lastExport.value = it }
            .onFailure { state.error.value = it.message ?: "导出备份失败" }
        state.busy.value = false
    }
}

@Composable
private fun rememberOpenBackupLauncher(
    context: Context,
    state: BackupScreenState,
    scope: kotlinx.coroutines.CoroutineScope,
) = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    uri ?: return@rememberLauncherForActivityResult
    scope.launch {
        state.busy.value = true
        state.error.value = null
        readBackupPreview(context, uri, state.restorePassword.value)
            .onSuccess { (bytes, preview) ->
                if (bytes.size > MAX_RESTORE_BYTES) {
                    state.error.value = "备份超过 32 MiB，拒绝恢复"
                } else {
                    state.pendingRestore.value = bytes
                    state.pendingRestorePreview.value = preview
                }
            }
            .onFailure { state.error.value = it.message ?: "读取备份失败" }
        state.busy.value = false
    }
}

@Composable
private fun rememberOpenLegacyLauncher(
    context: Context,
    state: BackupScreenState,
    scope: kotlinx.coroutines.CoroutineScope,
) = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    uri ?: return@rememberLauncherForActivityResult
    scope.launch {
        state.busy.value = true
        state.error.value = null
        readLegacyBackupBytes(context, uri)
            .onSuccess { bytes ->
                if (bytes.size > MAX_LEGACY_BYTES) state.error.value = "旧备份超过 64 MiB，拒绝导入"
                else state.pendingLegacy.value = bytes
            }
            .onFailure { state.error.value = it.message ?: "读取旧备份失败" }
        state.busy.value = false
    }
}

@Composable
private fun BackupScreenBody(
    onBack: () -> Unit,
    state: BackupScreenState,
    autoBackupSummary: String?,
    autoBackupChecked: Boolean,
    externalDir: String?,
    externalStatus: String?,
    onExportClick: () -> Unit,
    onBackupExternal: () -> Unit,
    onChangeExternalDir: () -> Unit,
    onPickRestoreFile: () -> Unit,
    onPickLegacyFile: () -> Unit,
) {
    val tones = LocalTones.current
    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(title = "备份与恢复", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ManageSummaryStrip(
                        metrics = listOf(
                            ManageMetric(
                                "自动备份",
                                when {
                                    autoBackupSummary != null -> "已就绪"
                                    autoBackupChecked -> "待生成"
                                    else -> "读取中"
                                },
                                highlight = autoBackupSummary != null,
                            ),
                            ManageMetric("目录副本", if (externalDir != null) "已绑定" else "未绑定", highlight = externalDir != null),
                        ),
                    )
                    MochiSegmentedControl(
                        options = listOf("export" to "备份导出", "restore" to "恢复与迁移"),
                        selected = state.tab.value,
                        onSelect = { state.tab.value = it },
                    )
                }
            }
            if (state.tab.value == "export") {
                item(key = "export") {
                    BackupManualExportCard(
                        exportPassword = state.exportPassword.value,
                        exportPasswordConfirm = state.exportPasswordConfirm.value,
                        exportPasswordError = state.exportPasswordError.value,
                        busy = state.busy.value,
                        lastExport = state.lastExport.value,
                        onPasswordChange = { state.exportPassword.value = it; state.exportPasswordError.value = null },
                        onConfirmChange = { state.exportPasswordConfirm.value = it; state.exportPasswordError.value = null },
                        onPasswordError = { state.exportPasswordError.value = it },
                        onExportClick = onExportClick,
                    )
                }
                item(key = "localCopies") {
                    BackupLocalCopiesCard(
                        autoBackupSummary = autoBackupSummary,
                        autoBackupChecked = autoBackupChecked,
                        externalDir = externalDir,
                        externalStatus = externalStatus,
                        onBackupExternal = onBackupExternal,
                        onChangeExternalDir = onChangeExternalDir,
                    )
                }
            } else {
                item(key = "restore") {
                    BackupRestoreCard(
                        restorePassword = state.restorePassword.value,
                        busy = state.busy.value,
                        lastRestore = state.lastRestore.value,
                        error = state.error.value,
                        onPasswordChange = { state.restorePassword.value = it },
                        onPickFile = onPickRestoreFile,
                    )
                }
                item(key = "legacy") {
                    BackupLegacyImportCard(
                        legacyPassword = state.legacyPassword.value,
                        busy = state.busy.value,
                        legacyReport = state.legacyReport.value,
                        onPasswordChange = { state.legacyPassword.value = it },
                        onPickFile = onPickLegacyFile,
                    )
                }
            }
            item(key = "footnote") {
                Text(
                    "所有备份均在本机生成与校验，不上传任何云端服务器。",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun BackupManualExportCard(
    exportPassword: String,
    exportPasswordConfirm: String,
    exportPasswordError: String?,
    busy: Boolean,
    lastExport: BackupPayload?,
    onPasswordChange: (String) -> Unit,
    onConfirmChange: (String) -> Unit,
    onPasswordError: (String?) -> Unit,
    onExportClick: () -> Unit,
) {
    val tones = LocalTones.current
    SectionHead("手动导出", "包含账本、流水、账户、预算与导入审计")
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(tones.pineSoft),
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph("upload", tones.pine, Modifier.size(18.dp), strokeWidthDp = 1.8f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("导出整库 JSON", style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
                Text("为备份设置密码后，恢复时也需要输入该密码", style = MochiType.note, color = tones.muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        MochiTextField(
            value = exportPassword,
            onValueChange = onPasswordChange,
            label = "备份密码（留空导出明文）",
            placeholder = "至少 8 位，建议独立密码",
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation(),
        )
        if (exportPassword.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            MochiTextField(
                value = exportPasswordConfirm,
                onValueChange = onConfirmChange,
                label = "确认密码",
                placeholder = "两次输入保持一致",
                keyboardType = KeyboardType.Password,
                visualTransformation = PasswordVisualTransformation(),
            )
        }
        exportPasswordError?.let {
            Text(it, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (exportPassword.isBlank()) "本次导出不加密" else "本次导出将使用密码加密",
            style = MochiType.note,
            color = tones.inkSoft,
        )
        Spacer(Modifier.height(8.dp))
        MochiButton(
            text = if (busy) "处理中…" else "导出整库 JSON",
            onClick = {
                when {
                    exportPassword.isNotBlank() && exportPassword.length < MIN_BACKUP_PASSWORD_LENGTH ->
                        onPasswordError("密码至少 8 位；丢失密码将无法解密")
                    exportPassword.isNotBlank() && exportPassword != exportPasswordConfirm ->
                        onPasswordError("两次输入的密码不一致")
                    else -> {
                        onPasswordError(null)
                        onExportClick()
                    }
                }
            },
            enabled = !busy,
        )
        lastExport?.let { exp ->
            val modeSuffix = if (exp.encrypted) "（已加密）" else "（明文）"
            Text(
                "已导出 ${exp.tableCount} 张表 / ${exp.rowCount} 行$modeSuffix",
                style = MochiType.note,
                color = tones.pine,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun BackupLocalCopiesCard(
    autoBackupSummary: String?,
    autoBackupChecked: Boolean,
    externalDir: String?,
    externalStatus: String?,
    onBackupExternal: () -> Unit,
    onChangeExternalDir: () -> Unit,
) {
    val tones = LocalTones.current
    val context = LocalContext.current
    SectionHead("自动备份与目录副本", "各自保留最近 3 份")
    MochiCard {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tones.soft),
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph("file", tones.inkSoft, Modifier.size(17.dp), strokeWidthDp = 1.8f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("每日应用内自动备份", style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
                Text(
                    autoBackupSummary
                        ?: if (autoBackupChecked) "尚未生成，安装后约 15 分钟首次写入" else "正在读取备份状态…",
                    style = MochiType.note,
                    color = if (autoBackupSummary != null) tones.pine else tones.muted,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    "默认使用本机密钥 AES-GCM 加密保存；换机迁移请使用上方手动导出并设置密码",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Hairline()
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tones.pineSoft),
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph("folder", tones.pine, Modifier.size(17.dp), strokeWidthDp = 1.8f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("应用外目录副本", style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
                Text(
                    externalDir?.let { uri ->
                        "目录：${DocumentFile.fromTreeUri(context, Uri.parse(uri))?.name ?: uri}"
                    } ?: "尚未绑定外部文件夹",
                    style = MochiType.note,
                    color = if (externalDir != null) tones.pine else tones.muted,
                    modifier = Modifier.padding(top = 2.dp),
                )
                externalStatus?.let {
                    Text(it, style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MochiButton(
                text = if (externalDir == null) "选择目录并备份" else "备份到所选目录",
                onClick = onBackupExternal,
                primary = externalDir == null,
            )
            if (externalDir != null) {
                MochiButton("更换目录", onChangeExternalDir, primary = false)
            }
        }
    }
}

@Composable
private fun BackupRestoreCard(
    restorePassword: String,
    busy: Boolean,
    lastRestore: RestoreResult?,
    error: String?,
    onPasswordChange: (String) -> Unit,
    onPickFile: () -> Unit,
) {
    val tones = LocalTones.current
    SectionHead("恢复本地备份", "校验通过后替换本机所有账本及关联数据")
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(tones.pineSoft),
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph("download", tones.pine, Modifier.size(18.dp), strokeWidthDp = 1.8f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("从 Mochi 备份恢复", style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
                Text("失败时自动回滚，不会损坏现有数据", style = MochiType.note, color = tones.muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        MochiTextField(
            value = restorePassword,
            onValueChange = onPasswordChange,
            label = "备份密码（加密备份必填）",
            placeholder = "明文备份可留空",
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation(),
        )
        Spacer(Modifier.height(12.dp))
        MochiButton(
            text = if (busy) "处理中…" else "选择备份文件",
            onClick = onPickFile,
            primary = false,
            enabled = !busy,
        )
        lastRestore?.let { res ->
            Text(
                "已恢复 ${res.tableCount} 张表 / ${res.rowCount} 行",
                style = MochiType.note,
                color = tones.pine,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        error?.let {
            Text(it, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun BackupLegacyImportCard(
    legacyPassword: String,
    busy: Boolean,
    legacyReport: LegacyImportReport?,
    onPasswordChange: (String) -> Unit,
    onPickFile: () -> Unit,
) {
    val tones = LocalTones.current
    SectionHead("从旧版 Mochi 导入", "校验通过后同样会替换本机所有账本")
    MochiCard {
        MochiTextField(
            value = legacyPassword,
            onValueChange = onPasswordChange,
            label = "旧备份密码（加密备份必填）",
            placeholder = "明文旧备份可留空",
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation(),
        )
        Spacer(Modifier.height(12.dp))
        MochiButton(
            text = if (busy) "处理中…" else "选择旧版备份",
            onClick = onPickFile,
            primary = false,
            enabled = !busy,
        )
        legacyReport?.let { report ->
            Text(
                "已导入旧版备份：共 ${report.tableCounts.values.sum()} 条记录",
                style = MochiType.note,
                color = tones.pine,
                modifier = Modifier.padding(top = 8.dp),
            )
            report.warnings.take(MAX_LEGACY_WARNINGS).forEach { warning ->
                Text("· $warning", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun BackupConfirmationDialogs(
    pendingRestore: ByteArray?,
    pendingRestorePreview: String?,
    pendingLegacy: ByteArray?,
    onConfirmRestore: (ByteArray) -> Unit,
    onDismissRestore: () -> Unit,
    onConfirmLegacy: (ByteArray) -> Unit,
    onDismissLegacy: () -> Unit,
) {
    if (pendingRestore != null) {
        MochiAlertDialog(
            title = "替换本机所有账本？",
            text = "${pendingRestorePreview ?: "无法预览备份内容"}\n\n恢复将替换本机所有账本、流水、账户和预算。恢复失败时会自动回滚。",
            confirmLabel = "替换所有账本",
            danger = true,
            onConfirm = { onConfirmRestore(pendingRestore) },
            onDismiss = onDismissRestore,
        )
    }
    if (pendingLegacy != null) {
        MochiAlertDialog(
            title = "用旧版备份替换本机所有账本？",
            text = "先解密并校验旧版备份，再替换本机所有账本及关联数据。导入失败时会自动回滚。",
            confirmLabel = "替换所有账本",
            danger = true,
            onConfirm = { onConfirmLegacy(pendingLegacy) },
            onDismiss = onDismissLegacy,
        )
    }
}

private suspend fun writeExternalBackupFile(
    context: Context,
    vm: DataAndSettingsViewModel,
    treeUri: Uri,
    exportPassword: String,
): Result<Unit> = suspendRunCatching {
    val statusText = withContext(Dispatchers.IO) {
        val tree = DocumentFile.fromTreeUri(context, treeUri) ?: error("目录不可用")
        val payload = vm.exportBackup(exportPassword.takeIf { it.isNotBlank() }?.toCharArray())
        val bytes = payload.json.toByteArray(Charsets.UTF_8)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date())
        val temp = tree.createFile("application/json", "mochi-$stamp.tmp") ?: error("无法创建临时备份文件")
        context.contentResolver.openOutputStream(temp.uri)?.use { it.write(bytes) } ?: error("写入临时备份失败")
        val readBack = context.contentResolver.openInputStream(temp.uri)?.use { it.readBytes() }
        require(readBack != null && readBack.contentEquals(bytes)) { "备份回读校验失败" }
        val finalName = "mochi-backup-$stamp.json"
        if (!temp.renameTo(finalName)) {
            val finalFile = tree.createFile("application/json", finalName) ?: error("无法创建最终备份文件")
            context.contentResolver.openOutputStream(finalFile.uri)?.use { it.write(bytes) }
            temp.delete()
        }
        val backups = tree.listFiles()
            .filter { it.isFile && it.name?.startsWith("mochi-backup-") == true }
            .sortedByDescending { it.lastModified() }
        backups.drop(MAX_LOCAL_BACKUPS).forEach { it.delete() }
        val whenText = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date())
        "最近成功：$whenText · ${bytes.size / 1024} KB"
    }
    vm.updateExternalBackupResult(treeUri.toString(), statusText)
}

private suspend fun exportToDocument(
    context: Context,
    vm: DataAndSettingsViewModel,
    uri: Uri,
    exportPassword: String,
): Result<BackupPayload> = suspendRunCatching {
    val password = exportPassword.takeIf { it.isNotBlank() }?.toCharArray()
    withContext(Dispatchers.IO) {
        val payload = vm.exportBackup(password)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(payload.json.toByteArray(Charsets.UTF_8))
        } ?: error("写不进这个文件")
        payload
    }
}

private suspend fun readBackupPreview(
    context: Context,
    uri: Uri,
    restorePassword: String,
): Result<Pair<ByteArray, String>> = suspendRunCatching {
    withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use {
            FileLimits.readAtMost(it, MAX_RESTORE_BYTES)
        } ?: error("读不到备份文件")
        val previewPassword = restorePassword.takeIf { it.isNotBlank() }?.toCharArray()
        try {
            bytes to describeBackup(bytes, previewPassword)
        } finally {
            previewPassword?.fill('\u0000')
        }
    }
}

private suspend fun readLegacyBackupBytes(
    context: Context,
    uri: Uri,
): Result<ByteArray> = suspendRunCatching {
    withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use {
            FileLimits.readAtMost(it, MAX_LEGACY_BYTES)
        } ?: error("读不到旧备份文件")
    }
}

private fun describeBackup(bytes: ByteArray, passphrase: CharArray?): String = runCatching {
    val root = JSONObject(String(bytes, Charsets.UTF_8))
    val encrypted = root.optBoolean("encrypted", false)
    val exportedAt = root.optLong("exportedAt", 0L)
    val whenText = if (exportedAt > 0) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(exportedAt))
    } else {
        "未知时间"
    }
    if (encrypted) {
        val count = passphrase?.let { runCatching { MochiBackup.encryptedLedgerCount(root, it) }.getOrNull() }
        val details = count?.let { "包含 $it 个账本" }
            ?: if (passphrase == null) "输入密码后可预览账本数量" else "无法读取账本数量，请核对备份密码"
        "加密备份 · $whenText\n$details"
    } else {
        val tables = root.optJSONObject("tables")
        val rows = tables?.keys()?.asSequence()?.sumOf { key -> tables.optJSONArray(key)?.length() ?: 0 } ?: 0
        val ledgerCount = tables?.optJSONArray("ledger")?.length()
        val ledgerText = ledgerCount?.let { "包含 $it 个账本" } ?: "账本数量未知"
        "明文备份 · $whenText\n$ledgerText · $rows 条数据"
    }
}.getOrDefault("无法解析备份文件")

private const val MAX_RESTORE_BYTES = 32 * 1024 * 1024
private const val MAX_LEGACY_BYTES = 64 * 1024 * 1024
private const val MIN_BACKUP_PASSWORD_LENGTH = 8
private const val MAX_LOCAL_BACKUPS = 3
private const val MAX_LEGACY_WARNINGS = 6
