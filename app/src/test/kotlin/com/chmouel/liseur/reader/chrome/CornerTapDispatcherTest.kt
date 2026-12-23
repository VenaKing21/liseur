package com.chmouel.liseur.reader.chrome

import com.chmouel.liseur.data.settings.CornerBinding
import com.chmouel.liseur.data.settings.CornerPosition
import com.chmouel.liseur.data.settings.CornerShortcutAction
import com.chmouel.liseur.data.settings.CornerShortcuts
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CornerTapDispatcherTest {

    private val layout = CornerZones.compute(1000f, 1600f, density = 1f)

    @Test
    fun `single tap dispatches immediately with zero delay when doubleTap is NONE`() = runTest {
        val actions = mutableListOf<Pair<CornerPosition, CornerShortcutAction>>()
        var fallbackCount = 0
        val dispatcher = CornerTapDispatcher(
            scope = this,
            doubleTapTimeoutMillis = { 300L },
            isActive = { true },
            onShortcutAction = { c, a -> actions += c to a },
            onFallbackTap = { fallbackCount++ },
        )
        val shortcuts = CornerShortcuts(
            topLeft = CornerBinding(singleTap = CornerShortcutAction.OPEN_BOOKMARKS),
        )

        assertTrue(dispatcher.onTap(20f, 20f, layout, shortcuts))
        // Fired synchronously without waiting 300ms.
        assertEquals(listOf(CornerPosition.TOP_LEFT to CornerShortcutAction.OPEN_BOOKMARKS), actions)
        assertEquals(0, fallbackCount)

        // Corner with both singleTap == NONE and doubleTap == NONE declines so ReaderTapZones runs immediately.
        assertFalse(dispatcher.onTap(980f, 20f, layout, shortcuts))
    }

    @Test
    fun `double tap fires within window and cancels buffered single or fallback action`() = runTest {
        val actions = mutableListOf<Pair<CornerPosition, CornerShortcutAction>>()
        var fallbackCount = 0
        val dispatcher = CornerTapDispatcher(
            scope = this,
            doubleTapTimeoutMillis = { 300L },
            isActive = { true },
            onShortcutAction = { c, a -> actions += c to a },
            onFallbackTap = { fallbackCount++ },
        )
        val shortcuts = CornerShortcuts(
            bottomRight = CornerBinding(
                singleTap = CornerShortcutAction.NONE,
                doubleTap = CornerShortcutAction.PING_PONG_JUMP_BACK,
            ),
        )

        assertTrue(dispatcher.onTap(980f, 1580f, layout, shortcuts))
        advanceTimeBy(150L)
        assertEquals(0, fallbackCount)
        assertTrue(dispatcher.onTap(980f, 1580f, layout, shortcuts))
        advanceTimeBy(400L)
        runCurrent()

        assertEquals(listOf(CornerPosition.BOTTOM_RIGHT to CornerShortcutAction.PING_PONG_JUMP_BACK), actions)
        assertEquals(0, fallbackCount)
    }

    @Test
    fun `single tap fallback executes after timeout when no second tap arrives`() = runTest {
        val actions = mutableListOf<Pair<CornerPosition, CornerShortcutAction>>()
        var fallbackCount = 0
        val dispatcher = CornerTapDispatcher(
            scope = this,
            doubleTapTimeoutMillis = { 300L },
            isActive = { true },
            onShortcutAction = { c, a -> actions += c to a },
            onFallbackTap = { fallbackCount++ },
        )
        val shortcuts = CornerShortcuts(
            bottomRight = CornerBinding(
                singleTap = CornerShortcutAction.NONE,
                doubleTap = CornerShortcutAction.PING_PONG_JUMP_BACK,
            ),
        )

        assertTrue(dispatcher.onTap(980f, 1580f, layout, shortcuts))
        advanceTimeBy(300L)
        runCurrent()
        assertTrue(actions.isEmpty())
        assertEquals(1, fallbackCount)
    }

    @Test
    fun `cancelPending aborts buffered tap on pinch chrome or navigator disposal`() = runTest {
        val actions = mutableListOf<Pair<CornerPosition, CornerShortcutAction>>()
        var fallbackCount = 0
        var active = true
        val dispatcher = CornerTapDispatcher(
            scope = this,
            doubleTapTimeoutMillis = { 300L },
            isActive = { active },
            onShortcutAction = { c, a -> actions += c to a },
            onFallbackTap = { fallbackCount++ },
        )
        val shortcuts = CornerShortcuts(
            bottomLeft = CornerBinding(
                singleTap = CornerShortcutAction.OPEN_CONTENTS,
                doubleTap = CornerShortcutAction.HISTORY_BACK,
            ),
        )

        assertTrue(dispatcher.onTap(20f, 1580f, layout, shortcuts))
        active = false
        dispatcher.cancelPending()
        advanceTimeBy(400L)
        runCurrent()

        assertTrue(actions.isEmpty())
        assertEquals(0, fallbackCount)
    }
}
