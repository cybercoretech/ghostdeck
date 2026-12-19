package net.cybercoretech.ghostdeck.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActionTest {
    @Test fun itemActionsMap() {
        val k = AppKey("com.signal", "com.signal.Main", 0)
        assertEquals(OpenApp(k), LaunchApp(k).toAction())
        assertEquals(OpenShortcut("com.signal", "compose", 0, "compose"), LaunchShortcut("com.signal", "compose", 0).toAction())
        assertNull(ShowShortcuts.toAction())
    }
}
