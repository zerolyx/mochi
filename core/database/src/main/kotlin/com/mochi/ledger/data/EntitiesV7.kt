package com.mochi.ledger.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "entry_split",
    foreignKeys = [
        ForeignKey(
            entity = EntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("entryId"), Index("categoryId")],
)
data class EntrySplitEntity(
    @PrimaryKey val id: String,
    val entryId: String,
    val categoryId: String?,
    val amountMinor: Long,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "entry_payment",
    foreignKeys = [
        ForeignKey(
            entity = EntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("entryId"), Index("accountId")],
)
data class EntryPaymentEntity(
    @PrimaryKey val id: String,
    val entryId: String,
    val accountId: String,
    val amountMinor: Long,
    val sortOrder: Int = 0,
)

@Fts4(contentEntity = EntryEntity::class)
@Entity(tableName = "entry_fts")
data class EntryFtsEntity(
    val merchant: String,
    val note: String,
)

@Entity(
    tableName = "entry_template",
    indices = [Index("ledgerId"), Index("sortOrder")],
)
data class EntryTemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val amountMinor: Long,
    val categoryId: String? = null,
    val accountId: String? = null,
    val counterAccountId: String? = null,
    val merchant: String = "",
    val note: String = "",
    val ledgerId: String = "",
    val tagIdsJson: String = "",
    val sortOrder: Int = 0,
    val createdAt: Long,
)

@Entity(
    tableName = "import_category_rule",
    indices = [Index("entryType"), Index("merchantPattern")],
)
data class ImportCategoryRuleEntity(
    @PrimaryKey val id: String,
    val entryType: String,
    val merchantPattern: String,
    val itemPattern: String = "",
    val categoryId: String,
    val createdAt: Long,
)

@Entity(
    tableName = "hidden_memory",
    primaryKeys = ["kind", "value"],
    indices = [Index("kind")],
)
data class HiddenMemoryEntity(
    val kind: String,
    val value: String,
    val createdAt: Long,
)
