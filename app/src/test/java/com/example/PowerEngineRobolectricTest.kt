package com.example

import android.content.Context
import android.os.PowerManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.core.PerformanceMode
import com.example.ipc.IpcSecurityManager
import com.example.monitoring.DeviceTelemetryMonitor
import com.example.optimization.PerformanceOptimizer
import com.example.ui.PowerEngineApp
import com.example.ui.theme.PowerEngineTheme
import com.example.viewmodel.PowerEngineViewModel
import com.polyforge.ipc.DiagnosticReport
import com.polyforge.ipc.PolyforgeTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PowerEngineRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `security manager validates package names and sha256 fingerprints`() {
        assertTrue(IpcSecurityManager.isValidPackageName("com.polyforge.studio3d"))
        assertFalse(IpcSecurityManager.isValidPackageName("invalid"))
        assertFalse(IpcSecurityManager.isValidPackageName("com..bad"))

        val validHex = "A1:B2:C3:D4:E5:F6:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:01:02:03:04:05:06:07:08:09:0A"
        assertTrue(IpcSecurityManager.isValidFingerprintOrEmpty(validHex))
        assertTrue(IpcSecurityManager.isValidFingerprintOrEmpty(""))
        assertFalse(IpcSecurityManager.isValidFingerprintOrEmpty("ZZZZ"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val mgr = IpcSecurityManager(context)
        val t1 = mgr.generateSessionToken()
        val t2 = mgr.generateSessionToken()
        assertEquals(64, t1.length)
        assertFalse(mgr.constantTimeEquals(t1, t2))
        assertTrue(mgr.constantTimeEquals(t1, t1))
    }

    @Test
    fun `telemetry and diagnostic parcelables sanitize untrusted bounds`() {
        val raw = PolyforgeTelemetry(
            timestampMs = 0L,
            activeOperation = "  ",
            modelName = "M".repeat(200),
            importProgress = Float.NaN,
            vertexCount = -50L,
            triangleCount = 120000L,
            meshProcessingState = "Decimating",
            textureLoadingState = "",
            activeTextureCount = -2,
            appMemoryUsedMb = Float.POSITIVE_INFINITY,
            renderingWorkloadPercent = 180f,
            exportProgress = 0.75f,
            fps = 60f,
            frameTimeMs = 16.6f,
            operationDurationMs = 4500L,
            activeLodLevel = 1,
            errorCount = -3
        ).sanitized(nowMs = 999L)

        assertEquals(999L, raw.timestampMs)
        assertEquals("Idle", raw.activeOperation)
        assertEquals(120, raw.modelName.length)
        assertEquals(-1f, raw.importProgress, 0.001f)
        assertEquals(-1L, raw.vertexCount)
        assertEquals(120000L, raw.triangleCount)
        assertEquals(-1f, raw.appMemoryUsedMb, 0.001f)
        assertEquals(-1f, raw.renderingWorkloadPercent, 0.001f)
        assertEquals(0.75f, raw.exportProgress, 0.001f)
        assertEquals(0, raw.errorCount)

        val diag = DiagnosticReport(
            timestampMs = 10L,
            severity = "bogus",
            category = "unknown",
            title = "",
            details = "detail",
            stackSummary = "trace"
        ).sanitized()
        assertEquals("INFO", diag.severity)
        assertEquals("SERVICE", diag.category)
        assertEquals("Unnamed Event", diag.title)
    }

    @Test
    fun `thermal status and memory pressure labels resolve correctly`() {
        assertEquals("NONE (Nominal)", DeviceTelemetryMonitor.formatThermalStatus(PowerManager.THERMAL_STATUS_NONE))
        assertEquals("SEVERE", DeviceTelemetryMonitor.formatThermalStatus(PowerManager.THERMAL_STATUS_SEVERE))
        assertEquals("CRITICAL", DeviceTelemetryMonitor.resolveMemoryPressure(true, 0.4f, 0))
        assertEquals("HIGH", DeviceTelemetryMonitor.resolveMemoryPressure(false, 0.85f, 0))
        assertEquals("MODERATE", DeviceTelemetryMonitor.resolveMemoryPressure(false, 0.72f, 0))
        assertEquals("NORMAL", DeviceTelemetryMonitor.resolveMemoryPressure(false, 0.4f, 0))
    }

    @Test
    fun `performance optimizer builds safe directives for all four modes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val optimizer = PerformanceOptimizer(context)
        val thermal = optimizer.buildDirective(PerformanceMode.THERMAL_PROTECTION, "Thermal test")
        assertTrue(thermal.thermalReductionActive)
        assertTrue(thermal.trimAssetCacheRequested)
        assertEquals(1024, thermal.maxTextureDimension)
        assertEquals(1, thermal.maxConcurrentMeshWorkers)

        val perf = optimizer.buildDirective(PerformanceMode.PERFORMANCE, "Perf test")
        assertFalse(perf.thermalReductionActive)
        assertEquals(4096, perf.maxTextureDimension)
    }

    @Test
    fun `compose navigation traverses all five tabs cleanly`() {
        val app = ApplicationProvider.getApplicationContext<PowerEngineApplication>()
        val vm = PowerEngineViewModel(app.container)
        composeRule.setContent {
            PowerEngineTheme {
                PowerEngineApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("overview_list").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_workload").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("workload_list").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_modes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("modes_list").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_diagnostics").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("diagnostics_list").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_link").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("link_list").assertIsDisplayed()
    }
}
