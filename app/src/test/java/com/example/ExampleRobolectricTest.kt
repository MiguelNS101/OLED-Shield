package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.OledRuntimeBridge
import com.example.service.BrightnessController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("OLED Shield", appName)
    }

    @Test
    fun `brightness controller engages minimum brightness and restores original state`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = BrightnessController(context)

        controller.engageMinimumBrightness(forceSystemMinimum = true)
        assertEquals(0, OledRuntimeBridge.activeBrightnessLevel.value)

        controller.restoreOriginalBrightness()
        assertEquals(null, OledRuntimeBridge.savedOriginalBrightness.value)
        assertTrue(OledRuntimeBridge.activeBrightnessLevel.value > 0)
    }

    @Test
    fun `runtime bridge tracks service and blackout state`() {
        OledRuntimeBridge.updateServiceRunning(true)
        assertTrue(OledRuntimeBridge.isServiceRunning.value)

        OledRuntimeBridge.updateBlackoutState(true)
        assertTrue(OledRuntimeBridge.isBlackoutActive.value)

        OledRuntimeBridge.updateBlackoutState(false)
        assertFalse(OledRuntimeBridge.isBlackoutActive.value)

        OledRuntimeBridge.updateServiceRunning(false)
        assertFalse(OledRuntimeBridge.isServiceRunning.value)
    }
}
