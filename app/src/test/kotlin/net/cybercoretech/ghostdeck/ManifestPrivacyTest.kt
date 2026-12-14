package net.cybercoretech.ghostdeck

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ManifestPrivacyTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test fun noInternetPermission() {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
        assertFalse(info.requestedPermissions.orEmpty().contains(Manifest.permission.INTERNET))
    }

    @Test fun backupDisabled() {
        assertEquals(0, ctx.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test fun setWallpaperPermissionIsDeclared() {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
        // Normal permission (granted at install): only used when the owner picks an image from Settings.
        assertTrue(info.requestedPermissions.orEmpty().contains(Manifest.permission.SET_WALLPAPER))
    }

    @Test fun widgetPermissionsAreDeclared() {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions.orEmpty().toSet()
        // The System tile reads the network type; the Next event tile asks for the calendar only when added.
        assertTrue(Manifest.permission.ACCESS_NETWORK_STATE in requested)
        assertTrue(Manifest.permission.READ_CALENDAR in requested)
    }
}
