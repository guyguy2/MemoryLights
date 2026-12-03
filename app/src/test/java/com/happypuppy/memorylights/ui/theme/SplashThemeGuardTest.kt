package com.happypuppy.memorylights.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Verifies that `Theme.MemoryLights.Starting` configures the Android 12+ splash screen
 * branding image and that the xxxhdpi dark-surface WebP asset exists and is non-empty.
 */
class SplashThemeGuardTest {

    @Test
    fun `starting theme sets windowSplashScreenBrandingImage`() {
        val themesFile = File("src/main/res/values/themes.xml")
        assertTrue("Missing ${themesFile.path}", themesFile.isFile)

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(themesFile)
        val styles = doc.getElementsByTagName("style")
        var startingStyle: Element? = null
        for (i in 0 until styles.length) {
            val style = styles.item(i) as Element
            if (style.getAttribute("name") == "Theme.MemoryLights.Starting") {
                startingStyle = style
                break
            }
        }
        assertNotNull("Theme.MemoryLights.Starting missing from themes.xml", startingStyle)

        val items = startingStyle!!.getElementsByTagName("item")
        var brandingValue: String? = null
        for (i in 0 until items.length) {
            val item = items.item(i) as Element
            if (item.getAttribute("name") == "android:windowSplashScreenBrandingImage") {
                brandingValue = item.textContent.trim()
                break
            }
        }
        assertEquals("@drawable/splash_branding_happy_puppy", brandingValue)
    }

    @Test
    fun `dark splash branding WebP asset exists in drawable-xxxhdpi`() {
        val branding = File("src/main/res/drawable-xxxhdpi/splash_branding_happy_puppy.webp")
        assertTrue("Missing or empty ${branding.path}", branding.isFile && branding.length() > 0L)
    }
}
