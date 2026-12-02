package com.happypuppy.memorylights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.happypuppy.memorylights.domain.enums.ColorBlindShape
import com.happypuppy.memorylights.domain.enums.SimonButton
import com.happypuppy.memorylights.domain.enums.ThemeMode
import com.happypuppy.memorylights.ui.components.SimonPanel
import com.happypuppy.memorylights.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SimonPanelUiTest {

    @get:Rule
    val rule = createComposeRule()

    @Before
    fun setUp() {
        rule.enableAccessibilityChecks()
    }

    @Test
    fun pressAndDragOff_releasesCleanlyWithoutStuckState() {
        val touchStates = mutableListOf<Boolean>()

        rule.setContent {
            MyApplicationTheme(themeMode = ThemeMode.AMOLED) {
                SimonPanel(
                    color = SimonButton.GREEN.color,
                    colorName = "Green",
                    modifier = androidx.compose.ui.Modifier.size(140.dp),
                    onTouchStateChanged = { isPressed -> touchStates.add(isPressed) }
                )
            }
        }

        val pad = rule.onNodeWithContentDescription("Green button")
        pad.assertIsDisplayed()

        pad.performTouchInput {
            down(center)
            moveBy(Offset(600f, 600f))
            up()
        }
        rule.waitForIdle()

        assertTrue("Expected initial press event", touchStates.firstOrNull() == true)
        assertFalse("Expected final release event after drag-off", touchStates.last())
        assertEquals(listOf(true, false), touchStates)
    }

    @Test
    fun allVisualStatesAndThemes_passAccessibilityChecks_andReducedMotion() {
        var config by mutableStateOf(ThemeMode.AMOLED to false)

        rule.setContent {
            val (themeMode, reducedMotion) = config
            MyApplicationTheme(
                themeMode = themeMode,
                reducedMotionOverride = reducedMotion
            ) {
                Column(
                    modifier = androidx.compose.ui.Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SimonPanel(
                            color = SimonButton.GREEN.color,
                            colorName = "Green",
                            modifier = androidx.compose.ui.Modifier.size(120.dp)
                        )
                        SimonPanel(
                            color = SimonButton.RED.color,
                            colorName = "Red",
                            isLit = true,
                            modifier = androidx.compose.ui.Modifier.size(120.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SimonPanel(
                            color = SimonButton.YELLOW.color,
                            colorName = "Yellow",
                            userPressed = true,
                            modifier = androidx.compose.ui.Modifier.size(120.dp)
                        )
                        SimonPanel(
                            color = SimonButton.BLUE.color,
                            colorName = "Blue",
                            isLit = true,
                            colorBlindShape = ColorBlindShape.CROSS,
                            modifier = androidx.compose.ui.Modifier.size(120.dp)
                        )
                    }
                }
            }
        }

        listOf(
            ThemeMode.AMOLED to false,
            ThemeMode.LIGHT to false,
            ThemeMode.AMOLED to true
        ).forEach { nextConfig ->
            rule.runOnIdle { config = nextConfig }
            rule.waitForIdle()
            rule.onAllNodes(isRoot()).tryPerformAccessibilityChecks()
        }
    }
}
