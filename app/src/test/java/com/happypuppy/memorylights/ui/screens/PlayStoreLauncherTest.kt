package com.happypuppy.memorylights.ui.screens

import android.content.ActivityNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayStoreLauncherTest {

    @Test
    fun openPlayStore_launchesMarketUriFirst() {
        val launched = mutableListOf<String>()
        var unavailableCount = 0

        openPlayStore(
            packageName = "com.happypuppy.memorylights",
            launchUri = { uri -> launched.add(uri) },
            onUnavailable = { unavailableCount++ },
        )

        assertEquals(listOf("market://details?id=com.happypuppy.memorylights"), launched)
        assertEquals(0, unavailableCount)
    }

    @Test
    fun openPlayStore_fallsBackToWebUrlWhenMarketUnavailable() {
        val launched = mutableListOf<String>()
        var unavailableCount = 0

        openPlayStore(
            packageName = "com.happypuppy.memorylights",
            launchUri = { uri ->
                launched.add(uri)
                if (uri.startsWith("market://")) {
                    throw ActivityNotFoundException()
                }
            },
            onUnavailable = { unavailableCount++ },
        )

        assertEquals(
            listOf(
                "market://details?id=com.happypuppy.memorylights",
                "https://play.google.com/store/apps/details?id=com.happypuppy.memorylights",
            ),
            launched,
        )
        assertEquals(0, unavailableCount)
    }

    @Test
    fun openPlayStore_handlesUnavailableFallbackWithoutCrashing() {
        val launched = mutableListOf<String>()
        var unavailableCount = 0

        openPlayStore(
            packageName = "com.happypuppy.memorylights",
            launchUri = { uri ->
                launched.add(uri)
                throw ActivityNotFoundException()
            },
            onUnavailable = { unavailableCount++ },
        )

        assertEquals(
            listOf(
                "market://details?id=com.happypuppy.memorylights",
                "https://play.google.com/store/apps/details?id=com.happypuppy.memorylights",
            ),
            launched,
        )
        assertEquals(1, unavailableCount)
    }
}
