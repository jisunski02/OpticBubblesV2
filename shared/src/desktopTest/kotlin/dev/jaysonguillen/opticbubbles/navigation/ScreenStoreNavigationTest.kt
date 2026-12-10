package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.jaysonguillen.opticbubbles.ui.rememberScreenStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable internal data object ListScreenForStoreTest
@Serializable internal data object DetailScreenForStoreTest

/** A stand-in for a screen's store: it counts how often it was made and holds what the person did on the screen. */
private class CountingStoreForTest(val scope: CoroutineScope) {
    var taps by mutableStateOf(0)
}

/** Going from a screen to another and back must bring back the same store, with what the person had done on the screen, and not a fresh one that starts from nothing. */
@OptIn(ExperimentalTestApi::class)
class ScreenStoreNavigationTest {
    @Test
    fun theStoreOfAScreenSurvivesGoingToAnotherScreenAndBack() = runComposeUiTest {
        var made = 0
        setContent {
            val navController = rememberNavController()
            NavHost(navController, startDestination = ListScreenForStoreTest) {
                composable<ListScreenForStoreTest> {
                    val store = rememberScreenStore("list") { scope -> made++; CountingStoreForTest(scope) }
                    Column {
                        Button({ store.taps++ }) { Text("Tap ${store.taps}") }
                        Button({ navController.navigate(DetailScreenForStoreTest) }) { Text("Open detail") }
                    }
                }
                composable<DetailScreenForStoreTest> {
                    Button({ navController.popBackStack() }) { Text("Back") }
                }
            }
        }

        fun press(label: String) {
            onNodeWithText(label).performClick()
            Snapshot.sendApplyNotifications()
            waitForIdle()
        }
        press("Tap 0")
        press("Tap 1")
        press("Open detail")
        press("Back")

        onNodeWithText("Tap 2").assertExistsForTest()
        assertEquals(1, made, "the store was made once, not again on the way back")
    }

    @Test
    fun aStoreKeptWithPlainRememberIsLostOnTheWayBackWhichIsWhyScreensUseRememberScreenStore() = runComposeUiTest {
        var made = 0
        setContent {
            val navController = rememberNavController()
            NavHost(navController, startDestination = ListScreenForStoreTest) {
                composable<ListScreenForStoreTest> {
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    val store = androidx.compose.runtime.remember { made++; CountingStoreForTest(scope) }
                    Column {
                        Button({ store.taps++ }) { Text("Plain ${store.taps}") }
                        Button({ navController.navigate(DetailScreenForStoreTest) }) { Text("Open detail") }
                    }
                }
                composable<DetailScreenForStoreTest> { Button({ navController.popBackStack() }) { Text("Back") } }
            }
        }

        fun press(label: String) {
            onNodeWithText(label).performClick()
            Snapshot.sendApplyNotifications()
            waitForIdle()
        }
        press("Plain 0")
        press("Open detail")
        press("Back")

        onNodeWithText("Plain 0").assertExistsForTest()
        assertEquals(2, made, "a fresh store was made on the way back, and the tap was forgotten")
    }

    @Test
    fun aScreenShownOnItsOwnWithoutNavigationStillGetsAStore() = runComposeUiTest {
        var made = 0
        setContent {
            val store = rememberScreenStore("alone") { scope -> made++; CountingStoreForTest(scope) }
            Button({ store.taps++ }) { Text("Alone ${store.taps}") }
        }

        onNodeWithText("Alone 0").performClick()
        Snapshot.sendApplyNotifications()
        waitForIdle()

        onNodeWithText("Alone 1").assertExistsForTest()
        assertEquals(1, made)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsForTest() { assertExists() }
