package com.chmouel.liseur.reader.chrome

import com.chmouel.liseur.data.settings.CornerPosition
import com.chmouel.liseur.data.settings.CornerShortcutAction
import com.chmouel.liseur.data.settings.CornerShortcuts

/**
 * Pure coordination helper for late-claim corner `Long-Press` arbitration and
 * Readium WebView selection suppression windows inside [ReaderScreen].
 */
class CornerGestureArbiter {
    @Volatile
    var longPressOwnedSerial: Int = -1
        private set

    @Volatile
    var suppressedSelectionSerial: Int = -1
        private set

    @Volatile
    var suppressedUntilUptimeMs: Long = 0L
        private set

    fun beginTouch() {
        longPressOwnedSerial = -1
    }

    /** Returns the bound `Long-Press` action if `(x, y)` lies inside an active corner. */
    fun longPressActionAt(
        x: Float,
        y: Float,
        layout: CornerLayout,
        shortcuts: CornerShortcuts,
        active: Boolean,
    ): Pair<CornerPosition, CornerShortcutAction>? {
        if (!active) return null
        val corner = layout.cornerAt(x, y) ?: return null
        val action = shortcuts.bindingFor(corner).longPress
        if (action == CornerShortcutAction.NONE) return null
        return corner to action
    }

    /** Marks [touchSerial] as claimed by a corner `Long-Press` and opens a `90 ms` selection-suppression window. */
    fun claimLongPress(touchSerial: Int, uptimeMs: Long, settleMs: Long = SELECTION_SUPPRESS_MS) {
        longPressOwnedSerial = touchSerial
        suppressedSelectionSerial = touchSerial
        suppressedUntilUptimeMs = uptimeMs + settleMs
    }

    fun isLongPressOwnedFor(touchSerial: Int): Boolean =
        longPressOwnedSerial == touchSerial

    fun shouldSuppressSelection(touchSerial: Int, uptimeMs: Long): Boolean =
        suppressedSelectionSerial == touchSerial && uptimeMs <= suppressedUntilUptimeMs

    companion object {
        const val SELECTION_SUPPRESS_MS = 90L

        fun isShortcutEnvironmentActive(
            showingEnd: Boolean,
            chromeVisible: Boolean,
            focusReadingActive: Boolean,
            viewedImageOpen: Boolean,
            noteShowing: Boolean,
            extendingSelection: Boolean,
            blockedByDialog: Boolean,
        ): Boolean =
            !showingEnd &&
                !chromeVisible &&
                !focusReadingActive &&
                !viewedImageOpen &&
                !noteShowing &&
                !extendingSelection &&
                !blockedByDialog
    }
}
