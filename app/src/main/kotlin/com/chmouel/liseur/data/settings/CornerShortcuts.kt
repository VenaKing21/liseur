package com.chmouel.liseur.data.settings

import android.util.Log

/** Physical screen corner of the reading viewport (independent of layout direction). */
enum class CornerPosition(val id: String) {
    TOP_LEFT("top_left"),
    TOP_RIGHT("top_right"),
    BOTTOM_LEFT("bottom_left"),
    BOTTOM_RIGHT("bottom_right"),
    ;

    companion object {
        fun fromId(id: String): CornerPosition? = entries.firstOrNull { it.id == id }
    }
}

/** Non-swipe gesture trigger supported on each reading corner. */
enum class CornerTrigger(val id: String) {
    SINGLE_TAP("single_tap"),
    LONG_PRESS("long_press"),
    DOUBLE_TAP("double_tap"),
    ;

    companion object {
        fun fromId(id: String): CornerTrigger? = entries.firstOrNull { it.id == id }
    }
}

/** Closed catalog of reader actions assignable to corner shortcuts. */
enum class CornerShortcutAction(val id: String) {
    NONE("none"),
    OPEN_BOOKMARKS("open_bookmarks"),
    GO_TO_REFERENCE_BOOKMARK("go_to_reference"),
    PING_PONG_JUMP_BACK("ping_pong_jump_back"),
    HISTORY_BACK("history_back"),
    TOGGLE_BOOKMARK("toggle_bookmark"),
    OPEN_CONTENTS("open_contents"),
    ;

    companion object {
        fun fromId(id: String): CornerShortcutAction? = entries.firstOrNull { it.id == id }
    }
}

/** Shortcut actions bound to one physical viewport corner. */
data class CornerBinding(
    val singleTap: CornerShortcutAction = CornerShortcutAction.NONE,
    val longPress: CornerShortcutAction = CornerShortcutAction.NONE,
    val doubleTap: CornerShortcutAction = CornerShortcutAction.NONE,
) {
    val hasAnyAction: Boolean
        get() = singleTap != CornerShortcutAction.NONE ||
            longPress != CornerShortcutAction.NONE ||
            doubleTap != CornerShortcutAction.NONE

    val needsDoubleTapDisambiguation: Boolean
        get() = doubleTap != CornerShortcutAction.NONE

    val needsLongPressHold: Boolean
        get() = longPress != CornerShortcutAction.NONE

    fun actionFor(trigger: CornerTrigger): CornerShortcutAction = when (trigger) {
        CornerTrigger.SINGLE_TAP -> singleTap
        CornerTrigger.LONG_PRESS -> longPress
        CornerTrigger.DOUBLE_TAP -> doubleTap
    }

    fun withAction(trigger: CornerTrigger, action: CornerShortcutAction): CornerBinding = when (trigger) {
        CornerTrigger.SINGLE_TAP -> copy(singleTap = action)
        CornerTrigger.LONG_PRESS -> copy(longPress = action)
        CornerTrigger.DOUBLE_TAP -> copy(doubleTap = action)
    }

    companion object {
        val None = CornerBinding()
    }
}

/**
 * Per-corner shortcut configuration across all 4 physical reader corners.
 *
 * Stored compactly under a single preference key (`corner_shortcuts`) as
 * semicolon-separated `<cornerId>=<singleId>,<longId>,<doubleId>` clauses
 * in canonical [CornerPosition] order. Kept strictly local to the device
 * (excluded from `SyncableSettings`, per ADR-0009).
 */
data class CornerShortcuts(
    val topLeft: CornerBinding = CornerBinding.None,
    val topRight: CornerBinding = CornerBinding.None,
    val bottomLeft: CornerBinding = CornerBinding.None,
    val bottomRight: CornerBinding = CornerBinding.None,
) {
    fun bindingFor(corner: CornerPosition): CornerBinding = when (corner) {
        CornerPosition.TOP_LEFT -> topLeft
        CornerPosition.TOP_RIGHT -> topRight
        CornerPosition.BOTTOM_LEFT -> bottomLeft
        CornerPosition.BOTTOM_RIGHT -> bottomRight
    }

    fun actionFor(corner: CornerPosition, trigger: CornerTrigger): CornerShortcutAction =
        bindingFor(corner).actionFor(trigger)

    fun withAction(
        corner: CornerPosition,
        trigger: CornerTrigger,
        action: CornerShortcutAction,
    ): CornerShortcuts = when (corner) {
        CornerPosition.TOP_LEFT -> copy(topLeft = topLeft.withAction(trigger, action))
        CornerPosition.TOP_RIGHT -> copy(topRight = topRight.withAction(trigger, action))
        CornerPosition.BOTTOM_LEFT -> copy(bottomLeft = bottomLeft.withAction(trigger, action))
        CornerPosition.BOTTOM_RIGHT -> copy(bottomRight = bottomRight.withAction(trigger, action))
    }

    fun hasAnyDoubleTap(): Boolean =
        CornerPosition.entries.any { bindingFor(it).needsDoubleTapDisambiguation }

    fun encode(): String = CornerPosition.entries.joinToString(";") { corner ->
        val b = bindingFor(corner)
        "${corner.id}=${b.singleTap.id},${b.longPress.id},${b.doubleTap.id}"
    }

    companion object {
        private const val TAG = "CornerShortcuts"

        /** Preserved for upgrades from `<= 0.39.0` to leave legacy behavior untouched. */
        val AllDisabled = CornerShortcuts()

        /** Factory defaults for fresh installs (`Double-Tap = NONE` for zero tap delay). */
        val FreshInstallDefaults = CornerShortcuts(
            topLeft = CornerBinding(
                longPress = CornerShortcutAction.GO_TO_REFERENCE_BOOKMARK,
            ),
            topRight = CornerBinding(
                singleTap = CornerShortcutAction.TOGGLE_BOOKMARK,
                longPress = CornerShortcutAction.OPEN_BOOKMARKS,
            ),
            bottomLeft = CornerBinding(
                longPress = CornerShortcutAction.PING_PONG_JUMP_BACK,
            ),
            bottomRight = CornerBinding(
                longPress = CornerShortcutAction.OPEN_CONTENTS,
            ),
        )

        /**
         * Lenient runtime decoder: absent/blank resolves to [FreshInstallDefaults];
         * unknown clauses/tokens log a warning and fall back to [CornerShortcutAction.NONE]
         * per affected slot without discarding valid corners.
         */
        fun decode(
            raw: String?,
            onWarn: (String) -> Unit = { msg -> runCatching { Log.w(TAG, msg) } },
        ): CornerShortcuts {
            if (raw.isNullOrBlank()) return FreshInstallDefaults
            var result = AllDisabled
            for (entry in raw.split(";")) {
                val trimmed = entry.trim()
                if (trimmed.isEmpty()) continue
                val eq = trimmed.indexOf('=')
                if (eq <= 0 || eq == trimmed.lastIndex) {
                    onWarn("Ignoring malformed corner shortcut clause: '$trimmed'")
                    continue
                }
                val cornerId = trimmed.substring(0, eq).trim()
                val corner = CornerPosition.fromId(cornerId)
                if (corner == null) {
                    onWarn("Ignoring unknown corner shortcut position: '$cornerId'")
                    continue
                }
                val actionTokens = trimmed.substring(eq + 1).split(",")
                if (actionTokens.size != 3) {
                    onWarn("Ignoring malformed trigger tuple for $cornerId: '${trimmed.substring(eq + 1)}'")
                    continue
                }
                val single = parseLenientAction(actionTokens[0], cornerId, "single_tap", onWarn)
                val longPress = parseLenientAction(actionTokens[1], cornerId, "long_press", onWarn)
                val doubleTap = parseLenientAction(actionTokens[2], cornerId, "double_tap", onWarn)
                result = when (corner) {
                    CornerPosition.TOP_LEFT -> result.copy(topLeft = CornerBinding(single, longPress, doubleTap))
                    CornerPosition.TOP_RIGHT -> result.copy(topRight = CornerBinding(single, longPress, doubleTap))
                    CornerPosition.BOTTOM_LEFT -> result.copy(bottomLeft = CornerBinding(single, longPress, doubleTap))
                    CornerPosition.BOTTOM_RIGHT -> result.copy(bottomRight = CornerBinding(single, longPress, doubleTap))
                }
            }
            return result
        }

        private fun parseLenientAction(
            token: String,
            cornerId: String,
            trigger: String,
            onWarn: (String) -> Unit,
        ): CornerShortcutAction {
            val id = token.trim()
            return CornerShortcutAction.fromId(id) ?: run {
                onWarn("Ignoring unknown corner shortcut action '$id' for $cornerId.$trigger")
                CornerShortcutAction.NONE
            }
        }

        /**
         * Strict decoder used by backup archive validation.
         *
         * Rejects blank strings, malformed syntax, duplicate or missing corners,
         * unknown corner names, incomplete trigger tuples, and unknown action IDs.
         */
        fun decodeStrict(raw: String): CornerShortcuts {
            require(raw.isNotBlank()) { "corner_shortcuts must not be blank" }
            val clauses = raw.split(";")
            require(clauses.size == CornerPosition.entries.size) {
                "corner_shortcuts must specify all ${CornerPosition.entries.size} corners"
            }
            val parsed = LinkedHashMap<CornerPosition, CornerBinding>(CornerPosition.entries.size)
            for (clause in clauses) {
                val eq = clause.indexOf('=')
                require(eq > 0 && eq < clause.lastIndex) { "Malformed corner shortcut clause: '$clause'" }
                val cornerId = clause.substring(0, eq)
                val corner = CornerPosition.fromId(cornerId)
                    ?: throw IllegalArgumentException("Unknown corner shortcut position: '$cornerId'")
                require(!parsed.containsKey(corner)) { "Duplicate corner shortcut position: '$cornerId'" }
                val triggers = clause.substring(eq + 1).split(",")
                require(triggers.size == 3) { "Corner '$cornerId' must have exactly 3 triggers" }
                val single = CornerShortcutAction.fromId(triggers[0])
                    ?: throw IllegalArgumentException("Unknown corner shortcut action: '${triggers[0]}'")
                val longPress = CornerShortcutAction.fromId(triggers[1])
                    ?: throw IllegalArgumentException("Unknown corner shortcut action: '${triggers[1]}'")
                val doubleTap = CornerShortcutAction.fromId(triggers[2])
                    ?: throw IllegalArgumentException("Unknown corner shortcut action: '${triggers[2]}'")
                parsed[corner] = CornerBinding(single, longPress, doubleTap)
            }
            require(parsed.size == CornerPosition.entries.size) { "Missing corner shortcut entries" }
            return CornerShortcuts(
                topLeft = parsed.getValue(CornerPosition.TOP_LEFT),
                topRight = parsed.getValue(CornerPosition.TOP_RIGHT),
                bottomLeft = parsed.getValue(CornerPosition.BOTTOM_LEFT),
                bottomRight = parsed.getValue(CornerPosition.BOTTOM_RIGHT),
            )
        }
    }
}
