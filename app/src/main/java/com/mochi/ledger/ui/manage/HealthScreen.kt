package com.mochi.ledger.ui.manage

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Finding(val title: String, val count: Int, val detail: String, val severe: Boolean = false)

@Composable
fun HealthScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val ledgerId by vm.selectedLedgerId.collectAsStateWithLifecycle()
    var findings by remember { mutableStateOf<List<Finding>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var scannedLedgerId by remember { mutableStateOf<String?>(null) }
    var scanGeneration by remember { mutableIntStateOf(0) }
    var scanJob by remember { mutableStateOf<Job?>(null) }

    fun scan() {
        val generation = scanGeneration + 1
        scanGeneration = generation
        scanJob?.cancel()
        val accountsSnapshot = accounts
        val categoriesSnapshot = categories
        scanJob = scope.launch {
            scanning = true
            scanError = null
            try {
                val accountIds = accountsSnapshot.map { it.account.id }
                val (entries, accountsWithMovements, invariantIssues) = coroutineScope {
                    val entriesTask = async { vm.allEntries() }
                    val movementsTask = async { vm.accountIdsWithMovements(accountIds) }
                    val invariantsTask = async(Dispatchers.IO) { vm.invariantIssues() }
                    Triple(entriesTask.await(), movementsTask.await(), invariantsTask.await())
                }
                val list = withContext(Dispatchers.Default) {
                    val categoryIds = categoriesSnapshot.map { it.id }.toSet()
                    val normalMissingCategory = entries.count { entry ->
                        entry.type in setOf(EntryType.EXPENSE, EntryType.INCOME) &&
                            (entry.categoryId == null || entry.categoryId !in categoryIds)
                    }
                    val future = entries.count { it.occurredAt > System.currentTimeMillis() + 86_400_000L }
                    val nonPositive = entries.count { it.amountMinor <= 0 }
                    val duplicateCount = entries.asSequence()
                        .mapNotNull { it.externalKey }
                        .groupingBy { it }
                        .eachCount()
                        .filterValues { it > 1 }
                        .values
                        .sum()
                    val emptyAccounts = accountsSnapshot.filter { row ->
                        row.balanceMinor == 0L && row.account.openingBalanceMinor == 0L &&
                            row.account.id !in accountsWithMovements
                    }.map { it.account.name }
                    buildList {
                        add(
                            Finding(
                                "未分类的普通收支",
                                normalMissingCategory,
                                if (normalMissingCategory > 0) "这些流水不进入分类统计，可在账单里补全分类" else "分类完整，无缺失项",
                                normalMissingCategory > 0,
                            ),
                        )
                        add(
                            Finding(
                                "未来日期流水",
                                future,
                                if (future > 0) "可能导入时间解析异常，请核对原账单时间" else "无超前日期记录",
                                future > 0,
                            ),
                        )
                        add(
                            Finding(
                                "金额异常（≤ 0）",
                                nonPositive,
                                if (nonPositive > 0) "正常流水不应为 0 或负值，请核对原账单" else "所有流水金额有效",
                                nonPositive > 0,
                            ),
                        )
                        add(
                            Finding(
                                "重复来源交易号",
                                duplicateCount,
                                if (duplicateCount > 0) "同交易号出现多次，可能存在重复导入或分拆" else "无重复导入交易号",
                                duplicateCount > 0,
                            ),
                        )
                        add(
                            Finding(
                                "闲置账户",
                                emptyAccounts.size,
                                if (emptyAccounts.isEmpty()) "无长期未动账的零余额账户" else emptyAccounts.joinToString("、") + " 尚无期初或流水",
                                false,
                            ),
                        )
                        add(
                            Finding(
                                "账单与账户关联",
                                invariantIssues.size,
                                if (invariantIssues.isEmpty()) "流水、账户、退款、标签、导入与分期关系完整"
                                else invariantIssues.joinToString("；") { "${it.first} ${it.second} 条" },
                                invariantIssues.isNotEmpty(),
                            ),
                        )
                    }
                }
                if (generation == scanGeneration) findings = list
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (generation == scanGeneration) {
                    scanError = failure.message ?: "检查失败，请重试"
                }
            } finally {
                if (generation == scanGeneration) scanning = false
            }
        }
    }

    LaunchedEffect(ledgerId, accounts.isNotEmpty(), categories.isNotEmpty()) {
        if (ledgerId != null && accounts.isNotEmpty() && categories.isNotEmpty() && scannedLedgerId != ledgerId) {
            withFrameNanos { }
            scannedLedgerId = ledgerId
            scan()
        }
    }

    val severeCount = findings.count { it.severe }
    val idleAccountsCount = findings.firstOrNull { it.title == "闲置账户" }?.count ?: 0

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "数据体检",
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "hero") {
                MochiCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (severeCount == 0) tones.pineSoft else tones.coralSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            MochiGlyph(
                                key = if (severeCount == 0) "check" else "heart-pulse",
                                tint = if (severeCount == 0) tones.pine else tones.coral,
                                modifier = Modifier.size(20.dp),
                                strokeWidthDp = 2f,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    scanning -> "正在检查账本数据…"
                                    findings.isEmpty() -> "准备就绪"
                                    severeCount == 0 -> "账本数据健康"
                                    else -> "发现 $severeCount 项待核对"
                                },
                                style = MochiType.section.copy(fontSize = 16.5.sp),
                                color = if (severeCount > 0) tones.coral else tones.ink,
                            )
                            Text(
                                "${accounts.size} 个账户 · ${categories.size} 个分类",
                                style = MochiType.note,
                                color = tones.muted,
                            )
                        }
                        MochiButton(
                            text = if (scanning) "扫描中…" else "重新检查",
                            onClick = { scan() },
                            primary = false,
                            enabled = !scanning,
                        )
                    }
                }
            }
            item(key = "summary") {
                ManageSummaryStrip(
                    metrics = listOf(
                        ManageMetric("检查项", "${findings.size}"),
                        ManageMetric("异常项", "$severeCount", highlight = severeCount > 0),
                        ManageMetric("闲置账户", "$idleAccountsCount"),
                    ),
                )
            }
            scanError?.let { message ->
                item(key = "scanError") {
                    Text("$message · 请点「重新检查」重试", style = MochiType.note, color = tones.coral)
                }
            }
            item(key = "findings") {
                SectionHead("检查明细", "只读检查，不自动修改数据")
                MochiCard {
                    findings.forEachIndexed { index, finding ->
                        if (index > 0) Hairline()
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (finding.severe) tones.coral else tones.pine),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    finding.title,
                                    style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                                    color = tones.ink,
                                )
                                Text(
                                    finding.detail,
                                    style = MochiType.note,
                                    color = tones.muted,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "${finding.count}",
                                style = MochiType.small.copy(
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = if (finding.severe) tones.coral else tones.pine,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (finding.severe) tones.coralSoft else tones.pineSoft)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
            item(key = "note") {
                Text(
                    "体检不会重建余额或删除流水；若需修复历史异常，建议先导出备份后再调整。",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
    }
}
