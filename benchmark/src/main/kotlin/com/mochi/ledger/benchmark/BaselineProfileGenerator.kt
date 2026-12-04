package com.mochi.ledger.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val DEFAULT_PACKAGE_NAME = "com.mochi.ledger.v3"
private const val WAIT_TIMEOUT_MS = 10_000L

@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        val targetPackage = InstrumentationRegistry.getArguments()
            .getString("targetAppId")
            ?: DEFAULT_PACKAGE_NAME
        rule.collect(
            packageName = targetPackage,
            includeInStartupProfile = true,
        ) {
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.pkg(targetPackage).depth(0)), WAIT_TIMEOUT_MS)

            device.findObject(By.res("nav_add_entry"))?.let { addButton ->
                addButton.click()
                device.waitForIdle()
                device.pressBack()
                device.waitForIdle()
            }

            listOf("tab_stats", "tab_assets", "tab_me", "tab_home").forEach { tag ->
                device.findObject(By.res(tag))?.let { tab ->
                    tab.click()
                    device.waitForIdle()
                }
            }
        }
    }
}
