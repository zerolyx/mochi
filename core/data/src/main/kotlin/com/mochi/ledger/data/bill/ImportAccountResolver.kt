package com.mochi.ledger.data.bill

import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportStatus

internal object ImportAccountResolver {
    private val fourDigitsRegex = Regex("""\d{4}""")
    private val transferToSmallChangeRegex = Regex("""转入零钱通[-—]来自(.+)""")
    private val transferFromSmallChangeRegex = Regex("""零钱通转出[-—]到(.+)""")

    fun resolveRowAccounts(
        type: String,
        rawType: String,
        channelText: String,
        merchant: String,
        activeAccounts: List<AccountEntity>,
        counterChannelText: String = "",
        note: String = "",
        sourcePlatform: String = "",
    ): Pair<String?, String?> {
        if (activeAccounts.isEmpty()) return null to null
        val cleanChannel = ImportPlanner.primaryFundingChannel(channelText)
        if (type == EntryType.TRANSFER) {
            return resolveTransferAccounts(
                rawType = rawType,
                cleanChannel = cleanChannel,
                merchant = merchant,
                activeAccounts = activeAccounts,
                counterChannelText = counterChannelText,
                note = note,
                sourcePlatform = sourcePlatform,
            )
        }
        if (type == EntryType.LOAN_REPAY && counterChannelText.isNotBlank()) {
            return pairDistinctAccounts(cleanChannel, counterChannelText, activeAccounts, sourcePlatform)
        }
        if (type in setOf(EntryType.LOAN_OUT, EntryType.LOAN_IN, EntryType.LOAN_REPAY)) {
            return null to null
        }
        return matchAccountId(channelText, activeAccounts, sourcePlatform) to null
    }

    private fun resolveTransferAccounts(
        rawType: String,
        cleanChannel: String,
        merchant: String,
        activeAccounts: List<AccountEntity>,
        counterChannelText: String,
        note: String,
        sourcePlatform: String,
    ): Pair<String?, String?> {
        val fromSmallIn = transferToSmallChangeRegex.find(rawType)
        val toSmallOut = transferFromSmallChangeRegex.find(rawType)
        val defaultWallet = if (sourcePlatform == "alipay") "支付宝" else "零钱"
        val (fromChannel, toChannel) = when {
            fromSmallIn != null -> fromSmallIn.groupValues[1].trim() to "零钱通"
            toSmallOut != null -> "零钱通" to toSmallOut.groupValues[1].trim()
            rawType.contains("提现") || note.contains("提现") -> cleanChannel.ifBlank { defaultWallet } to
                if (merchant.contains("银行") || merchant.contains("卡")) merchant else "银行卡"
            rawType.contains("充值") || note.contains("充值") -> cleanChannel.ifBlank { "银行卡" } to defaultWallet
            counterChannelText.isNotBlank() -> cleanChannel to counterChannelText
            else -> return null to null
        }
        return pairDistinctAccounts(fromChannel, toChannel, activeAccounts, sourcePlatform)
    }

    private fun pairDistinctAccounts(
        fromChannel: String,
        toChannel: String,
        activeAccounts: List<AccountEntity>,
        sourcePlatform: String,
    ): Pair<String?, String?> {
        val primary = matchAccountId(fromChannel, activeAccounts, sourcePlatform)
        val counter = matchAccountId(toChannel, activeAccounts, sourcePlatform)
        return if (primary != null && counter != null && primary != counter) primary to counter else null to null
    }

    fun detectUnmatchedChannels(
        rows: List<ImportRowEntity>,
        activeAccounts: List<AccountEntity>,
    ): List<UnmatchedChannelSuggestion> {
        val importable = rows.filter { it.status != ImportStatus.IMPORTED }
        if (importable.isEmpty()) return emptyList()
        val counts = LinkedHashMap<String, UnmatchedChannelSuggestion>()
        importable.forEach { row -> collectRowSuggestions(row, activeAccounts, counts) }
        return counts.values.filter { it.affectedRowsCount >= 2 }.sortedByDescending { it.affectedRowsCount }
    }

    private fun collectRowSuggestions(
        row: ImportRowEntity,
        activeAccounts: List<AccountEntity>,
        counts: LinkedHashMap<String, UnmatchedChannelSuggestion>,
    ) {
        val rawType = ImportPlanner.inferRawTypeFromRow(row)
        val channelText = ImportPlanner.primaryFundingChannel(row.accountName)
        if ((channelText.contains("零钱通") || rawType.contains("零钱通")) && activeAccounts.none { it.name.contains("零钱通") }) {
            bumpSuggestion(counts, "零钱通", "零钱通", AccountType.ASSET, AccountType.WALLET)
        }
        if ((channelText.contains("余额宝") || rawType.contains("余额宝")) && activeAccounts.none { it.name.contains("余额宝") }) {
            bumpSuggestion(counts, "余额宝", "余额宝", AccountType.ASSET, AccountType.WALLET)
        }
        if (channelText.contains("花呗") && activeAccounts.none { it.name.contains("花呗") }) {
            bumpSuggestion(counts, "花呗", "花呗", AccountType.LIABILITY, AccountType.CREDIT)
        }
        detectCardSuggestion(channelText, rawType, activeAccounts, counts)
    }

    private fun detectCardSuggestion(
        channelText: String,
        rawType: String,
        activeAccounts: List<AccountEntity>,
        counts: LinkedHashMap<String, UnmatchedChannelSuggestion>,
    ) {
        val cardSource = when {
            channelText.contains("银行") || channelText.contains("储蓄卡") || channelText.contains("信用卡") -> channelText
            rawType.contains("来自") -> rawType.substringAfter("来自").trim()
            rawType.contains("到") -> rawType.substringAfter("到").trim()
            else -> ""
        }
        val digits = fourDigitsRegex.find(cardSource)?.value ?: return
        if (activeAccounts.any { it.name.contains(digits) }) return
        val isCredit = cardSource.contains("信用卡")
        val bankBase = cardSource.substringBefore("储蓄卡")
            .substringBefore("信用卡")
            .substringBefore("(")
            .substringBefore("（")
            .trim()
        val cleanName = if (bankBase.isNotBlank()) {
            "$bankBase($digits)"
        } else if (isCredit) {
            "信用卡($digits)"
        } else {
            "银行卡($digits)"
        }
        bumpSuggestion(
            counts = counts,
            key = digits,
            name = cleanName,
            type = if (isCredit) AccountType.LIABILITY else AccountType.ASSET,
            subtype = if (isCredit) AccountType.CREDIT else AccountType.BANK,
        )
    }

    private fun bumpSuggestion(
        counts: LinkedHashMap<String, UnmatchedChannelSuggestion>,
        key: String,
        name: String,
        type: String,
        subtype: String,
    ) {
        val existing = counts[key]
        counts[key] = if (existing == null) {
            UnmatchedChannelSuggestion(key, name, type, subtype, 1)
        } else {
            existing.copy(affectedRowsCount = existing.affectedRowsCount + 1)
        }
    }

    fun matchAccountId(
        channelText: String,
        activeAccounts: List<AccountEntity>,
        sourcePlatform: String = "",
    ): String? {
        if (activeAccounts.isEmpty()) return null
        val rawTrimmed = channelText.trim()
        if (rawTrimmed.contains("他人代付")) return null
        val channel = ImportPlanner.primaryFundingChannel(rawTrimmed)

        if (channel.isNotEmpty()) {
            activeAccounts.firstOrNull { it.name.equals(channel, ignoreCase = true) }?.let { return it.id }
        }
        if (isAlipayDefaultChannel(channel, sourcePlatform)) {
            return activeAccounts.firstOrNull { it.name.contains("支付宝") }?.id
        }
        if (channel.isEmpty()) return null

        fourDigitsRegex.find(channel)?.value?.let { digits ->
            activeAccounts.firstOrNull { it.name.contains(digits) }?.let { return it.id }
        }
        matchWalletOrProvider(channel, activeAccounts)?.let { return it }
        matchBankOrCashAccount(channel, activeAccounts)?.let { return it }
        return activeAccounts
            .filter { it.name.length >= 2 && channel.contains(it.name, ignoreCase = true) }
            .maxByOrNull { it.name.length }
            ?.id
    }

    private fun isAlipayDefaultChannel(channel: String, sourcePlatform: String): Boolean {
        if (channel == "余额" || channel == "账户余额") return true
        return sourcePlatform == "alipay" && (channel.isBlank() || channel == "红包")
    }

    private fun matchWalletOrProvider(channel: String, activeAccounts: List<AccountEntity>): String? {
        if (channel.contains("零钱通")) {
            return activeAccounts.firstOrNull { it.name.contains("零钱通") }?.id
                ?: activeAccounts.firstOrNull { it.name.contains("微信") || it.name.contains("零钱") }?.id
        }
        if (channel.contains("零钱") || channel.contains("微信")) {
            return activeAccounts.firstOrNull { it.name.contains("微信") }?.id
                ?: activeAccounts.firstOrNull { it.name.contains("零钱") && !it.name.contains("零钱通") }?.id
                ?: activeAccounts.firstOrNull { it.name.contains("零钱") }?.id
        }
        if (channel.contains("余额宝")) {
            return activeAccounts.firstOrNull { it.name.contains("余额宝") }?.id
                ?: activeAccounts.firstOrNull { it.name.contains("支付宝") }?.id
        }
        if (channel.contains("花呗")) {
            return activeAccounts.firstOrNull { it.name.contains("花呗") }?.id
                ?: activeAccounts.firstOrNull { it.type == AccountType.LIABILITY }?.id
        }
        if (channel.contains("支付宝")) {
            return activeAccounts.firstOrNull { it.name.contains("支付宝") }?.id
        }
        return null
    }

    private fun matchBankOrCashAccount(channel: String, activeAccounts: List<AccountEntity>): String? {
        if (channel.contains("信用卡") || channel.contains("白条")) {
            return activeAccounts.firstOrNull { it.type == AccountType.LIABILITY && it.subtype == AccountType.CREDIT }?.id
                ?: activeAccounts.firstOrNull { it.type == AccountType.LIABILITY }?.id
        }
        if (channel.contains("银行") || channel.contains("储蓄卡") || channel.contains("借记卡")) {
            val bankPrefix = channel.substringBefore("银行", "")
            if (bankPrefix.length >= 2) {
                activeAccounts.firstOrNull { it.name.contains(bankPrefix, ignoreCase = true) }?.let { return it.id }
            }
            return activeAccounts.firstOrNull { it.subtype == AccountType.BANK }?.id
        }
        if (channel.contains("现金")) {
            return activeAccounts.firstOrNull { it.subtype == AccountType.CASH }?.id
        }
        return null
    }
}
