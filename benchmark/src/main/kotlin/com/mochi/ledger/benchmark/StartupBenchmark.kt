package com.mochi.ledger.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val DEFAULT_PACKAGE_NAME = "com.mochi.ledger.v3"
private const val STARTUP_ITERATIONS = 3
private const val UI_TIMEOUT_MS = 10_000L

@RunWith(AndroidJUnit4::class)
@LargeTest
class StartupBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun startupCompilationNone() = benchmarkStartup(CompilationMode.None())

    @Test
    fun startupCompilationPartial() = benchmarkStartup(CompilationMode.Partial())

    @Test
    fun tabNavigationFrames() {
        val targetPackage = resolveTargetPackage()
        benchmarkRule.measureRepeated(
            packageName = targetPackage,
            metrics = listOf(FrameTimingMetric()),
            iterations = STARTUP_ITERATIONS,
            startupMode = StartupMode.WARM,
            compilationMode = CompilationMode.Partial(),
            setupBlock = {
                pressHome()
                startActivityAndWait()
                device.wait(Until.hasObject(By.res("tab_stats")), UI_TIMEOUT_MS)
            },
        ) {
            listOf("tab_stats", "tab_assets", "tab_me", "tab_home").forEach { tag ->
                device.findObject(By.res(tag))?.click()
                device.waitForIdle()
            }
        }
    }

    private fun benchmarkStartup(compilationMode: CompilationMode) {
        val targetPackage = resolveTargetPackage()
        benchmarkRule.measureRepeated(
            packageName = targetPackage,
            metrics = listOf(StartupTimingMetric()),
            iterations = STARTUP_ITERATIONS,
            startupMode = StartupMode.COLD,
            compilationMode = compilationMode,
        ) {
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.res("tab_stats")), UI_TIMEOUT_MS)
        }
    }

    private fun resolveTargetPackage(): String =
        InstrumentationRegistry.getArguments().getString("targetAppId") ?: DEFAULT_PACKAGE_NAME
}
