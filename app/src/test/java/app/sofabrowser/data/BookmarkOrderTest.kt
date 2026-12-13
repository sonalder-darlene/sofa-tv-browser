package app.sofabrowser.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkOrderTest {

    private fun folder(id: Long, title: String, position: Long = 0, created: Long = 0, parent: Long? = null) =
        Folder(id, parent, title, created, position)

    private fun bookmark(id: Long, title: String, position: Long = 0, created: Long = 0, parent: Long? = null) =
        Bookmark(id, parent, title, "https://$id.example/", created, position)

    private fun titles(rows: List<BookmarkRow>) = rows.map { it.title }

    @Test fun foldersAndBookmarksShareOneOrder() {
        val rows = BookmarkOrder.merge(
            listOf(folder(1, "News", position = 2), folder(2, "Films", position = -1)),
            listOf(bookmark(10, "Mail", position = 0), bookmark(11, "Radio", position = 5), bookmark(12, "Maps", position = 1)),
        )
        assertEquals(listOf("Films", "Mail", "Maps", "News", "Radio"), titles(rows))
    }

    @Test fun equalPlacesPutFoldersFirstThenAToZThenNewestFirst() {
        val rows = BookmarkOrder.merge(
            listOf(folder(1, "zoo", position = 3), folder(2, "Ärzte", position = 3), folder(3, "Bank", position = 3)),
            listOf(bookmark(10, "old", position = 3, created = 100), bookmark(11, "new", position = 3, created = 200),
                bookmark(12, "new too", position = 3, created = 200)),
        )
        // Accents and case don't split A to Z; on equal dates the later id (added later) comes first.
        assertEquals(listOf("Ärzte", "Bank", "zoo", "new too", "new", "old"), titles(rows))
    }

    @Test fun anUpgradedDatabaseShowsWhatItShowedBefore() {
        // After the upgrade adds the column, every row has place 0: each folder's list must read as before, folders A
        // to Z above its bookmarks newest first.
        val rows = listOf(
            bookmark(10, "Old top", created = 100), folder(1, "Videos"), bookmark(11, "New top", created = 300),
            folder(2, "Music"), bookmark(12, "In videos", created = 200, parent = 1), folder(3, "Live", parent = 1),
        )
        val lists = BookmarkOrder.byParent(rows)
        assertEquals(listOf("Music", "Videos", "New top", "Old top"), titles(lists.getValue(null)))
        assertEquals(listOf("Live", "In videos"), titles(lists.getValue(1)))
    }

    @Test fun sortPutsFoldersFirstThenBookmarksEachInTheChosenOrder() {
        val rows = BookmarkOrder.merge(
            listOf(folder(1, "Radio", position = 1, created = 300), folder(2, "art", position = 3, created = 100)),
            listOf(bookmark(10, "Weather", position = 0, created = 200), bookmark(11, "bank", position = 2, created = 400),
                bookmark(12, "Cinema", position = 4, created = 50)),
        )
        assertEquals(listOf("art", "Radio", "bank", "Cinema", "Weather"), titles(BookmarkOrder.sorted(rows, BookmarkSort.NAME)))
        assertEquals(listOf("Radio", "art", "bank", "Weather", "Cinema"), titles(BookmarkOrder.sorted(rows, BookmarkSort.NEWEST)))
        assertEquals(listOf("art", "Radio", "Cinema", "Weather", "bank"), titles(BookmarkOrder.sorted(rows, BookmarkSort.OLDEST)))
    }

    @Test fun byPlaceInterleavesAndPutsRowsWithoutAPlaceAfterFoldersFirst() {
        data class R(val name: String, val place: Int?, val folder: Boolean)
        val items = listOf(R("b2", 2, false), R("old b", null, false), R("f1", 1, true), R("old f", null, true), R("b0", 0, false))
        assertEquals(listOf("b0", "f1", "b2", "old f", "old b"), BookmarkOrder.byPlace(items, { it.place }, { it.folder }).map { it.name })
        // Without any place (an older backup): folders first, then bookmarks, each as listed.
        val old = items.map { it.copy(place = null) }
        assertEquals(listOf("f1", "old f", "b2", "old b", "b0"), BookmarkOrder.byPlace(old, { it.place }, { it.folder }).map { it.name })
    }

    @Test fun importRanksFollowTheFilesInterleaving() {
        val entries = listOf(
            BookmarkFile.Entry("Mail", "https://mail.example/", place = 0),
            BookmarkFile.Entry("Daily", "https://news.example/", folder = listOf("News"), place = 1),
            BookmarkFile.Entry("Tech", "https://tech.example/", folder = listOf("News", "Tech"), place = 0),
            BookmarkFile.Entry("Weather", "https://weather.example/", place = 2),
        )
        val folders = listOf(
            BookmarkFile.Folder(listOf("News"), place = 1),
            BookmarkFile.Folder(listOf("News", "Tech"), place = 0),
        )
        val ranks = BookmarkOrder.ImportRanks(entries, folders)
        // Top level: Mail, News, Weather. In News: Tech (folder), Daily.
        assertEquals(listOf(0, 1, 0, 2), entries.indices.map(ranks::entry))
        assertEquals(1, ranks.folder(listOf("News")))
        assertEquals(0, ranks.folder(listOf("News", "Tech")))
        // Found whatever the case, as folders are.
        assertEquals(0, ranks.folder(listOf("news", "TECH")))
    }

    @Test fun importRanksOfABackupWithoutPlacesPutFoldersFirst() {
        // A backup from before places were written: two lists, folders and bookmarks, each in its order.
        val entries = listOf(
            BookmarkFile.Entry("Top 1", "https://t1.example/"),
            BookmarkFile.Entry("In A", "https://a.example/", folder = listOf("A")),
            BookmarkFile.Entry("Top 2", "https://t2.example/"),
        )
        val folders = listOf(BookmarkFile.Folder(listOf("B")), BookmarkFile.Folder(listOf("A")))
        val ranks = BookmarkOrder.ImportRanks(entries, folders)
        assertEquals(0, ranks.folder(listOf("B")))
        assertEquals(1, ranks.folder(listOf("A")))
        assertEquals(listOf(2, 0, 3), entries.indices.map(ranks::entry))
    }

    @Test fun importRanksGiveUnlistedFoldersAPlaceAndUnknownOnesTheNext() {
        // A file's folder on the way to a bookmark is known even when not listed; it comes after the placed rows.
        val entries = listOf(
            BookmarkFile.Entry("Deep", "https://deep.example/", folder = listOf("X", "Y"), place = 0),
            BookmarkFile.Entry("Top", "https://top.example/", place = 0),
        )
        val ranks = BookmarkOrder.ImportRanks(entries, emptyList())
        assertEquals(0, ranks.entry(1))
        assertEquals(1, ranks.folder(listOf("X")))
        assertEquals(0, ranks.folder(listOf("X", "Y")))
        assertEquals(0, ranks.entry(0))
        assertEquals(2, ranks.folder(listOf("Z")))
        assertEquals(3, ranks.folder(listOf("Z2")))
        assertEquals(2, ranks.folder(listOf("Z")))
    }
}
