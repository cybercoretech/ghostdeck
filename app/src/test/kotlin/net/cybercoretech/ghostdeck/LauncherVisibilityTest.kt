package net.cybercoretech.ghostdeck

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * Pins the package-visibility declaration the launcher catalog depends on: on Android 11+,
 * without a MAIN/LAUNCHER entry in <queries>, LauncherApps returns only a fraction of the
 * installed apps (YouTube, Solid Explorer and others disappear from "Add apps").
 */
class LauncherVisibilityTest {
    private val androidNs = "http://schemas.android.com/apk/res/android"

    @Test fun launcherAppsAreVisible() {
        val manifest = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
        val queries = manifest.getElementsByTagName("queries")
        assertTrue("the manifest has a <queries> block", queries.length > 0)

        val intents = (queries.item(0) as Element).getElementsByTagName("intent")
        val declaresLauncherQuery = (0 until intents.length).any { i ->
            val intent = intents.item(i) as Element
            val actions = intent.getElementsByTagName("action")
            val categories = intent.getElementsByTagName("category")
            val main = (0 until actions.length).any {
                (actions.item(it) as Element).getAttributeNS(androidNs, "name") == "android.intent.action.MAIN"
            }
            val launcher = (0 until categories.length).any {
                (categories.item(it) as Element).getAttributeNS(androidNs, "name") == "android.intent.category.LAUNCHER"
            }
            main && launcher
        }
        assertTrue("the manifest must declare visibility of MAIN/LAUNCHER apps", declaresLauncherQuery)
    }

    /** AI Handoff (design §5.11): without these, Android 11+ hides every share target from the probe. */
    @Test fun shareTextTargetsAreVisible() {
        val manifest = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
        val intents = (manifest.getElementsByTagName("queries").item(0) as Element).getElementsByTagName("intent")
        fun declares(action: String) = (0 until intents.length).any { i ->
            val intent = intents.item(i) as Element
            val actions = intent.getElementsByTagName("action")
            val data = intent.getElementsByTagName("data")
            (0 until actions.length).any { (actions.item(it) as Element).getAttributeNS(androidNs, "name") == action } &&
                (0 until data.length).any { (data.item(it) as Element).getAttributeNS(androidNs, "mimeType") == "text/plain" }
        }
        assertTrue("SEND text/plain", declares("android.intent.action.SEND"))
        assertTrue("PROCESS_TEXT text/plain", declares("android.intent.action.PROCESS_TEXT"))
    }
}
