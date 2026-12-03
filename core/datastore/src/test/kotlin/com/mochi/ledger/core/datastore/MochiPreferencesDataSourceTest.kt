package com.mochi.ledger.core.datastore

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MochiPreferencesDataSourceTest {
    @Test
    fun migratesLegacyExternalBackupPrefsAndPersistsUpdates() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit()
            .putString("external_backup_tree", "content://tree/legacy")
            .putString("external_backup_status", "最近成功：2026-12-01")
            .putBoolean("mask_amounts", true)
            .commit()

        val dataSource = MochiPreferencesDataSource(context)
        assertEquals("content://tree/legacy", dataSource.externalBackupTree.first())
        assertEquals("最近成功：2026-12-01", dataSource.externalBackupStatus.first())

        // 未声明迁移的键必须继续留在 mochi_prefs，供其余模块在 Phase 4 前平滑读取。
        assertEquals(
            true,
            context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).getBoolean("mask_amounts", false),
        )
        assertNull(
            context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).getString("external_backup_tree", null),
        )

        dataSource.updateExternalBackupResult("content://tree/next", "最近成功：2026-12-03")
        assertEquals("content://tree/next", dataSource.externalBackupTree.first())
        assertEquals("最近成功：2026-12-03", dataSource.externalBackupStatus.first())
    }
}
