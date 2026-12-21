package io.github.theprismsystem.muninn.app

import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertContains

class ManifestTest {
    @Test
    fun declaresNotificationPermission() {
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val manifest = parser.parse(File("src/main/AndroidManifest.xml"))
        val nodes = manifest.getElementsByTagName("uses-permission")
        val permissions = (0 until nodes.length).map { (nodes.item(it) as Element).getAttribute("android:name") }

        assertContains(permissions, "android.permission.POST_NOTIFICATIONS")
    }
}
