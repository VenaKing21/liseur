package com.chmouel.liseur.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CornerShortcutsTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `encode and decodeStrict round trip custom shortcuts`() {
        val custom = CornerShortcuts(
            topLeft = CornerBinding(
                singleTap = CornerShortcutAction.OPEN_BOOKMARKS,
                longPress = CornerShortcutAction.GO_TO_REFERENCE_BOOKMARK,
                doubleTap = CornerShortcutAction.NONE,
            ),
            topRight = CornerBinding(
                singleTap = CornerShortcutAction.TOGGLE_BOOKMARK,
                longPress = CornerShortcutAction.OPEN_CONTENTS,
                doubleTap = CornerShortcutAction.HISTORY_BACK,
            ),
            bottomLeft = CornerBinding(
                singleTap = CornerShortcutAction.NONE,
                longPress = CornerShortcutAction.PING_PONG_JUMP_BACK,
                doubleTap = CornerShortcutAction.NONE,
            ),
            bottomRight = CornerBinding(
                singleTap = CornerShortcutAction.GO_TO_REFERENCE_BOOKMARK,
                longPress = CornerShortcutAction.NONE,
                doubleTap = CornerShortcutAction.PING_PONG_JUMP_BACK,
            ),
        )
        val encoded = custom.encode()
        assertEquals(custom, CornerShortcuts.decodeStrict(encoded))
        assertEquals(custom, CornerShortcuts.decode(encoded))
    }

    @Test
    fun `decode resolves null or blank to fresh install defaults without double tap delay`() {
        assertEquals(CornerShortcuts.FreshInstallDefaults, CornerShortcuts.decode(null))
        assertEquals(CornerShortcuts.FreshInstallDefaults, CornerShortcuts.decode("   "))
        assertFalse(CornerShortcuts.FreshInstallDefaults.hasAnyDoubleTap())
        assertEquals(
            CornerShortcutAction.TOGGLE_BOOKMARK,
            CornerShortcuts.FreshInstallDefaults.actionFor(CornerPosition.TOP_RIGHT, CornerTrigger.SINGLE_TAP),
        )
        assertEquals(
            CornerShortcutAction.OPEN_BOOKMARKS,
            CornerShortcuts.FreshInstallDefaults.actionFor(CornerPosition.TOP_RIGHT, CornerTrigger.LONG_PRESS),
        )
        assertEquals(
            CornerShortcutAction.GO_TO_REFERENCE_BOOKMARK,
            CornerShortcuts.FreshInstallDefaults.actionFor(CornerPosition.TOP_LEFT, CornerTrigger.LONG_PRESS),
        )
        assertEquals(
            CornerShortcutAction.PING_PONG_JUMP_BACK,
            CornerShortcuts.FreshInstallDefaults.actionFor(CornerPosition.BOTTOM_LEFT, CornerTrigger.LONG_PRESS),
        )
        assertEquals(
            CornerShortcutAction.OPEN_CONTENTS,
            CornerShortcuts.FreshInstallDefaults.actionFor(CornerPosition.BOTTOM_RIGHT, CornerTrigger.LONG_PRESS),
        )
    }

    @Test
    fun `decode ignores malformed tokens with warning while preserving valid slots`() {
        val warnings = mutableListOf<String>()
        val decoded = CornerShortcuts.decode(
            raw = "top_left=open_bookmarks,bogus_action,none;bogus_corner=none,none,none;top_right=toggle_bookmark,none,history_back",
            onWarn = { warnings += it },
        )
        assertEquals(CornerShortcutAction.OPEN_BOOKMARKS, decoded.topLeft.singleTap)
        assertEquals(CornerShortcutAction.NONE, decoded.topLeft.longPress)
        assertEquals(CornerShortcutAction.TOGGLE_BOOKMARK, decoded.topRight.singleTap)
        assertEquals(CornerShortcutAction.HISTORY_BACK, decoded.topRight.doubleTap)
        assertEquals(2, warnings.size)
    }

    @Test
    fun `decodeStrict rejects malformed or incomplete corner shortcut strings`() {
        val invalidInputs = listOf(
            "",
            "   ",
            "top_left=none,none,none", // missing 3 corners
            "top_left=none,none,none;top_left=none,none,none;bottom_left=none,none,none;bottom_right=none,none,none", // duplicate
            "top_left=none,none;top_right=none,none,none;bottom_left=none,none,none;bottom_right=none,none,none", // wrong arity
            "top_left=swipe_up,none,none;top_right=none,none,none;bottom_left=none,none,none;bottom_right=none,none,none", // unknown action
            "center=none,none,none;top_right=none,none,none;bottom_left=none,none,none;bottom_right=none,none,none", // unknown corner
        )
        for (raw in invalidInputs) {
            assertThrows(IllegalArgumentException::class.java) {
                CornerShortcuts.decodeStrict(raw)
            }
        }
    }

    @Test
    fun `fresh install migration marks migrated without writing corner_shortcuts and survives second launch`() = runTest {
        val file = folder.newFile("fresh-app.preferences_pb")
        var readerPrefsCreatedAfterBoot = false
        val store1 = PreferenceDataStoreFactory.create(
            migrations = listOf(CornerShortcutsMigration { readerPrefsCreatedAfterBoot }),
            produceFile = { file },
        )
        val repo1 = AppSettingsRepository(store1)

        // First launch: fresh install keeps corner_shortcuts absent and resolves FreshInstallDefaults.
        assertEquals(CornerShortcuts.FreshInstallDefaults, repo1.current().cornerShortcuts)
        val storedAfterBoot1 = store1.data.first()
        assertTrue(storedAfterBoot1[CornerShortcutsMigration.MIGRATED_KEY] == true)
        assertNull(storedAfterBoot1[CornerShortcutsMigration.SHORTCUTS_KEY])
        // Backup leaves unset corner_shortcuts absent.
        assertFalse(repo1.backupValues().has("corner_shortcuts"))

        // Reader opens (creates reader_preferences) and user modifies another app preference.
        readerPrefsCreatedAfterBoot = true
        repo1.setScrollMode(true)

        // Simulated second process launch re-evaluating produceMigrations:
        val store2 = PreferenceDataStoreFactory.create(
            migrations = listOf(CornerShortcutsMigration { readerPrefsCreatedAfterBoot }),
            produceFile = { file },
        )
        val repo2 = AppSettingsRepository(store2)
        assertEquals(CornerShortcuts.FreshInstallDefaults, repo2.current().cornerShortcuts)
        assertNull(store2.data.first()[CornerShortcutsMigration.SHORTCUTS_KEY])
    }

    @Test
    fun `upgrade migration preserves all NONE when store non empty or reader_preferences preexists`() = runTest {
        val file1 = folder.newFile("upgrade-store.preferences_pb")
        val preStore = PreferenceDataStoreFactory.create { file1 }
        preStore.edit { it[booleanPreferencesKey("scroll_mode")] = true }

        val migrated1 = PreferenceDataStoreFactory.create(
            migrations = listOf(CornerShortcutsMigration { false }),
            produceFile = { file1 },
        )
        assertEquals(CornerShortcuts.AllDisabled, AppSettingsRepository(migrated1).current().cornerShortcuts)
        assertEquals(
            CornerShortcuts.AllDisabled.encode(),
            migrated1.data.first()[CornerShortcutsMigration.SHORTCUTS_KEY],
        )

        // Even with empty app_settings map, pre-existing reader_preferences / prior APK update flags upgrade:
        val file2 = folder.newFile("upgrade-empty-app.preferences_pb")
        val migrated2 = PreferenceDataStoreFactory.create(
            migrations = listOf(CornerShortcutsMigration { true }),
            produceFile = { file2 },
        )
        assertEquals(CornerShortcuts.AllDisabled, AppSettingsRepository(migrated2).current().cornerShortcuts)
    }

    @Test
    fun `setters reset clear and backup preserve unset absent and restore leaves missing untouched`() = runTest {
        val store = PreferenceDataStoreFactory.create { folder.newFile("ops-app.preferences_pb") }
        val repo = AppSettingsRepository(store)

        repo.setCornerShortcut(CornerPosition.TOP_LEFT, CornerTrigger.DOUBLE_TAP, CornerShortcutAction.HISTORY_BACK)
        val custom = repo.current().cornerShortcuts
        assertEquals(CornerShortcutAction.HISTORY_BACK, custom.topLeft.doubleTap)
        assertTrue(custom.hasAnyDoubleTap())
        assertTrue(repo.backupValues().has("corner_shortcuts"))

        // Annotation-only or partial restore with missing corner_shortcuts leaves destination intact.
        repo.restoreBackupValues(JSONObject())
        assertEquals(custom, repo.current().cornerShortcuts)

        repo.clearAllCornerShortcuts()
        assertEquals(CornerShortcuts.AllDisabled, repo.current().cornerShortcuts)

        repo.resetCornerShortcutsToDefaults()
        assertEquals(CornerShortcuts.FreshInstallDefaults, repo.current().cornerShortcuts)
        assertNull(store.data.first()[CornerShortcutsMigration.SHORTCUTS_KEY])
    }

    @Test
    fun `corner_shortcuts is excluded from SyncableSettings and internal migration marker from backup`() = runTest {
        val app = AppSettingsRepository(
            PreferenceDataStoreFactory.create(
                migrations = listOf(CornerShortcutsMigration { false }),
                produceFile = { folder.newFile("sync-check-app.preferences_pb") },
            ),
        )
        val reader = ReaderPreferencesRepository(
            PreferenceDataStoreFactory.create { folder.newFile("sync-check-reader.preferences_pb") },
        )
        val keys = syncableSettings(app, reader).map { it.key }.toSet()
        assertFalse("corner_shortcuts" in keys)
        assertFalse(APP_BACKUP_TYPES.containsKey("corner_shortcuts_migrated"))
        assertTrue(APP_BACKUP_TYPES.containsKey("corner_shortcuts"))
        assertFalse(app.backupValues().has("corner_shortcuts_migrated"))
    }
}
