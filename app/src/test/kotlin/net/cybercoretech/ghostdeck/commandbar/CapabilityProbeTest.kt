package net.cybercoretech.ghostdeck.commandbar

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CapabilityProbeTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private fun entry(pkg: String) = AppEntry(AppKey(pkg, "$pkg.Main", 0), pkg, ProfileKind.PERSONAL)

    @Test fun imageCaptureMeansCamera() {
        shadowOf(app.packageManager).addResolveInfoForIntent(
            Intent(MediaStore.ACTION_IMAGE_CAPTURE),
            ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = "x.cam"; name = "x.cam.Shoot" } },
        )
        val caps = CapabilityProbe(app).capabilities(listOf(entry("x.cam"), entry("x.other")))
        assertTrue("camera" in caps.getValue(entry("x.cam").key))
        assertTrue("camera" !in caps[entry("x.other").key].orEmpty())
    }

    @Test fun gameCategoryMeansGames() {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = "x.game"
            applicationInfo = ApplicationInfo().apply { packageName = "x.game"; category = ApplicationInfo.CATEGORY_GAME }
        })
        assertEquals(setOf("games"), CapabilityProbe(app).capabilities(listOf(entry("x.game")))[entry("x.game").key])
    }
}
