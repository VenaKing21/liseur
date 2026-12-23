package com.chmouel.liseur.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.chmouel.liseur.reader.progress.LocationHistoryTape
import kotlinx.coroutines.flow.Flow

/**
 * Device-local per-book navigation state combining bounded jump history
 * (`LocationHistory`) and the local pinned reference bookmark ID.
 *
 * Intentionally omits a foreign key to [Book] (matching [BookAnnotation] and
 * [ReadingProgress]) so unshelved external `ACTION_VIEW` books never trigger
 * constraint errors and synthetic `drive:` rows survive until
 * `DriveWorkIdentity.reattachHiddenHistory` moves them.
 */
@Entity(tableName = "book_navigation_state")
data class BookNavigationState(
    @PrimaryKey @ColumnInfo(name = "book_url") val bookUrl: String,
    @ColumnInfo(name = "history_entries_json") val historyEntriesJson: String = "[]",
    @ColumnInfo(name = "cursor_index") val cursorIndex: Int = -1,
    @ColumnInfo(name = "alternate_index") val alternateIndex: Int = -1,
    @ColumnInfo(name = "pinned_bookmark_id") val pinnedBookmarkId: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = 0L,
) {
    fun toTape(): LocationHistoryTape = LocationHistoryTape.decodeJson(
        raw = historyEntriesJson,
        cursorIndex = cursorIndex,
        alternateIndex = alternateIndex,
    )
}

@Dao
interface BookNavigationStateDao {
    @Query("SELECT * FROM book_navigation_state WHERE book_url = :bookUrl")
    fun observe(bookUrl: String): Flow<BookNavigationState?>

    @Query("SELECT * FROM book_navigation_state WHERE book_url = :bookUrl")
    suspend fun get(bookUrl: String): BookNavigationState?

    @Upsert
    suspend fun upsert(state: BookNavigationState)

    @Query("SELECT DISTINCT book_url FROM book_navigation_state WHERE book_url LIKE :prefix || '%'")
    suspend fun bookKeysWithPrefix(prefix: String): List<String>

    @Query("DELETE FROM book_navigation_state WHERE book_url = :bookUrl")
    suspend fun deleteForBook(bookUrl: String)

    @Query("DELETE FROM book_navigation_state WHERE book_url IN (:bookUrls)")
    suspend fun forget(bookUrls: List<String>)

    @Transaction
    suspend fun moveBook(from: String, to: String) {
        if (from == to) return
        val src = get(from) ?: return
        val dst = get(to)
        if (dst == null) {
            upsert(src.copy(bookUrl = to))
            deleteForBook(from)
            return
        }
        val dstHasHistory = dst.toTape().entries.isNotEmpty()
        val srcHasHistory = src.toTape().entries.isNotEmpty()
        val merged = dst.copy(
            historyEntriesJson = if (!dstHasHistory && srcHasHistory) src.historyEntriesJson else dst.historyEntriesJson,
            cursorIndex = if (!dstHasHistory && srcHasHistory) src.cursorIndex else dst.cursorIndex,
            alternateIndex = if (!dstHasHistory && srcHasHistory) src.alternateIndex else dst.alternateIndex,
            updatedAt = if (!dstHasHistory && srcHasHistory) src.updatedAt else dst.updatedAt,
            pinnedBookmarkId = dst.pinnedBookmarkId ?: src.pinnedBookmarkId,
        )
        upsert(merged)
        deleteForBook(from)
    }
}
