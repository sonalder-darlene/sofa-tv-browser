package app.sofabrowser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri

data class Site(val id: Long, val title: String, val url: String)

data class HistoryEntry(val id: Long, val title: String, val url: String, val visitedAt: Long)

/**
 * All persistent user data: quick-access tiles, bookmarks and history. Everything stays on the device;
 * there is no sync and no upload.
 */
class Db private constructor(context: Context) : SQLiteOpenHelper(context, "sofa.db", null, 4) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE tiles (id INTEGER PRIMARY KEY, title TEXT NOT NULL, url TEXT NOT NULL, position INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE bookmarks (id INTEGER PRIMARY KEY, title TEXT NOT NULL, url TEXT NOT NULL UNIQUE, created INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE history (id INTEGER PRIMARY KEY, title TEXT NOT NULL, url TEXT NOT NULL, visited INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX history_visited ON history (visited)")
        db.execSQL("CREATE INDEX history_url ON history (url)")
        createDownloads(db)
        createFolders(db)
        addPositions(db)
        DEFAULT_TILES.forEachIndexed { i, (title, url) ->
            db.insert("tiles", null, ContentValues().apply {
                put("title", title); put("url", url); put("position", i)
            })
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createDownloads(db)
        // 1.3.1: folders. Every bookmark there before stays at the top level.
        if (oldVersion < 3) createFolders(db)
        // Bookmarks and folders in an order of their own, starting as they were shown.
        if (oldVersion < 4) addPositions(db)
    }

    /** Downloads, with enough state to resume them (byte offset, validator) after a restart. */
    private fun createDownloads(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE downloads (
              id INTEGER PRIMARY KEY, url TEXT NOT NULL, name TEXT NOT NULL, mime TEXT,
              total INTEGER NOT NULL DEFAULT -1, done INTEGER NOT NULL DEFAULT 0, status TEXT NOT NULL,
              error TEXT, created INTEGER NOT NULL, finished INTEGER NOT NULL DEFAULT 0,
              target TEXT, referer TEXT, user_agent TEXT, validator TEXT, private INTEGER NOT NULL DEFAULT 0
            )""".trimIndent())
    }

    /** Bookmark folders: a folder's [Folder.parent] is null at the top level, as a bookmark's folder is. */
    private fun createFolders(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE folders (id INTEGER PRIMARY KEY, parent INTEGER, title TEXT NOT NULL, created INTEGER NOT NULL)")
        db.execSQL("ALTER TABLE bookmarks ADD COLUMN folder INTEGER")
        db.execSQL("CREATE INDEX bookmarks_folder ON bookmarks (folder)")
    }

    /**
     * A place for every folder and bookmark in the list of the folder it is in (smallest first), one order for both.
     * They start in the order the lists showed before: folders A to Z, then bookmarks newest first, which is what
     * [BookmarkOrder] gives rows that all have place 0.
     */
    private fun addPositions(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE bookmarks ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE folders ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
        BookmarkOrder.byParent(folderRows(db) + bookmarkRows(db, null, all = true)).values.forEach { writePositions(db, it) }
    }

    // Tiles

    fun tiles(): List<Site> = query("SELECT id, title, url FROM tiles ORDER BY position") {
        Site(it.getLong(0), it.getString(1), it.getString(2))
    }

    fun addTile(title: String, url: String) {
        val db = writableDatabase
        val next = db.compileStatement("SELECT COALESCE(MAX(position) + 1, 0) FROM tiles").simpleQueryForLong()
        db.insert("tiles", null, ContentValues().apply {
            put("title", title); put("url", url); put("position", next)
        })
    }

    fun updateTile(id: Long, title: String, url: String) {
        writableDatabase.update("tiles", ContentValues().apply { put("title", title); put("url", url) },
            "id = ?", arrayOf(id.toString()))
    }

    fun removeTile(id: Long) {
        writableDatabase.delete("tiles", "id = ?", arrayOf(id.toString()))
    }

    /** Persists [ids] as the new tile order. */
    fun reorderTiles(ids: List<Long>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.forEachIndexed { i, id ->
                db.update("tiles", ContentValues().apply { put("position", i) }, "id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // Bookmarks and their folders

    /**
     * What [folder] holds (null: the top level), its folders and bookmarks in their one order; the first [limit] rows
     * when the caller shows only a few (the start page), all when it is 0. [tree] is the caller's if it read one.
     */
    fun rows(folder: Long?, limit: Int = 0, tree: FolderTree = folderTree()): List<BookmarkRow> {
        // The first n rows hold at most n bookmarks, and they are the folder's first n.
        val rows = BookmarkOrder.merge(tree.children(folder), bookmarkRows(readableDatabase, folder, limit = limit))
        return if (limit > 0) rows.take(limit) else rows
    }

    /** The bookmarks in [folder], in their order (the first [limit], or all when it is 0); every bookmark when [all]. */
    private fun bookmarkRows(db: SQLiteDatabase, folder: Long?, limit: Int = 0, all: Boolean = false): List<Bookmark> =
        query("SELECT id, folder, title, url, created, position FROM bookmarks" + (if (all) "" else " WHERE " + inFolder(folder)) +
            " ORDER BY $BOOKMARK_ORDER" + (if (limit > 0) " LIMIT $limit" else ""), if (all) null else folderArgs(folder), db) {
            Bookmark(it.getLong(0), if (it.isNull(1)) null else it.getLong(1), it.getString(2), it.getString(3), it.getLong(4),
                it.getLong(5))
        }

    private fun folderRows(db: SQLiteDatabase): List<Folder> = query("SELECT id, parent, title, created, position FROM folders", null, db) {
        Folder(it.getLong(0), if (it.isNull(1)) null else it.getLong(1), it.getString(2), it.getLong(3), it.getLong(4))
    }

    /** Where the bookmark of [url] is: its id and its folder (null: the top level); null when it isn't bookmarked. */
    fun bookmarkPlace(url: String): Pair<Long, Long?>? =
        readableDatabase.rawQuery("SELECT id, folder FROM bookmarks WHERE url = ?", arrayOf(url)).use { c ->
            if (c.moveToFirst()) c.getLong(0) to (if (c.isNull(1)) null else c.getLong(1)) else null
        }

    /** Gives bookmark [id] a new name and address; false when another bookmark has that address. */
    fun updateBookmark(id: Long, title: String, url: String): Boolean = try {
        writableDatabase.updateWithOnConflict("bookmarks", ContentValues().apply { put("title", title); put("url", url) },
            "id = ?", arrayOf(id.toString()), SQLiteDatabase.CONFLICT_ABORT)
        true
    } catch (e: SQLiteConstraintException) {
        false
    }

    /** Stores [rows], every folder and bookmark of one folder, as their order there, first to last. */
    fun arrange(rows: List<BookmarkRow>) = transaction { db -> writePositions(db, rows) }

    private fun writePositions(db: SQLiteDatabase, rows: List<BookmarkRow>) {
        db.compileStatement("UPDATE folders SET position = ? WHERE id = ?").use { folders ->
            db.compileStatement("UPDATE bookmarks SET position = ? WHERE id = ?").use { bookmarks ->
                rows.forEachIndexed { i, row ->
                    val update = if (row is Folder) folders else bookmarks
                    update.bindLong(1, i.toLong()); update.bindLong(2, row.id); update.executeUpdateDelete()
                }
            }
        }
    }

    /** Puts what [folder] holds in order [by], once: its folders first, then its bookmarks ([BookmarkOrder.sorted]). */
    fun sort(folder: Long?, by: BookmarkSort) = arrange(BookmarkOrder.sorted(rows(folder), by))

    /** How many bookmarks each folder holds itself (not counting its folders); the top level under null. */
    fun bookmarkCounts(): Map<Long?, Int> = HashMap<Long?, Int>().also { out ->
        readableDatabase.rawQuery("SELECT folder, COUNT(*) FROM bookmarks GROUP BY folder", null).use { c ->
            while (c.moveToNext()) out[if (c.isNull(0)) null else c.getLong(0)] = c.getInt(1)
        }
    }

    fun folderTree(): FolderTree = FolderTree(folderRows(readableDatabase))

    /** The address of every bookmark, in every folder. */
    fun bookmarkUrls(): List<String> = query("SELECT url FROM bookmarks") { it.getString(0) }

    fun isBookmarked(url: String): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM bookmarks WHERE url = ?", arrayOf(url)).use { it.moveToFirst() }

    /**
     * Bookmarks [url] first at the top level, above its folders too; one already bookmarked stays where it is, with its
     * title.
     */
    fun addBookmark(title: String, url: String) {
        val db = writableDatabase
        db.insertWithOnConflict("bookmarks", null, ContentValues().apply {
            put("title", title.ifBlank { url }); put("url", url); put("created", System.currentTimeMillis())
            put("position", place(db, parent = null, first = true))
        }, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun removeBookmark(url: String) {
        writableDatabase.delete("bookmarks", "url = ?", arrayOf(url))
    }

    /** Every bookmark and every folder. */
    fun clearBookmarks() = transaction { db ->
        db.delete("bookmarks", null, null)
        db.delete("folders", null, null)
    }

    /** A new folder called [title], first in [parent], above its folders and bookmarks; its id. */
    fun addFolder(parent: Long?, title: String): Long {
        val db = writableDatabase
        return db.insertOrThrow("folders", null, ContentValues().apply {
            if (parent == null) putNull("parent") else put("parent", parent)
            put("title", title)
            put("created", System.currentTimeMillis())
            put("position", place(db, parent, first = true))
        })
    }

    fun renameFolder(id: Long, title: String) {
        writableDatabase.update("folders", ContentValues().apply { put("title", title) }, "id = ?", arrayOf(id.toString()))
    }

    /** Moves folder [id] into [to], first there; the caller checked [FolderTree.canMove]. */
    fun moveFolder(id: Long, to: Long?) {
        val db = writableDatabase
        db.update("folders", ContentValues().apply {
            if (to == null) putNull("parent") else put("parent", to)
            put("position", place(db, to, first = true))
        }, "id = ?", arrayOf(id.toString()))
    }

    /** Moves bookmark [id] into [to], first there, above its folders and bookmarks. */
    fun moveBookmark(id: Long, to: Long?) {
        val db = writableDatabase
        db.update("bookmarks", ContentValues().apply {
            if (to == null) putNull("folder") else put("folder", to)
            put("position", place(db, to, first = true))
        }, "id = ?", arrayOf(id.toString()))
    }

    /** Folder [id] with every folder and bookmark in it. */
    fun deleteFolder(id: Long) {
        val ids = folderTree().subtree(id).joinToString(",")
        transaction { db ->
            db.execSQL("DELETE FROM bookmarks WHERE folder IN ($ids)")
            db.execSQL("DELETE FROM folders WHERE id IN ($ids)")
        }
    }

    /**
     * Every bookmark with the time it was added, its folder and its place there among the folders and bookmarks, for a
     * bookmarks file or a backup; an import keeps that order.
     */
    fun bookmarksToExport(): List<BookmarkFile.Entry> {
        val db = readableDatabase
        val folders = folderRows(db)
        val tree = FolderTree(folders)
        val bookmarks = bookmarkRows(db, null, all = true)
        val places = Places(folders + bookmarks)
        return bookmarks.map { b -> BookmarkFile.Entry(b.title, b.url, b.created, tree.pathNames(b.parent), places.of(b)) }
    }

    /**
     * Every folder by its path, in their order, so a file or a backup keeps empty ones and the dates they were made, and
     * where each sits among its folder's bookmarks.
     */
    fun foldersToExport(): List<BookmarkFile.Folder> {
        val db = readableDatabase
        val folders = folderRows(db)
        val tree = FolderTree(folders)
        val places = Places(folders + bookmarkRows(db, null, all = true))
        return tree.outline().map { (f, _) -> BookmarkFile.Folder(tree.pathNames(f.id), f.created, places.of(f)) }
    }

    /** Each row's place in its folder's list, counted from 0, as a file or a backup gives it ([BookmarkFile.Entry.place]). */
    private class Places(rows: List<BookmarkRow>) {
        private val folders = HashMap<Long, Int>()
        private val bookmarks = HashMap<Long, Int>()

        init {
            BookmarkOrder.byParent(rows).values.forEach { list ->
                list.forEachIndexed { i, row -> (if (row is Folder) folders else bookmarks)[row.id] = i }
            }
        }

        fun of(row: BookmarkRow): Int? = (if (row is Folder) folders else bookmarks)[row.id]
    }

    /** What an import added: bookmarks, and the folders they went into. */
    data class Imported(val bookmarks: Int, val folders: Int)

    /**
     * Adds [entries] that aren't bookmarked yet, each in its folder, made where missing; a folder already there with the
     * same name in the same place takes them, so importing a file twice adds nothing. A bookmark already there stays
     * in its folder with its title. What is added goes after what each folder already holds, in the file's order with
     * folders and bookmarks interleaved ([BookmarkOrder.ImportRanks]), so a file or a backup comes back in its own order.
     * Entries without a date count as just added (for Sort). [folders] give made folders their places and dates; they
     * are made even when empty when [keepEmpty] (a backup's), else only for a bookmark added into them (a file's).
     */
    fun importBookmarks(entries: List<BookmarkFile.Entry>, folders: List<BookmarkFile.Folder> = emptyList(),
                        keepEmpty: Boolean = true): Imported {
        val now = System.currentTimeMillis()
        var added = 0
        val filled = HashSet<Long>()
        transaction { db ->
            val tree = folderTree()
            val dates = folders.associate { f -> f.path.map { it.lowercase() } to f.added }
            val ranks = BookmarkOrder.ImportRanks(entries, folders)
            // Where the rows added to each folder start: after what it held before the import.
            val starts = HashMap<Long?, Long>()
            fun at(parent: Long?, rank: Int) = starts.getOrPut(parent) { place(db, parent, first = false) } + rank
            fun folder(path: List<String>) = tree.resolve(path) { parent, title ->
                val full = tree.pathNames(parent) + title
                db.insertOrThrow("folders", null, ContentValues().apply {
                    if (parent == null) putNull("parent") else put("parent", parent)
                    put("title", title)
                    put("created", dates[full.map { it.lowercase() }] ?: now)
                    put("position", at(parent, ranks.folder(full)))
                })
            }
            if (keepEmpty) folders.forEach { folder(it.path) }
            entries.forEachIndexed { i, e ->
                // A bookmark already there is left alone, so its folder isn't made for it.
                if (db.rawQuery("SELECT 1 FROM bookmarks WHERE url = ?", arrayOf(e.url)).use { it.moveToFirst() }) return@forEachIndexed
                val to = folder(e.folder)
                db.insertOrThrow("bookmarks", null, ContentValues().apply {
                    put("title", e.title.ifBlank { e.url }); put("url", e.url); put("created", e.added ?: (now - i))
                    if (to == null) putNull("folder") else put("folder", to)
                    put("position", at(to, ranks.entry(i)))
                })
                added++
                to?.let { filled += it }
            }
        }
        return Imported(added, filled.size)
    }

    /** A place before every folder and bookmark already in [parent] when [first], else after them all. */
    private fun place(db: SQLiteDatabase, parent: Long?, first: Boolean): Long {
        val edge = if (first) "COALESCE(MIN(position), 0) - 1" else "COALESCE(MAX(position), -1) + 1"
        val folders = if (parent == null) "parent IS NULL" else "parent = ?"
        val args = folderArgs(parent)?.let { it + it }
        return db.rawQuery("SELECT $edge FROM (SELECT position FROM folders WHERE $folders" +
            " UNION ALL SELECT position FROM bookmarks WHERE ${inFolder(parent)})", args).use { it.moveToFirst(); it.getLong(0) }
    }

    private fun inFolder(folder: Long?) = if (folder == null) "folder IS NULL" else "folder = ?"

    private fun folderArgs(folder: Long?) = folder?.let { arrayOf(it.toString()) }

    private fun transaction(work: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            work(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // History

    fun history(limit: Int = 500): List<HistoryEntry> =
        query("SELECT id, title, url, visited FROM history ORDER BY visited DESC LIMIT $limit") {
            HistoryEntry(it.getLong(0), it.getString(1), it.getString(2), it.getLong(3))
        }

    /** Records a visit, collapsing a reload or same-page revisit within the last minute into one row. */
    fun recordVisit(title: String, url: String) {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        val updated = db.update("history", ContentValues().apply { put("title", title); put("visited", now) },
            "url = ? AND visited > ?", arrayOf(url, (now - 60_000).toString()))
        if (updated == 0) {
            db.insert("history", null, ContentValues().apply {
                put("title", title); put("url", url); put("visited", now)
            })
        }
    }

    fun updateHistoryTitle(url: String, title: String) {
        writableDatabase.execSQL(
            "UPDATE history SET title = ? WHERE id = (SELECT id FROM history WHERE url = ? ORDER BY visited DESC LIMIT 1)",
            arrayOf(title, url))
    }

    fun removeHistory(id: Long) {
        writableDatabase.delete("history", "id = ?", arrayOf(id.toString()))
    }

    fun clearHistory() {
        writableDatabase.delete("history", null, null)
    }

    /** Removes the pages "Keep history for" no longer keeps ([days] as in HistoryRetention). */
    fun pruneHistory(days: Int) {
        val cutoff = HistoryRetention.cutoff(days, System.currentTimeMillis()) ?: return
        writableDatabase.delete("history", "visited < ?", arrayOf(cutoff.toString()))
    }

    /**
     * Sites visited at least [minVisits] times in the last 30 days, grouped by host so that many pages of one
     * site count as that site. Hosts already pinned as tiles are left out.
     */
    fun mostVisited(limit: Int, minVisits: Int = 3): List<Site> {
        val since = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        val pinned = tiles().mapNotNull { hostOf(it.url) }.toSet()
        class Agg(val scheme: String, val latest: Long) {
            var count = 0
            var rootTitle: String? = null
        }
        val byHost = LinkedHashMap<String, Agg>()
        readableDatabase.rawQuery("SELECT title, url, visited FROM history WHERE visited > ? ORDER BY visited DESC",
            arrayOf(since.toString())).use { c ->
            while (c.moveToNext()) {
                val uri = Uri.parse(c.getString(1))
                val scheme = uri.scheme
                val host = uri.host?.lowercase() ?: continue
                if (scheme != "https" && scheme != "http") continue
                val agg = byHost.getOrPut(host) { Agg(scheme, c.getLong(2)) }
                agg.count++
                if (agg.rootTitle == null && (uri.path.isNullOrEmpty() || uri.path == "/")) agg.rootTitle = c.getString(0)
            }
        }
        return byHost.entries
            .filter { it.value.count >= minVisits && it.key.removePrefix("www.") !in pinned }
            .sortedWith(compareByDescending<Map.Entry<String, Agg>> { it.value.count }.thenByDescending { it.value.latest })
            .take(limit)
            .mapIndexed { i, (host, agg) ->
                Site(-1L - i, agg.rootTitle?.takeIf { it.isNotBlank() } ?: prettyHost(host), "${agg.scheme}://$host/")
            }
    }

    /** Prefix/substring matches from bookmarks and history for the address bar, all computed locally. */
    fun suggest(text: String, limit: Int = 6): List<Site> {
        if (text.isBlank()) return emptyList()
        val like = "%" + text.replace("%", "").replace("_", "") + "%"
        return query("""
            SELECT id, title, url FROM (
              SELECT id, title, url, 2 AS rank, created AS t FROM bookmarks WHERE url LIKE ?1 OR title LIKE ?1
              UNION ALL
              SELECT MAX(id), title, url, 1 AS rank, MAX(visited) AS t FROM history
                WHERE url LIKE ?1 OR title LIKE ?1 GROUP BY url
            ) GROUP BY url ORDER BY MAX(rank) DESC, MAX(t) DESC LIMIT $limit""".trimIndent(), arrayOf(like)) {
            Site(it.getLong(0), it.getString(1), it.getString(2))
        }
    }

    private fun <T> query(sql: String, args: Array<String>? = null, db: SQLiteDatabase = readableDatabase,
                          row: (android.database.Cursor) -> T): List<T> =
        db.rawQuery(sql, args).use { c ->
            buildList { while (c.moveToNext()) add(row(c)) }
        }

    companion object {
        /** A folder's bookmarks in their order; the times only part ties, which nothing makes on purpose. */
        private const val BOOKMARK_ORDER = "position, created DESC, id DESC"

        private val DEFAULT_TILES = listOf(
            "YouTube" to "https://www.youtube.com/",
            "Crunchyroll" to "https://www.crunchyroll.com/videos/anime",
            "IGN" to "https://www.ign.com/videos",
            "Plex" to "https://app.plex.tv/desktop/#!/",
            "Wikipedia" to "https://www.wikipedia.org/",
        )

        fun hostOf(url: String): String? =
            runCatching { Uri.parse(url).host }.getOrNull()?.lowercase()?.removePrefix("www.")

        /** "news.example.co.uk" -> "News Example"; used when a site never gave its home page a title. */
        fun prettyHost(host: String): String {
            // IP addresses (and "localhost") are already as readable as they get.
            if (host.all { it.isDigit() || it == '.' } || ':' in host || '.' !in host) return host
            val parts = host.removePrefix("www.").split('.')
            val core = if (parts.size > 2 && parts[parts.size - 2].length <= 3) parts.dropLast(2) else parts.dropLast(1)
            return core.ifEmpty { parts }.joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }
        }

        @Volatile private var instance: Db? = null

        fun get(context: Context): Db = instance ?: synchronized(this) {
            instance ?: Db(context.applicationContext).also { instance = it }
        }
    }
}
