package com.chmouel.liseur.reader.chrome

import com.chmouel.liseur.data.settings.CornerPosition
import com.chmouel.liseur.data.settings.CornerShortcutAction
import com.chmouel.liseur.data.settings.CornerShortcuts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Buffers `Double-Tap` corner disambiguation when `doubleTap != NONE`, while
 * dispatching `Single-Tap` (or fallback tap-zone actions) immediately when
 * `doubleTap == NONE` (`zero double-tap disambiguation delay`).
 */
class CornerTapDispatcher(
    private val scope: CoroutineScope,
    private val doubleTapTimeoutMillis: () -> Long,
    private val isActive: () -> Boolean,
    private val onShortcutAction: (CornerPosition, CornerShortcutAction) -> Unit,
    private val onFallbackTap: () -> Unit,
) {
    private var pendingCorner: CornerPosition? = null
    private var pendingJob: Job? = null

    fun cancelPending() {
        pendingJob?.cancel()
        pendingJob = null
        pendingCorner = null
    }

    /**
     * Handles a quick tap resolved at outer-`Box` coordinates `(x, y)` inside
     * [layout] (after DOM links and `SpokenMarkTaps` declined to consume it).
     *
     * Returns `true` if handled as a corner shortcut (or buffered for one);
     * returns `false` if `(x, y)` does not lie in an active corner that alters
     * normal [ReaderTapZones] execution (i.e. non-corner or `singleTap == NONE && doubleTap == NONE`).
     */
    fun onTap(
        x: Float,
        y: Float,
        layout: CornerLayout,
        shortcuts: CornerShortcuts,
        fallbackAction: () -> Unit = onFallbackTap,
    ): Boolean {
        if (!isActive()) {
            cancelPending()
            return false
        }
        val corner = layout.cornerAt(x, y) ?: run {
            cancelPending()
            return false
        }
        val binding = shortcuts.bindingFor(corner)
        if (!binding.needsDoubleTapDisambiguation) {
            cancelPending()
            val single = binding.singleTap
            if (single == CornerShortcutAction.NONE) {
                return false
            }
            onShortcutAction(corner, single)
            return true
        }

        // Second tap on the same buffered corner within the timeout fires doubleTap.
        if (pendingCorner == corner && pendingJob?.isActive == true) {
            cancelPending()
            onShortcutAction(corner, binding.doubleTap)
            return true
        }

        cancelPending()
        pendingCorner = corner
        val single = binding.singleTap
        pendingJob = scope.launch {
            delay(doubleTapTimeoutMillis().coerceAtLeast(1L))
            pendingCorner = null
            pendingJob = null
            if (!isActive()) return@launch
            if (single != CornerShortcutAction.NONE) {
                onShortcutAction(corner, single)
            } else {
                fallbackAction()
            }
        }
        return true
    }
}
