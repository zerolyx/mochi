package com.mochi.ledger.ui.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AppLockStore
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.MochiSettingRow
import com.mochi.ledger.ui.components.MochiSwitchRow
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone

@Composable
fun SettingsScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "3.0.0"
    }
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val showDecimals by vm.showDecimals.collectAsStateWithLifecycle()
    val isoDates by vm.isoDates.collectAsStateWithLifecycle()
    val maskAmounts by vm.maskAmounts.collectAsStateWithLifecycle()
    val appLock by vm.appLock.collectAsStateWithLifecycle()
    val monthStartDay by vm.monthStartDay.collectAsStateWithLifecycle()
    val weekStartMonday by vm.weekStartMonday.collectAsStateWithLifecycle()
    val defaultAccountId by vm.defaultAccountId.collectAsStateWithLifecycle()
    val continuousEntry by vm.continuousEntry.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()

    var showPinSetup by remember { mutableStateOf(false) }
    var showDisableLock by remember { mutableStateOf(false) }
    var showAccountPicker by remember { mutableStateOf(false) }
    var showMonthStartPicker by remember { mutableStateOf(false) }

    val activeAccounts = remember(accounts) { accounts.filter { !it.account.archived } }
    val defaultAccountLabel = remember(activeAccounts, defaultAccountId) {
        activeAccounts.firstOrNull { it.account.id == defaultAccountId }?.account?.name ?: "自动沿用上次"
    }
    val foodTone = categoryTone("cat-food", null, null, tones)
    val subTone = categoryTone("cat-sub", null, null, tones)

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "偏好设置",
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 36.dp),
        ) {
            item(key = "recording") {
                SectionHead("记账偏好")
                MochiCard {
                    MochiSettingRow(
                        title = "默认账户",
                        value = defaultAccountLabel,
                        glyph = "wallet",
                        glyphBg = tones.pineSoft,
                        glyphTint = tones.pine,
                        showDivider = true,
                        onClick = { showAccountPicker = true },
                    )
                    MochiSettingRow(
                        title = "每月起始日",
                        value = "每月 $monthStartDay 日",
                        glyph = "calendar",
                        glyphBg = foodTone.bg,
                        glyphTint = foodTone.fg,
                        showDivider = true,
                        onClick = { showMonthStartPicker = true },
                    )
                    Column(Modifier.padding(vertical = 12.dp)) {
                        Text("每周起始日", style = MochiType.body.copy(fontWeight = FontWeight.Medium), color = tones.ink)
                        Spacer(Modifier.height(8.dp))
                        MochiSegmentedControl(
                            options = listOf(true to "周一", false to "周日"),
                            selected = weekStartMonday,
                            onSelect = { vm.setWeekStartMonday(it) },
                        )
                    }
                    Hairline()
                    MochiSwitchRow(
                        title = "连续记账",
                        subtitle = "记完一笔后留在记账页继续记",
                        checked = continuousEntry,
                        onCheckedChange = { vm.setContinuousEntry(it) },
                    )
                }
            }

            item(key = "appearance") {
                SectionHead("外观与显示")
                MochiCard {
                    Text("外观主题", style = MochiType.body.copy(fontWeight = FontWeight.Medium), color = tones.ink)
                    Spacer(Modifier.height(8.dp))
                    MochiSegmentedControl(
                        options = listOf(
                            MochiViewModel.THEME_SYSTEM to "跟随系统",
                            MochiViewModel.THEME_LIGHT to "浅色",
                            MochiViewModel.THEME_DARK to "深色",
                        ),
                        selected = themeMode,
                        onSelect = { vm.setThemeMode(it) },
                    )
                    Spacer(Modifier.height(12.dp))
                    Hairline()
                    Spacer(Modifier.height(4.dp))
                    MochiSwitchRow(
                        title = "金额保留两位小数",
                        subtitle = "预览：${Money.formatMinor(123456)}",
                        checked = showDecimals,
                        onCheckedChange = { vm.setShowDecimals(it) },
                    )
                    Spacer(Modifier.height(4.dp))
                    Hairline()
                    Spacer(Modifier.height(12.dp))
                    Text("日期格式", style = MochiType.body.copy(fontWeight = FontWeight.Medium), color = tones.ink)
                    Spacer(Modifier.height(8.dp))
                    MochiSegmentedControl(
                        options = listOf(false to "11月28日", true to "2026-11-28"),
                        selected = isoDates,
                        onSelect = { vm.setIsoDates(it) },
                    )
                    Text(
                        if (isoDates) "示例：2026-11-02" else "示例：11月2日 · 今天/昨天",
                        style = MochiType.small,
                        color = tones.muted,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            item(key = "privacy") {
                SectionHead("安全与隐私")
                MochiCard {
                    MochiSwitchRow(
                        title = "隐藏金额",
                        subtitle = "开启后将界面金额显示为 ¥•••",
                        checked = maskAmounts,
                        onCheckedChange = { vm.setMaskAmounts(it) },
                    )
                    Spacer(Modifier.height(4.dp))
                    Hairline()
                    Spacer(Modifier.height(4.dp))
                    MochiSwitchRow(
                        title = "应用锁",
                        subtitle = "打开应用时验证 PIN，并隐藏任务切换预览",
                        checked = appLock,
                        onCheckedChange = { enabled ->
                            if (enabled) showPinSetup = true else showDisableLock = true
                        },
                    )
                    if (appLock) {
                        Spacer(Modifier.height(4.dp))
                        Hairline()
                        MochiSettingRow(
                            title = "修改 PIN",
                            glyph = "tune",
                            glyphBg = subTone.bg,
                            glyphTint = subTone.fg,
                            showDivider = false,
                            onClick = { showPinSetup = true },
                        )
                    }
                }
            }

            item(key = "about") {
                SectionHead("关于 Mochi")
                MochiCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tones.pineSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            MochiGlyph("book-open", tones.pine, Modifier.size(19.dp), strokeWidthDp = 1.8f)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Mochi 糯记", style = MochiType.title.copy(fontSize = 18.sp), color = tones.ink)
                            Text("本地优先个人财务账本", style = MochiType.note, color = tones.muted)
                        }
                        Text(
                            "v$appVersion",
                            style = MochiType.note.copy(fontWeight = FontWeight.Medium),
                            color = tones.pine,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(tones.pineSoft)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Hairline()
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "所有账本、账户及统计计算均在你的设备本地完成，不上传任何账户凭证。",
                        style = MochiType.small,
                        color = tones.muted,
                    )
                }
            }
        }
    }

    if (showAccountPicker) {
        val options = listOf<AccountEntity?>(null) + activeAccounts.map { it.account }
        ManagePickerDialog(
            title = "默认记账账户",
            subtitle = "新建账单时优先填入所选账户",
            items = options,
            emptyText = "暂无可用账户",
            onSelect = { account ->
                vm.setDefaultAccountId(account?.id)
                showAccountPicker = false
            },
            onDismiss = { showAccountPicker = false },
        ) { account ->
            val selected = account?.id == defaultAccountId
            if (account == null) {
                Box(
                    Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(tones.pineSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph("wallet", tones.pine, Modifier.size(15.dp), strokeWidthDp = 1.8f)
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "自动沿用上次",
                    style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (selected) tones.pine else tones.ink,
                    modifier = Modifier.weight(1f),
                )
            } else {
                AccountBrandIcon(account.name, account.type, account.subtype, tones.ink, Modifier.size(30.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    account.name,
                    style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (selected) tones.pine else tones.ink,
                    modifier = Modifier.weight(1f),
                )
            }
            if (selected) {
                MochiGlyph("check", tones.pine, Modifier.size(15.dp), strokeWidthDp = 2.1f)
            }
        }
    }

    if (showMonthStartPicker) {
        var pickedDay by remember(monthStartDay) { mutableStateOf(monthStartDay) }
        ManageEditorDialog(
            title = "每月起始日",
            subtitle = "用于按月统计账单周期起始日期",
            confirmLabel = "确定",
            onDismiss = { showMonthStartPicker = false },
            onConfirm = {
                vm.setMonthStartDay(pickedDay)
                showMonthStartPicker = false
            },
        ) {
            (1..28).chunked(7).forEach { weekDays ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    weekDays.forEach { day ->
                        val selected = day == pickedDay
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) tones.pine else tones.paper)
                                .border(
                                    0.8.dp,
                                    if (selected) tones.pine else tones.line.copy(alpha = 0.7f),
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable { pickedDay = day },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "$day",
                                style = MochiType.small.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = if (selected) tones.card else tones.ink,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPinSetup) {
        var pin by remember { mutableStateOf("") }
        var confirm by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        ManageEditorDialog(
            title = "设置应用锁 PIN",
            subtitle = "请输入 6–8 位数字密码",
            error = error,
            confirmLabel = "保存",
            onDismiss = { showPinSetup = false },
            onConfirm = {
                when {
                    pin.length !in 6..8 -> error = "PIN 需要 6–8 位数字"
                    pin != confirm -> error = "两次输入不一致"
                    else -> {
                        AppLockStore.setPin(context, pin)
                        vm.setAppLock(true)
                        vm.unlockSession()
                        showPinSetup = false
                    }
                }
            },
        ) {
            MochiTextField(
                value = pin,
                onValueChange = { pin = it.filter { c -> c.isDigit() }.take(8) },
                label = "6–8 位数字 PIN",
                keyboardType = KeyboardType.NumberPassword,
            )
            MochiTextField(
                value = confirm,
                onValueChange = { confirm = it.filter { c -> c.isDigit() }.take(8) },
                label = "再次输入",
                keyboardType = KeyboardType.NumberPassword,
            )
        }
    }

    if (showDisableLock) {
        MochiAlertDialog(
            title = "关闭应用锁？",
            text = "关闭应用锁会删除当前 PIN，之后打开 App 将直接进入主页。",
            confirmLabel = "关闭应用锁",
            danger = true,
            onConfirm = {
                showDisableLock = false
                vm.setAppLock(false)
                AppLockStore.clearPin(context)
            },
            onDismiss = { showDisableLock = false },
        )
    }
}
