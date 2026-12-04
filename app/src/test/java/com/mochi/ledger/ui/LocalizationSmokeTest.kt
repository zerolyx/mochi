package com.mochi.ledger.ui

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.R as AppR
import com.mochi.ledger.feature.bills.R as BillsR
import com.mochi.ledger.feature.entry.R as EntryR
import com.mochi.ledger.feature.home.R as HomeR
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class LocalizationSmokeTest {
    private fun localizedContext(locale: Locale): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(base.resources.configuration).apply { setLocale(locale) }
        return base.createConfigurationContext(config)
    }

    @Test
    fun chineseDefaultResourcesResolveAcrossModules() {
        val zh = localizedContext(Locale.SIMPLIFIED_CHINESE)
        assertEquals("首页", zh.getString(AppR.string.nav_home))
        assertEquals("统计", zh.getString(AppR.string.nav_stats))
        assertEquals("资产", zh.getString(AppR.string.nav_assets))
        assertEquals("我的", zh.getString(AppR.string.nav_me))
        assertEquals("Mochi 已锁定", zh.getString(AppR.string.lock_title))
        assertEquals("记一笔", zh.getString(HomeR.string.home_record_entry))
        assertEquals("正在保存…", zh.getString(EntryR.string.entry_saving))
        assertEquals("全部明细", zh.getString(BillsR.string.bills_all_title))
        assertEquals("账单日历", zh.getString(BillsR.string.bills_calendar_title))
    }

    @Test
    fun englishResourcesResolveAcrossModules() {
        val en = localizedContext(Locale.ENGLISH)
        assertEquals("Home", en.getString(AppR.string.nav_home))
        assertEquals("Stats", en.getString(AppR.string.nav_stats))
        assertEquals("Assets", en.getString(AppR.string.nav_assets))
        assertEquals("Me", en.getString(AppR.string.nav_me))
        assertEquals("Enter PIN", en.getString(AppR.string.lock_title))
        assertEquals("New Entry", en.getString(HomeR.string.home_record_entry))
        assertEquals("Saving…", en.getString(EntryR.string.entry_saving))
        assertEquals("All Bills", en.getString(BillsR.string.bills_all_title))
        assertEquals("Bill Calendar", en.getString(BillsR.string.bills_calendar_title))
    }
}
