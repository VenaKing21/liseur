package com.chmouel.liseur.drive

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.chmouel.liseur.data.db.Book
import com.chmouel.liseur.data.db.BookNavigationState
import com.chmouel.liseur.data.db.DownloadState
import com.chmouel.liseur.data.db.LiseurDatabase
import com.chmouel.liseur.data.db.WorkAlias
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(sdk = [35], application = Application::class)
@RunWith(RobolectricTestRunner::class)
class DriveWorkIdentityNavigationStateTest {

    private lateinit var liseurDb: LiseurDatabase
    private lateinit var driveDb: DriveSyncDatabase
    private lateinit var identity: DriveWorkIdentity

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        liseurDb = Room.inMemoryDatabaseBuilder(ctx, LiseurDatabase::class.java).build()
        driveDb = Room.inMemoryDatabaseBuilder(ctx, DriveSyncDatabase::class.java).build()
        identity = DriveWorkIdentity(
            database = liseurDb,
            store = driveDb,
            fingerprintStore = null,
            clock = { 1_000L },
        )
    }

    @After
    fun tearDown() {
        driveDb.close()
        liseurDb.close()
    }

    private fun book(url: String) = Book(
        url = url,
        title = "Title",
        author = "Author",
        coverPath = null,
        source = null,
        addedAt = 100L,
        lastOpenedAt = null,
        localUri = url,
        downloadState = DownloadState.DOWNLOADED,
        workId = null,
        fileTitle = "Title",
        fileAuthor = "Author",
        fileMetadataChecked = true,
    )

    @Test
    fun `reattachHiddenHistory moves and merges book_navigation_state without PK collision`() = runTest {
        val perm = "perm-nav"
        val peerId = DriveLibrarySync.accountPeerId(perm)
        val hidden = "${DRIVE_BOOK_URL_PREFIX}isbn:9780000000001"
        val target = "file:///target.epub"
        liseurDb.bookDao().upsert(book(target))
        liseurDb.workIdentityDao().upsert(
            WorkAlias(
                bookUrl = target,
                peerId = peerId,
                workId = "isbn:9780000000001",
                confidence = WorkAlias.HIGH,
                confirmed = true,
                resolvedAt = 1L,
            ),
        )

        val navDao = liseurDb.bookNavigationStateDao()
        val entryJson = """[{"href":"ch1.xhtml","type":"application/xhtml+xml","locations":{"position":5}}]"""
        // Case 1: target has no row yet -> hidden row moves cleanly.
        navDao.upsert(BookNavigationState(hidden, entryJson, cursorIndex = 0, alternateIndex = -1, pinnedBookmarkId = "pin-1", updatedAt = 50L))
        identity.reattachHiddenHistory(perm)
        assertNull(navDao.get(hidden))
        val moved = requireNotNull(navDao.get(target))
        assertEquals("pin-1", moved.pinnedBookmarkId)
        assertEquals(entryJson, moved.historyEntriesJson)

        // Case 2: target already exists with non-empty history but no pin -> non-destructive merge adopts missing pin only.
        val targetEntryJson = """[{"href":"ch2.xhtml","type":"application/xhtml+xml","locations":{"position":10}}]"""
        navDao.upsert(BookNavigationState(target, targetEntryJson, cursorIndex = 0, alternateIndex = -1, pinnedBookmarkId = null, updatedAt = 90L))
        navDao.upsert(BookNavigationState(hidden, entryJson, cursorIndex = 0, alternateIndex = -1, pinnedBookmarkId = "pin-adopted", updatedAt = 40L))
        identity.reattachHiddenHistory(perm)
        assertNull(navDao.get(hidden))
        val merged = requireNotNull(navDao.get(target))
        assertEquals(targetEntryJson, merged.historyEntriesJson)
        assertEquals(90L, merged.updatedAt)
        assertEquals("pin-adopted", merged.pinnedBookmarkId)
    }
}
