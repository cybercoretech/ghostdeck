package net.cybercoretech.ghostdeck.platform

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.model.Purpose
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppPurposesTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun install(pkg: String, category: Int) {
        val info = PackageInfo().apply {
            packageName = pkg
            applicationInfo = ApplicationInfo().apply { packageName = pkg; this.category = category }
        }
        shadowOf(ctx.packageManager).installPackage(info)
    }

    @Test fun categoryDecidesPurpose() {
        install("com.chat", ApplicationInfo.CATEGORY_SOCIAL)
        install("com.music", ApplicationInfo.CATEGORY_AUDIO)
        install("com.notes", ApplicationInfo.CATEGORY_PRODUCTIVITY)
        val purposes = AndroidAppPurposes(ctx)
        assertEquals(Purpose.TALK, purposes.of("com.chat"))
        assertEquals(Purpose.LOOK, purposes.of("com.music"))
        assertEquals(Purpose.TOOLS, purposes.of("com.notes"))
        assertEquals("unknown packages are tools", Purpose.TOOLS, purposes.of("com.missing"))
    }
}
