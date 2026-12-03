package com.mochi.ledger.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * V3 schema 1 -> 2：导入行补齐时间精度与账户匹配字段。
 * 全部为增量列，旧行默认 timeKnown=1、账户为空，不破坏已有数据。
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE import_row ADD COLUMN timeKnown INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE import_row ADD COLUMN primaryAccountId TEXT")
        db.execSQL("ALTER TABLE import_row ADD COLUMN counterAccountId TEXT")
    }
}

/** V3 schema 2 -> 3：保留旧版“是否计入净资产”的账户口径。 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE account ADD COLUMN includeInNetWorth INTEGER NOT NULL DEFAULT 1")
    }
}

/**
 * schema 3 -> 4：记账记忆、回收站、附件、分期、账期、多币种、拆分与多账户付款。
 * 全部增量列/新表；旧行按默认值继续工作。
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entry ADD COLUMN currency TEXT NOT NULL DEFAULT 'CNY'")
        db.execSQL("ALTER TABLE entry ADD COLUMN originalAmountMinor INTEGER")
        db.execSQL("ALTER TABLE entry ADD COLUMN rateMicros INTEGER NOT NULL DEFAULT 1000000")
        db.execSQL("ALTER TABLE entry ADD COLUMN platformStatus TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE entry ADD COLUMN splitsJson TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE entry ADD COLUMN paymentsJson TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE entry ADD COLUMN attachmentsJson TEXT NOT NULL DEFAULT ''")

        db.execSQL("ALTER TABLE account ADD COLUMN hidden INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE account ADD COLUMN statementDay INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE account ADD COLUMN dueDay INTEGER NOT NULL DEFAULT 0")

        db.execSQL("ALTER TABLE tag ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")

        db.execSQL("ALTER TABLE recurring_rule ADD COLUMN intervalUnit TEXT NOT NULL DEFAULT 'month'")
        db.execSQL("ALTER TABLE recurring_rule ADD COLUMN intervalCount INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE recurring_rule ADD COLUMN autoPost INTEGER NOT NULL DEFAULT 0")

        db.execSQL("ALTER TABLE import_row ADD COLUMN platformStatus TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE import_row ADD COLUMN linkedEntryId TEXT")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS entry_attachment (" +
                "id TEXT NOT NULL PRIMARY KEY, entryId TEXT NOT NULL, fileName TEXT NOT NULL, " +
                "mime TEXT NOT NULL, bytes BLOB NOT NULL, createdAt INTEGER NOT NULL)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_entry_attachment_entryId ON entry_attachment(entryId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_entry_attachment_createdAt ON entry_attachment(createdAt)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS trash_entry (" +
                "id TEXT NOT NULL PRIMARY KEY, entryJson TEXT NOT NULL, tagsJson TEXT NOT NULL, " +
                "movementsJson TEXT NOT NULL, summary TEXT NOT NULL, deletedAt INTEGER NOT NULL)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_trash_entry_deletedAt ON trash_entry(deletedAt)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS operation_log (" +
                "id TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, detail TEXT NOT NULL, " +
                "entryId TEXT, createdAt INTEGER NOT NULL)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_operation_log_createdAt ON operation_log(createdAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_operation_log_entryId ON operation_log(entryId)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS installment_plan (" +
                "id TEXT NOT NULL PRIMARY KEY, ledgerId TEXT NOT NULL, mode TEXT NOT NULL, title TEXT NOT NULL, " +
                "totalMinor INTEGER NOT NULL, periods INTEGER NOT NULL, feeMinor INTEGER NOT NULL, " +
                "startDate INTEGER NOT NULL, sourceEntryId TEXT, status TEXT NOT NULL, createdAt INTEGER NOT NULL)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_installment_plan_ledgerId ON installment_plan(ledgerId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_installment_plan_status ON installment_plan(status)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS installment_item (" +
                "id TEXT NOT NULL PRIMARY KEY, planId TEXT NOT NULL, periodIndex INTEGER NOT NULL, " +
                "amountMinor INTEGER NOT NULL, feeMinor INTEGER NOT NULL, occurredAt INTEGER NOT NULL, " +
                "entryId TEXT, createdAt INTEGER NOT NULL)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_installment_item_planId ON installment_item(planId)")
    }
}

/** schema 4 -> 5：跨币种转账两端金额、分期还款账户、回收站分组。 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entry ADD COLUMN counterAmountMinor INTEGER")
        db.execSQL("ALTER TABLE entry ADD COLUMN counterOriginalAmountMinor INTEGER")
        db.execSQL("ALTER TABLE entry ADD COLUMN counterRateMicros INTEGER NOT NULL DEFAULT 1000000")
        db.execSQL("ALTER TABLE trash_entry ADD COLUMN groupKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE installment_plan ADD COLUMN accountId TEXT")
        db.execSQL("ALTER TABLE installment_plan ADD COLUMN creditAccountId TEXT")
        db.execSQL("ALTER TABLE installment_plan ADD COLUMN categoryId TEXT")
    }
}

/** schema 5 -> 6：把还款登记里的利息/手续费流水也记在还款记录上，删除借贷时可整组撤销。 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE loan_payment ADD COLUMN interestEntryId TEXT")
    }
}

/**
 * schema 6 -> 7：
 * - account 新增 creditLimitMinor；
 * - 新增 entry_split / entry_payment（带 ON DELETE CASCADE 外键）并从 splitsJson / paymentsJson 全量回填；
 * - 新增 entry_fts（FTS4 外部内容表 + 自动同步触发器 + 初始 rebuild）；
 * - 新增 entry_template / import_category_rule / hidden_memory 持久化模板、导入规则与记账记忆。
 */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE account ADD COLUMN creditLimitMinor INTEGER NOT NULL DEFAULT 0")
        createNormalizedEntryTables(db)
        createPreferencesBackedTables(db)
        createEntryFts(db)
        backfillSplitsAndPayments(db)
    }

    private fun createNormalizedEntryTables(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `entry_split` (" +
                "`id` TEXT NOT NULL, `entryId` TEXT NOT NULL, `categoryId` TEXT, " +
                "`amountMinor` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`entryId`) REFERENCES `entry`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_split_entryId` ON `entry_split` (`entryId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_split_categoryId` ON `entry_split` (`categoryId`)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `entry_payment` (" +
                "`id` TEXT NOT NULL, `entryId` TEXT NOT NULL, `accountId` TEXT NOT NULL, " +
                "`amountMinor` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`entryId`) REFERENCES `entry`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_payment_entryId` ON `entry_payment` (`entryId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_payment_accountId` ON `entry_payment` (`accountId`)")
    }

    private fun createPreferencesBackedTables(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `entry_template` (" +
                "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                "`amountMinor` INTEGER NOT NULL, `categoryId` TEXT, `accountId` TEXT, " +
                "`counterAccountId` TEXT, `merchant` TEXT NOT NULL, `note` TEXT NOT NULL, " +
                "`ledgerId` TEXT NOT NULL, `tagIdsJson` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_template_ledgerId` ON `entry_template` (`ledgerId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_template_sortOrder` ON `entry_template` (`sortOrder`)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `import_category_rule` (" +
                "`id` TEXT NOT NULL, `entryType` TEXT NOT NULL, `merchantPattern` TEXT NOT NULL, " +
                "`itemPattern` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_import_category_rule_entryType` " +
                "ON `import_category_rule` (`entryType`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_import_category_rule_merchantPattern` " +
                "ON `import_category_rule` (`merchantPattern`)",
        )

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `hidden_memory` (" +
                "`kind` TEXT NOT NULL, `value` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`kind`, `value`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_hidden_memory_kind` ON `hidden_memory` (`kind`)")
    }

    private fun createEntryFts(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE VIRTUAL TABLE IF NOT EXISTS `entry_fts` USING FTS4(" +
                "`merchant` TEXT NOT NULL, `note` TEXT NOT NULL, content=`entry`)",
        )
        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_entry_fts_BEFORE_UPDATE " +
                "BEFORE UPDATE ON `entry` BEGIN DELETE FROM `entry_fts` WHERE `docid`=OLD.`rowid`; END",
        )
        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_entry_fts_BEFORE_DELETE " +
                "BEFORE DELETE ON `entry` BEGIN DELETE FROM `entry_fts` WHERE `docid`=OLD.`rowid`; END",
        )
        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_entry_fts_AFTER_UPDATE " +
                "AFTER UPDATE ON `entry` BEGIN INSERT INTO `entry_fts`(`docid`, `merchant`, `note`) " +
                "VALUES (NEW.`rowid`, NEW.`merchant`, NEW.`note`); END",
        )
        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_entry_fts_AFTER_INSERT " +
                "AFTER INSERT ON `entry` BEGIN INSERT INTO `entry_fts`(`docid`, `merchant`, `note`) " +
                "VALUES (NEW.`rowid`, NEW.`merchant`, NEW.`note`); END",
        )
        db.execSQL("INSERT INTO `entry_fts`(`entry_fts`) VALUES('rebuild')")
    }

    private fun backfillSplitsAndPayments(db: SupportSQLiteDatabase) {
        db.query("SELECT id, splitsJson, paymentsJson FROM entry WHERE splitsJson != '' OR paymentsJson != ''").use { cursor ->
            while (cursor.moveToNext()) {
                val entryId = cursor.getString(0)
                val splitsJson = cursor.getString(1).orEmpty()
                val paymentsJson = cursor.getString(2).orEmpty()
                EntryMeta.splits(splitsJson).forEachIndexed { index, split ->
                    db.execSQL(
                        "INSERT INTO entry_split(id, entryId, categoryId, amountMinor, sortOrder) VALUES(?, ?, ?, ?, ?)",
                        arrayOf<Any?>("$entryId:s:$index", entryId, split.categoryId, split.amountMinor, index),
                    )
                }
                EntryMeta.payments(paymentsJson).forEachIndexed { index, payment ->
                    db.execSQL(
                        "INSERT INTO entry_payment(id, entryId, accountId, amountMinor, sortOrder) VALUES(?, ?, ?, ?, ?)",
                        arrayOf<Any?>("$entryId:p:$index", entryId, payment.accountId, payment.amountMinor, index),
                    )
                }
            }
        }
    }
}

