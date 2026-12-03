package com.mochi.ledger.data

import org.json.JSONArray
import org.json.JSONObject

/** 回收站快照：只保存本地数据，恢复时按原 id/关系写回。 */
object TrashCodec {
    fun encodeEntry(entry: EntryEntity): String = JSONObject()
        .put("id", entry.id)
        .put("ledgerId", entry.ledgerId)
        .put("type", entry.type)
        .put("amountMinor", entry.amountMinor)
        .put("categoryId", entry.categoryId ?: JSONObject.NULL)
        .put("primaryAccountId", entry.primaryAccountId ?: JSONObject.NULL)
        .put("counterAccountId", entry.counterAccountId ?: JSONObject.NULL)
        .put("occurredAt", entry.occurredAt)
        .put("timeKnown", entry.timeKnown)
        .put("merchant", entry.merchant)
        .put("note", entry.note)
        .put("source", entry.source)
        .put("importBatchId", entry.importBatchId ?: JSONObject.NULL)
        .put("linkedEntryId", entry.linkedEntryId ?: JSONObject.NULL)
        .put("externalKey", entry.externalKey ?: JSONObject.NULL)
        .put("affectsAssets", entry.affectsAssets)
        .put("createdAt", entry.createdAt)
        .put("updatedAt", entry.updatedAt)
        .put("currency", entry.currency)
        .put("originalAmountMinor", entry.originalAmountMinor ?: JSONObject.NULL)
        .put("rateMicros", entry.rateMicros)
        .put("platformStatus", entry.platformStatus)
        .put("splitsJson", entry.splitsJson)
        .put("paymentsJson", entry.paymentsJson)
        .put("attachmentsJson", entry.attachmentsJson)
        .put("counterAmountMinor", entry.counterAmountMinor ?: JSONObject.NULL)
        .put("counterOriginalAmountMinor", entry.counterOriginalAmountMinor ?: JSONObject.NULL)
        .put("counterRateMicros", entry.counterRateMicros)
        .toString()

    fun decodeEntry(json: String): EntryEntity {
        val node = JSONObject(json)
        fun nullable(name: String): String? =
            if (node.isNull(name)) null else node.optString(name).takeIf { it.isNotBlank() }
        return EntryEntity(
            id = node.getString("id"),
            ledgerId = node.getString("ledgerId"),
            type = node.getString("type"),
            amountMinor = node.getLong("amountMinor"),
            categoryId = nullable("categoryId"),
            primaryAccountId = nullable("primaryAccountId"),
            counterAccountId = nullable("counterAccountId"),
            occurredAt = node.getLong("occurredAt"),
            timeKnown = node.optBoolean("timeKnown", true),
            merchant = node.optString("merchant"),
            note = node.optString("note"),
            source = node.optString("source", EntrySource.MANUAL),
            importBatchId = nullable("importBatchId"),
            linkedEntryId = nullable("linkedEntryId"),
            externalKey = nullable("externalKey"),
            affectsAssets = node.optBoolean("affectsAssets", false),
            createdAt = node.getLong("createdAt"),
            updatedAt = node.getLong("updatedAt"),
            currency = node.optString("currency", "CNY"),
            originalAmountMinor = if (node.isNull("originalAmountMinor")) null else node.optLong("originalAmountMinor"),
            rateMicros = node.optLong("rateMicros", 1_000_000),
            platformStatus = node.optString("platformStatus"),
            splitsJson = node.optString("splitsJson"),
            paymentsJson = node.optString("paymentsJson"),
            attachmentsJson = node.optString("attachmentsJson"),
            counterAmountMinor = if (node.isNull("counterAmountMinor")) null else node.optLong("counterAmountMinor"),
            counterOriginalAmountMinor =
                if (node.isNull("counterOriginalAmountMinor")) null else node.optLong("counterOriginalAmountMinor"),
            counterRateMicros = node.optLong("counterRateMicros", 1_000_000),
        )
    }

    fun encodeTags(tagIds: List<String>): String = JSONArray(tagIds).toString()

    fun decodeTags(json: String): List<String> = runCatching {
        val array = JSONArray(json)
        (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    fun encodeMovements(movements: List<AccountMovementEntity>): String {
        val array = JSONArray()
        movements.forEach { movement ->
            array.put(
                JSONObject()
                    .put("id", movement.id)
                    .put("accountId", movement.accountId)
                    .put("deltaMinor", movement.deltaMinor)
                    .put("kind", movement.kind)
                    .put("reason", movement.reason)
                    .put("sourceEntryId", movement.sourceEntryId ?: JSONObject.NULL)
                    .put("occurredAt", movement.occurredAt)
                    .put("createdAt", movement.createdAt),
            )
        }
        return array.toString()
    }

    fun decodeMovements(json: String): List<AccountMovementEntity> = runCatching {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { index ->
            val node = array.optJSONObject(index) ?: return@mapNotNull null
            AccountMovementEntity(
                id = node.getString("id"),
                accountId = node.getString("accountId"),
                deltaMinor = node.getLong("deltaMinor"),
                kind = node.getString("kind"),
                reason = node.optString("reason"),
                sourceEntryId = if (node.isNull("sourceEntryId")) null else node.optString("sourceEntryId"),
                occurredAt = node.getLong("occurredAt"),
                createdAt = node.getLong("createdAt"),
            )
        }
    }.getOrDefault(emptyList())
}
