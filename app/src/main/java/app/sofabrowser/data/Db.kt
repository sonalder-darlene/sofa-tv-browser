package app.sofabrowser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri

data class Site(val id: Long, val title: String, val url: String)

data class HistoryEntry(val id: Long, val title: String, val url: String, val visitedAt: Long)

/**
 * All persistent user data: quick-access tiles, bookmarks and history. Everything stays on the device;
 * there is no sync and no upload.
 */
class Db private constructor(context: Context) : SQLiteOpenHelper(context, "sofa.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE tiles (id INTEGER PRIMARY KEY, title TEXT NOT NULL, url TEXT NOT NULL, position INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE bookmarks (id INTEGER PRIMARY KEY, title TEXT NOT NULL, url TEXT NOT NULL UNIQUE, created INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE history (id INTEGER PRIMARY KEY, title TEXT NOT NULL, url TEXT NOT NULL, visited INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX history_visited ON history (visited)")
        db.execSQL("CREATE INDEX history_url ON history (url)")
        createDownloads(db)
        createFolders(db)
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
     * The bookmarks in [folder] (null: the top level), newest first; [limit] of them when the caller shows only a few
     * (the start page), all when it is 0.
     */
    fun bookmarks(folder: Long? = null, limit: Int = 0): List<Site> =
        query("SELECT id, title, url FROM bookmarks WHERE " + inFolder(folder) + " ORDER BY created DESC" +
            if (limit > 0) " LIMIT $limit" else "", folderArgs(folder)) {
            Site(it.getLong(0), it.getString(1), it.getString(2))
        }

    /** How many bookmarks each folder holds itself (not counting its folders); the top level under null. */
    fun bookmarkCounts(): Map<Long?, Int> = HashMap<Long?, Int>().also { out ->
        readableDatabase.rawQuery("SELECT folder, COUNT(*) FROM bookmarks GROUP BY folder", null).use { c ->
            while (c.moveToNext()) out[if (c.isNull(0)) null else c.getLong(0)] = c.getInt(1)
        }
    }

    fun folderTree(): FolderTree = FolderTree(query("SELECT id, parent, title, created FROM folders") {
        Folder(it.getLong(0), if (it.isNull(1)) null else it.getLong(1), it.getString(2), it.getLong(3))
    })

    /** The address of every bookmark, in every folder. */
    fun bookmarkUrls(): List<String> = query("SELECT url FROM bookmarks") { it.getString(0) }

    fun isBookmarked(url: String): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM bookmarks WHERE url = ?", arrayOf(url)).use { it.moveToFirst() }

    /** Bookmarks [url] at the top level; one already bookmarked stays where it is, with its title. */
    fun addBookmark(title: String, url: String) {
        writableDatabase.insertWithOnConflict("bookmarks", null, ContentValues().apply {
            put("title", title.ifBlank { url }); put("url", url); put("created", System.currentTimeMillis())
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

    /** A new folder called [title] in [parent]; its id. */
    fun addFolder(parent: Long?, title: String): Long = writableDatabase.insertOrThrow("folders", null, ContentValues().apply {
        if (parent == null) putNull("parent") else put("parent", parent)
        put("title", title)
        put("created", System.currentTimeMillis())
    })

    fun renameFolder(id: Long, title: String) {
        writableDatabase.update("folders", ContentValues().apply { put("title", title) }, "id = ?", arrayOf(id.toString()))
    }

    /** Moves folder [id] into [to]; the caller checked [FolderTree.canMove]. */
    fun moveFolder(id: Long, to: Long?) {
        writableDatabase.update("folders", ContentValues().apply { if (to == null) putNull("parent") else put("parent", to) },
            "id = ?", arrayOf(id.toString()))
    }

    fun moveBookmark(id: Long, to: Long?) {
        writableDatabase.update("bookmarks", ContentValues().apply { if (to == null) putNull("folder") else put("folder", to) },
            "id = ?", arrayOf(id.toString()))
    }

    /** Folder [id] with every folder and bookmark in it. */
    fun deleteFolder(id: Long) {
        val ids = folderTree().subtree(id).joinToString(",")
        transaction { db ->
            db.execSQL("DELETE FROM bookmarks WHERE folder IN ($ids)")
            db.execSQL("DELETE FROM folders WHERE id IN ($ids)")
        }
    }

    /** Every bookmark with the time it was added and its folder, newest first, for a bookmarks file or a backup. */
    fun bookmarksToExport(): List<BookmarkFile.Entry> {
        val tree = folderTree()
        return query("SELECT title, url, created, folder FROM bookmarks ORDER BY created DESC") {
            BookmarkFile.Entry(it.getString(0), it.getString(1), it.getLong(2), tree.pathNames(if (it.isNull(3)) null else it.getLong(3)))
        }
    }

    /** Every folder by its path, so a file or a backup keeps empty ones and the dates they were made. */
    fun foldersToExport(): List<BookmarkFile.Folder> {
        val tree = folderTree()
        return tree.outline().map { (f, _) -> BookmarkFile.Folder(tree.pathNames(f.id), f.created) }
    }

    /** What an import added: bookmarks, and the folders they went into. */
    data class Imported(val bookmarks: Int, val folders: Int)

    /**
     * Adds [entries] that aren't bookmarked yet, each in its folder, made where missing; a folder already there with the
     * same name in the same place takes them, so importing a file twice adds nothing. A bookmark already there stays
     * in its folder with its title. Entries without a date sort as just added, in file order, so the file's first one
     * shows first. [folders] are made too even when empty (a backup's), and give made folders their dates.
     */
    fun importBookmarks(entries: List<BookmarkFile.Entry>, folders: List<BookmarkFile.Folder> = emptyList()): Imported {
        val now = System.currentTimeMillis()
        var added = 0
        val filled = HashSet<Long>()
        transaction { db ->
            val tree = folderTree()
            val dates = folders.associate { it.path to it.added }
            fun folder(path: List<String>) = tree.resolve(path) { parent, title ->
                val made = dates[tree.pathNames(parent) + title] ?: now
                db.insertOrThrow("folders", null, ContentValues().apply {
                    if (parent == null) putNull("parent") else put("parent", parent)
                    put("title", title)
                    put("created", made)
                })
            }
            folders.forEach { folder(it.path) }
            entries.forEachIndexed { i, e ->
                // A bookmark already there is left alone, so its folder isn't made for it.
                if (db.rawQuery("SELECT 1 FROM bookmarks WHERE url = ?", arrayOf(e.url)).use { it.moveToFirst() }) return@forEachIndexed
                val to = folder(e.folder)
                db.insertOrThrow("bookmarks", null, ContentValues().apply {
                    put("title", e.title.ifBlank { e.url }); put("url", e.url); put("created", e.added ?: (now - i))
                    if (to == null) putNull("folder") else put("folder", to)
                })
                added++
                to?.let { filled += it }
            }
        }
        return Imported(added, filled.size)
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

    private fun <T> query(sql: String, args: Array<String>? = null, row: (android.database.Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args).use { c ->
            buildList { while (c.moveToNext()) add(row(c)) }
        }

    companion object {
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
