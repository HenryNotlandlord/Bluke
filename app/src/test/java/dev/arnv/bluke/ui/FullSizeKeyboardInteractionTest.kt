package dev.arnv.bluke.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import dev.arnv.bluke.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h360dp-land-xhdpi", sdk = [36])
class FullSizeKeyboardInteractionTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    // Same sizing as FullSizeKeyboardView on an 800x360dp screen:
    // base unit = (360 - 24) / 6.25 = 53.76dp, plate origin = (6dp, 6dp) + 6dp padding.
    private val unitDp = 53.76f
    private val keyOriginXDp = 12f
    private val keyOriginYDp = 12f

    private fun setKeyboard(events: MutableList<Pair<Int, Boolean>>) {
        composeTestRule.setContent {
            MyApplicationTheme {
                FullSizeKeyboardView(
                    theme = KeyboardThemeCatalog.defaultTheme,
                    characterLayout = KeyboardCharacterLayout.US_QWERTY,
                    activePressedKeys = emptyList(),
                    isCapsLockActive = false,
                    isNumLockActive = true,
                    isScrollLockActive = false,
                    onKeyPressChange = { code, press -> events.add(code to press) },
                )
            }
        }
    }

    @Test
    fun quickTapSendsPressAndReleaseForVisibleKey() {
        val events = mutableListOf<Pair<Int, Boolean>>()
        setKeyboard(events)

        composeTestRule.onNodeWithTag("full_size_keyboard_scroll").performTouchInput {
            val escCenter = Offset(
                (keyOriginXDp + unitDp * 0.5f).dp.toPx(),
                (keyOriginYDp + unitDp * 0.5f).dp.toPx(),
            )
            down(escCenter)
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(
            listOf(KeyboardLayouts.KEY_ESC to true, KeyboardLayouts.KEY_ESC to false),
            events,
        )
    }

    @Test
    fun twoFingerChordPressesModifierAndKeyTogether() {
        val events = mutableListOf<Pair<Int, Boolean>>()
        setKeyboard(events)

        composeTestRule.onNodeWithTag("full_size_keyboard_scroll").performTouchInput {
            val leftShift = Offset(
                (keyOriginXDp + unitDp * 1.125f).dp.toPx(),
                (keyOriginYDp + unitDp * 4.75f).dp.toPx(),
            )
            val aKey = Offset(
                (keyOriginXDp + unitDp * 2.25f).dp.toPx(),
                (keyOriginYDp + unitDp * 3.75f).dp.toPx(),
            )
            down(0, leftShift)
            down(1, aKey)
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        assertEquals(
            listOf(
                KeyboardLayouts.MOD_LSHIFT to true,
                KeyboardLayouts.KEY_A to true,
                KeyboardLayouts.KEY_A to false,
                KeyboardLayouts.MOD_LSHIFT to false,
            ),
            events,
        )
    }

    @Test
    fun horizontalDragScrollsWithoutSendingAKey() {
        val events = mutableListOf<Pair<Int, Boolean>>()
        setKeyboard(events)
        val scrollNode = composeTestRule.onNodeWithTag("full_size_keyboard_scroll")
        val before = scrollNode.fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
            ?.value?.invoke() ?: 0f

        scrollNode.performTouchInput {
            swipe(
                start = Offset(700.dp.toPx(), 180.dp.toPx()),
                end = Offset(100.dp.toPx(), 180.dp.toPx()),
                durationMillis = 250,
            )
        }
        composeTestRule.waitForIdle()

        val after = scrollNode.fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
            ?.value?.invoke() ?: 0f
        assertTrue("Expected keyboard to scroll right, before=$before after=$after", after > before)
        assertTrue("Scrolling should not send key presses, got $events", events.isEmpty())
    }
}
