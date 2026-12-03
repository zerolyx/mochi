package com.mochi.ledger.ui.manage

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
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import com.mochi.ledger.data.FileLimits
import com.mochi.ledger.data.backup.BackupPayload
import com.mochi.ledger.data.backup.LegacyImportReport
import com.mochi.ledger.data.backup.LocalBackupScheduler
import com.mochi.ledger.data.backup.RestoreResult
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf("export") }
    var lastExport by remember { mutableStateOf<BackupPayload?>(null) }
    var lastRestore by remember { mutableStateOf<RestoreResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<ByteArray?>(null) }
    var exportPassword by rememberSaveable { mutableStateOf("") }
    var exportPasswordConfirm by rememberSaveable { mutableStateOf("") }
    var exportPasswordError by remember { mutableStateOf<String?>(null) }
    var restorePassword by rememberSaveable { mutableStateOf("") }
    var legacyPassword by rememberSaveable { mutableStateOf("") }
    var pendingLegacy by remember { mutableStateOf<ByteArray?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<String?>(null) }
    var legacyReport by remember { mutableStateOf<LegacyImportReport?>(null) }
    var autoBackupSummary by remember(context) { mutableStateOf<String?>(null) }
    var autoBackupChecked by remember(context) { mutableStateOf(false) }
    LaunchedEffect(context) {
        withFrameNanos { }
        autoBackupSummary = withContext(Dispatchers.IO) {
            LocalBackupScheduler.latest(context)?.let {
                val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(it.lastModified()))
                "最近生成：$date · ${it.length() / 1024} KB"
            }
        }
        autoBackupChecked = true
    }
    var externalDir by remember {
        mutableStateOf(context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).getString("external_backup_tree", null))
    }
    var externalStatus by remember {
        mutableStateOf(context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).getString("external_backup_status", null))
    }

    fun writeExternalBackup(treeUri: Uri) {
        scope.launch {
            busy = true
            error = null
            runCatching {
                withContext(Dispatchers.IO) {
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
                        val final = tree.createFile("application/json", finalName) ?: error("无法创建最终备份文件")
                        context.contentResolver.openOutputStream(final.uri)?.use { it.write(bytes) }
                        temp.delete()
                    }
                    val backups = tree.listFiles()
                        .filter { it.isFile && it.name?.startsWith("mochi-backup-") == true }
                        .sortedByDescending { it.lastModified() }
                    backups.drop(3).forEach { it.delete() }
                    context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit()
                        .putString("external_backup_tree", treeUri.toString())
                        .putString(
                            "external_backup_status",
                            "最近成功：${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date())} · ${bytes.size / 1024} KB",
                        )
                        .commit()
                }
            }.onSuccess {
                externalDir = treeUri.toString()
                externalStatus = context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
                    .getString("external_backup_status", null)
            }.onFailure {
                error = it.message ?: "应用外备份失败"
                context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit()
                    .putString("external_backup_status", "最近失败：${it.message ?: "写入失败"}")
                    .commit()
                externalStatus = "最近失败：${it.message ?: "写入失败"}"
            }
            busy = false
        }
    }

    val pickBackupDir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        writeExternalBackup(uri)
    }

    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            error = null
            val password = exportPassword.takeIf { it.isNotBlank() }?.toCharArray()
            runCatching {
                withContext(Dispatchers.IO) {
                    val payload = vm.exportBackup(password)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.json.toByteArray(Charsets.UTF_8))
                    } ?: error("写不进这个文件")
                    payload
                }
            }.onSuccess { lastExport = it }
                .onFailure { error = it.message ?: "导出备份失败" }
            busy = false
        }
    }

    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            error = null
            runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use {
                        FileLimits.readAtMost(it, 32 * 1024 * 1024)
                    } ?: error("读不到备份文件")
                    val previewPassword = restorePassword.takeIf { it.isNotBlank() }?.toCharArray()
                    try {
                        bytes to describeBackup(bytes, previewPassword)
                    } finally {
                        previewPassword?.fill('\u0000')
                    }
                }
            }.onSuccess { (bytes, preview) ->
                if (bytes.size > 32 * 1024 * 1024) {
                    error = "备份超过 32 MiB，拒绝恢复"
                } else {
                    pendingRestore = bytes
                    pendingRestorePreview = preview
                }
            }.onFailure { error = it.message ?: "读取备份失败" }
            busy = false
        }
    }

    val openLegacy = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            error = null
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use {
                        FileLimits.readAtMost(it, 64 * 1024 * 1024)
                    } ?: error("读不到旧备份文件")
                }
            }.onSuccess { bytes ->
                if (bytes.size > 64 * 1024 * 1024) {
                    error = "旧备份超过 64 MiB，拒绝导入"
                } else {
                    pendingLegacy = bytes
                }
            }.onFailure { error = it.message ?: "读取旧备份失败" }
            busy = false
        }
    }

    val dateName = remember { SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA).format(Date()) }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "备份与恢复",
            onBack = onBack,
        )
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
                        selected = tab,
                        onSelect = { tab = it },
                    )
                }
            }
            if (tab == "export") {
                item(key = "export") {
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
                            onValueChange = {
                                exportPassword = it
                                exportPasswordError = null
                            },
                            label = "备份密码（留空导出明文）",
                            placeholder = "至少 8 位，建议独立密码",
                            keyboardType = KeyboardType.Password,
                            visualTransformation = PasswordVisualTransformation(),
                        )
                        if (exportPassword.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            MochiTextField(
                                value = exportPasswordConfirm,
                                onValueChange = {
                                    exportPasswordConfirm = it
                                    exportPasswordError = null
                                },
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
                                    exportPassword.isNotBlank() && exportPassword.length < 8 -> {
                                        exportPasswordError = "密码至少 8 位；丢失密码将无法解密"
                                    }
                                    exportPassword.isNotBlank() && exportPassword != exportPasswordConfirm -> {
                                        exportPasswordError = "两次输入的密码不一致"
                                    }
                                    else -> {
                                        exportPasswordError = null
                                        createDocument.launch("mochi-backup-$dateName.json")
                                    }
                                }
                            },
                            enabled = !busy,
                        )
                        lastExport?.let { exp ->
                            Text(
                                "已导出 ${exp.tableCount} 张表 / ${exp.rowCount} 行" +
                                    if (exp.encrypted) "（已加密）" else "（明文）",
                                style = MochiType.note,
                                color = tones.pine,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
                item(key = "localCopies") {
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
                                    autoBackupSummary ?: if (autoBackupChecked) "尚未生成，安装后约 15 分钟首次写入"
                                    else "正在读取备份状态…",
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
                                onClick = {
                                    if (externalDir != null) writeExternalBackup(Uri.parse(externalDir))
                                    else pickBackupDir.launch(null)
                                },
                                primary = externalDir == null,
                            )
                            if (externalDir != null) {
                                MochiButton("更换目录", { pickBackupDir.launch(null) }, primary = false)
                            }
                        }
                    }
                }
            } else {
                item(key = "restore") {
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
                            onValueChange = { restorePassword = it },
                            label = "备份密码（加密备份必填）",
                            placeholder = "明文备份可留空",
                            keyboardType = KeyboardType.Password,
                            visualTransformation = PasswordVisualTransformation(),
                        )
                        Spacer(Modifier.height(12.dp))
                        MochiButton(
                            text = if (busy) "处理中…" else "选择备份文件",
                            onClick = { openDocument.launch(arrayOf("application/json", "text/plain", "*/*")) },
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
                item(key = "legacy") {
                    SectionHead("从旧版 Mochi 导入", "校验通过后同样会替换本机所有账本")
                    MochiCard {
                        MochiTextField(
                            value = legacyPassword,
                            onValueChange = { legacyPassword = it },
                            label = "旧备份密码（加密备份必填）",
                            placeholder = "明文旧备份可留空",
                            keyboardType = KeyboardType.Password,
                            visualTransformation = PasswordVisualTransformation(),
                        )
                        Spacer(Modifier.height(12.dp))
                        MochiButton(
                            text = if (busy) "处理中…" else "选择旧版备份",
                            onClick = { openLegacy.launch(arrayOf("application/json", "text/plain", "*/*")) },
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
                            report.warnings.take(6).forEach { warning ->
                                Text("· $warning", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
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

    val restoreBytes = pendingRestore
    if (restoreBytes != null) {
        MochiAlertDialog(
            title = "替换本机所有账本？",
            text = "${pendingRestorePreview ?: "无法预览备份内容"}\n\n恢复将替换本机所有账本、流水、账户和预算。恢复失败时会自动回滚。",
            confirmLabel = "替换所有账本",
            danger = true,
            onConfirm = {
                pendingRestore = null
                scope.launch {
                    busy = true
                    vm.restoreBackup(
                        restoreBytes,
                        restorePassword.takeIf { it.isNotBlank() }?.toCharArray(),
                    )
                        .onSuccess { lastRestore = it }
                        .onFailure { error = it.message }
                    busy = false
                }
            },
            onDismiss = { pendingRestore = null },
        )
    }

    val legacyBytes = pendingLegacy
    if (legacyBytes != null) {
        MochiAlertDialog(
            title = "用旧版备份替换本机所有账本？",
            text = "先解密并校验旧版备份，再替换本机所有账本及关联数据。导入失败时会自动回滚。",
            confirmLabel = "替换所有账本",
            danger = true,
            onConfirm = {
                pendingLegacy = null
                scope.launch {
                    busy = true
                    error = null
                    vm.importLegacyBackup(
                        legacyBytes,
                        legacyPassword.takeIf { it.isNotBlank() }?.toCharArray(),
                    )
                        .onSuccess { legacyReport = it }
                        .onFailure { error = it.message }
                    busy = false
                }
            },
            onDismiss = { pendingLegacy = null },
        )
    }
}

private fun describeBackup(bytes: ByteArray, passphrase: CharArray?): String = runCatching {
    val root = JSONObject(String(bytes, Charsets.UTF_8))
    val encrypted = root.optBoolean("encrypted", false)
    val exportedAt = root.optLong("exportedAt", 0L)
    val whenText = if (exportedAt > 0) SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(exportedAt)) else "未知时间"
    if (encrypted) {
        val count = passphrase?.let { runCatching { com.mochi.ledger.data.backup.MochiBackup.encryptedLedgerCount(root, it) }.getOrNull() }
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
