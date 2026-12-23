package com.chmouel.liseur.reader

import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.chmouel.liseur.AppContainer
import com.chmouel.liseur.R
import com.chmouel.liseur.data.db.AnnotationKind
import com.chmouel.liseur.data.db.Book
import com.chmouel.liseur.data.db.BookAnnotation
import com.chmouel.liseur.data.db.BookNavigationState
import com.chmouel.liseur.data.settings.CornerShortcutAction
import java.io.File
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.mediatype.MediaType
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(sdk = [35], application = android.app.Application::class)
@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderCornerShortcutsTest {

    private val main = Executors.newSingleThreadExecutor { Thread(it, "corner-vm-main") }.asCoroutineDispatcher()

    private fun bookmark(
        id: String,
        bookId: String,
        href: String,
        progression: Double,
        createdAt: Long,
        spoken: Boolean = false,
    ): BookAnnotation {
        val loc = Locator(
            href = Url(href)!!,
            mediaType = MediaType.XHTML,
            locations = Locator.Locations(
                progression = progression,
                totalProgression = progression,
                otherLocations = if (spoken) mapOf("liseurSpokenBookmark" to true) else emptyMap(),
            ),
        )
        return BookAnnotation(
            id = id,
            bookId = bookId,
            kind = AnnotationKind.BOOKMARK.name,
            locatorJson = loc.toJSON().toString(),
            totalProgression = progression,
            createdAt = createdAt,
            updatedAt = createdAt * 1000,
        )
    }

    @Test
    fun `pinned bookmark fallback excludes spoken bookmarks clears stale pins and preserves ping pong across turns`() = runBlocking(main) {
        Dispatchers.setMain(main)
        val models = ViewModelStore()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            runCatching { WorkManager.getInstance(context) }.getOrElse {
                WorkManager.initialize(
                    context,
                    Configuration.Builder().setExecutor { it.run() }.build(),
                )
            }
            val container = AppContainer(context)
            val file = testEpub(context)
            val url = file.toURI().toString()
            container.database.bookDao().upsert(
                Book(url = url, title = "Corner Test", author = null, coverPath = null, source = null, addedAt = 0, lastOpenedAt = null),
            )
            val navDao = container.database.bookNavigationStateDao()
            val annotationDao = container.database.annotationDao()

            // Seed 2 user bookmarks and 1 newer spoken Read Aloud bookmark.
            val olderBm = bookmark("bm-1", url, "one.xhtml", 0.1, createdAt = 100L)
            val newerBm = bookmark("bm-2", url, "two.xhtml", 0.8, createdAt = 200L)
            val spokenBm = bookmark("bm-spoken", url, "two.xhtml", 0.9, createdAt = 999L, spoken = true)
            annotationDao.upsert(olderBm)
            annotationDao.upsert(newerBm)
            annotationDao.upsert(spokenBm)

            val vm = ReaderViewModel(
                bookUrl = requireNotNull(AbsoluteUrl(url)),
                bookId = url,
                assetRetriever = container.assetRetriever,
                publicationOpener = container.publicationOpener,
                progressDao = container.database.readingProgressDao(),
                bookDao = container.database.bookDao(),
                annotationDao = annotationDao,
                typographyDao = container.database.typographyDao(),
                bookScreenDao = container.database.bookScreenDao(),
                readingModeDao = container.database.bookReadingModeDao(),
                library = container.libraryRepository,
                prefsRepo = container.readerPreferences,
                readingPace = container.readingPace,
                positionSync = container.positionSync,
                appSettings = container.appSettings,
                positionPublisher = container.readingPositions,
                downloads = container.bookDownloads,
                seriesExtras = container.seriesExtras,
                remoteAccount = container.remoteAccount,
                userFonts = container.userFonts,
                sessionManager = container.readingSessions,
                bookNavigationStateDao = navDao,
            ).also { models.put("reader", it) }

            withTimeout(15_000) {
                vm.state.filterIsInstance<ReaderViewModel.UiState.Ready>().first()
            }

            // Default fallback picks newest non-spoken bookmark (`bm-2`), ignoring spoken bookmark (`bm-spoken`).
            withTimeout(5_000) { vm.referenceBookmark.first { it?.annotation?.id == "bm-2" && !it.isPinned } }

            // Pinning `bm-1` updates only local BookNavigationState (AnnotationWire body/updatedAt untouched).
            val beforeUpdatedAt = newerBm.updatedAt
            vm.pinReferenceBookmark("bm-1")
            withTimeout(5_000) { vm.referenceBookmark.first { it?.annotation?.id == "bm-1" && it.isPinned } }
            assertEquals("bm-1", navDao.get(url)?.pinnedBookmarkId)
            assertEquals(beforeUpdatedAt, annotationDao.all(url).first { it.id == "bm-2" }.updatedAt)

            // Jump from main reading page -> pinned reference (`bm-1`), failed nav does not record history.
            val mainText = Locator(Url("one.xhtml")!!, MediaType.XHTML, locations = Locator.Locations(progression = 0.5))
            val noOp = vm.runShortcutJump(CornerShortcutAction.GO_TO_REFERENCE_BOOKMARK, mainText) { null }
            assertEquals(ReaderViewModel.ShortcutOutcome.NoOp, noOp)
            assertFalse(vm.hasLocationHistory.value)

            val jump = vm.runShortcutJump(CornerShortcutAction.GO_TO_REFERENCE_BOOKMARK, mainText) { it }
            assertTrue(jump is ReaderViewModel.ShortcutOutcome.Navigated)
            assertTrue(vm.hasLocationHistory.value)
            assertNotNull(vm.jumpBack.value)

            // Even after JumpBackPill expires and normal page turns occur, LocationHistory persists for ping-pong.
            vm.dismissJumpBack()
            assertNull(vm.jumpBack.value)
            val refTurned = Locator(Url("one.xhtml")!!, MediaType.XHTML, locations = Locator.Locations(progression = 0.15))
            vm.onLocatorChanged(refTurned, NavigatorPositionEvent.READER_MOVEMENT)
            assertTrue(vm.hasLocationHistory.value)

            val backToMain = vm.runShortcutJump(CornerShortcutAction.PING_PONG_JUMP_BACK, refTurned) { it }
            assertTrue(backToMain is ReaderViewModel.ShortcutOutcome.Navigated)
            assertEquals(0.5, (backToMain as ReaderViewModel.ShortcutOutcome.Navigated).target.locations.progression!!, 0.001)
            // JumpBackPill stays dismissed on ping-pong.
            assertNull(vm.jumpBack.value)

            // Ping-pong again returns to `refTurned` (0.15).
            val backToRef = vm.runShortcutJump(CornerShortcutAction.PING_PONG_JUMP_BACK, mainText) { it }
            assertEquals(0.15, (backToRef as ReaderViewModel.ShortcutOutcome.Navigated).target.locations.progression!!, 0.001)

            // Deleting pinned bookmark `bm-1` clears local pin & falls back to `bm-2`.
            vm.remove(olderBm)
            withTimeout(5_000) { vm.referenceBookmark.first { it?.annotation?.id == "bm-2" && !it.isPinned } }
            assertNull(navDao.get(url)?.pinnedBookmarkId)

            // Empty history returns explicit note outcome cleanly.
            navDao.upsert(BookNavigationState(url, "[]", -1, -1, null, 0L))
            val noBookmarks = vm.runShortcutJump(CornerShortcutAction.HISTORY_BACK, mainText) { it }
            assertEquals(ReaderViewModel.ShortcutOutcome.Note(R.string.corner_shortcut_no_history), noBookmarks)
        } finally {
            models.clear()
            Dispatchers.resetMain()
            main.close()
        }
    }

    private fun testEpub(context: Context): File = File.createTempFile("corner-vm", ".epub", context.cacheDir).also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
            entry("mimetype", "application/epub+zip")
            entry(
                "META-INF/container.xml",
                """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
            )
            entry(
                "book.opf",
                """<package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">corner-test</dc:identifier><dc:title>Corner</dc:title><dc:language>en</dc:language></metadata><manifest><item id="one" href="one.xhtml" media-type="application/xhtml+xml"/><item id="two" href="two.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="one"/><itemref idref="two"/></spine></package>""",
            )
            for (name in listOf("one", "two")) {
                entry("$name.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>$name</title></head><body><p>Paragraph 1 of $name.</p><p>Paragraph 2 of $name.</p></body></html>""")
            }
        }
    }
}
