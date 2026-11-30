package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.domain.logic.PermissionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PermissionHelperRobolectricTest {

    @Test
    fun `reflects granted and denied microphone and notification permissions accurately`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)

        val initial = PermissionHelper.snapshot(app)
        assertFalse(initial.hasRecordAudio)
        assertFalse(initial.hasPostNotifications)

        shadowApp.grantPermissions(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS
        )

        val updated = PermissionHelper.snapshot(app)
        assertTrue(updated.hasRecordAudio)
        assertTrue(updated.hasPostNotifications)
    }

    @Test
    fun `builds valid system settings intents for overlay and battery optimization`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val overlayIntent = PermissionHelper.buildOverlaySettingsIntent(context)
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, overlayIntent.action)
        assertTrue(overlayIntent.data.toString().contains(context.packageName))

        val batteryIntent = PermissionHelper.buildBatterySettingsIntent(context)
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, batteryIntent.action)
    }
}
