package app.sofabrowser.data

/**
 * A row of a folder's list: one of the folders in it or one of its bookmarks. [parent] is that folder (null: the top
 * level). Folders and bookmarks share one order there, by [position], as in desktop browsers.
 */
sealed interface BookmarkRow {
    val id: Long
    val parent: Long?
    val title: String
    val created: Long
    val position: Long
}

/** A bookmark as a folder's list shows it; [parent] is its folder. */
data class Bookmark(
    override val id: Long,
    override val parent: Long?,
    override val title: String,
    val url: String,
    override val created: Long,
    override val position: Long = 0,
) : BookmarkRow

/**
 * How a folder's folders and bookmarks come in one list: reading it, sorting it, and the order an import adds rows in.
 * Plain Kotlin, so it is tested on the JVM without a database.
 */
object BookmarkOrder {

    /**
     * By place. Equal places, which nothing makes on purpose, put folders first, folders A to Z and bookmarks newest
     * first: rows that all have place 0 (a database just upgraded) come out as the lists showed them before.
     */
    val comparator: Comparator<BookmarkRow> = Comparator { a, b ->
        a.position.compareTo(b.position).takeIf { it != 0 }
            ?: (if (a is Folder) 0 else 1).compareTo(if (b is Folder) 0 else 1).takeIf { it != 0 }
            ?: if (a is Folder) FolderTree.byName.compare(a.title, b.title)
            else b.created.compareTo(a.created).takeIf { it != 0 } ?: b.id.compareTo(a.id)
    }

    /** One folder's [folders] and [bookmarks] as one list, in their order. */
    fun merge(folders: List<Folder>, bookmarks: List<Bookmark>): List<BookmarkRow> = (folders + bookmarks).sortedWith(comparator)

    /** [rows] of any folders, as each folder's list (the top level under null), in their order. */
    fun byParent(rows: List<BookmarkRow>): Map<Long?, List<BookmarkRow>> =
        rows.groupBy { it.parent }.mapValues { (_, list) -> list.sortedWith(comparator) }

    /**
     * One folder's [rows] in order [by], to be stored once: the folders first, then the bookmarks, each kind in that
     * order, as the desktop browsers' "Sort by name" does.
     */
    fun sorted(rows: List<BookmarkRow>, by: BookmarkSort): List<BookmarkRow> {
        val (folders, bookmarks) = rows.partition { it is Folder }
        return by.sorted(folders, { it.title }, { it.created }) + by.sorted(bookmarks, { it.title }, { it.created })
    }

    /**
     * [items] of one folder in their file's or backup's order: by their [place] there. Items without one (an older
     * backup, which kept the folders and the bookmarks apart) come after, folders first, each kind as listed.
     */
    fun <T> byPlace(items: List<T>, place: (T) -> Int?, isFolder: (T) -> Boolean): List<T> =
        items.withIndex().sortedWith(compareBy<IndexedValue<T>> { place(it.value) == null }
            .thenBy { place(it.value) ?: 0 }
            .thenBy { if (isFolder(it.value)) 0 else 1 }
            .thenBy { it.index })
            .map { it.value }

    /**
     * Where an import puts each of a file's or a backup's rows among the rows it adds to their folder: 0 for the first.
     * Added after what a folder already holds, rows keep the file's order, folders and bookmarks interleaved. Every
     * folder on the way to an entry or a listed folder has a rank, listed or not. Folder paths match whatever their
     * case, as folders are found by name ([FolderTree.find]).
     */
    class ImportRanks(entries: List<BookmarkFile.Entry>, folders: List<BookmarkFile.Folder>) {

        private class Item(val path: List<String>, val place: Int?, val entry: Int)

        private val entryRanks = IntArray(entries.size)
        private val folderRanks = HashMap<List<String>, Int>()
        private val counts = HashMap<List<String>, Int>()

        init {
            val listed = folders.associate { key(it.path) to it.place }
            val items = ArrayList<Item>()
            val seen = HashSet<List<String>>()
            fun addFolders(path: List<String>) {
                for (depth in 1..path.size) {
                    val sub = key(path.subList(0, depth))
                    if (seen.add(sub)) items += Item(sub, listed[sub], -1)
                }
            }
            folders.forEach { addFolders(it.path) }
            entries.forEachIndexed { i, e -> addFolders(e.folder); items += Item(key(e.folder), e.place, i) }
            items.groupBy { if (it.entry >= 0) it.path else it.path.dropLast(1) }.forEach { (parent, inParent) ->
                byPlace(inParent, { it.place }, { it.entry < 0 }).forEachIndexed { rank, item ->
                    if (item.entry >= 0) entryRanks[item.entry] = rank else folderRanks[item.path] = rank
                }
                counts[parent] = inParent.size
            }
        }

        /** The rank of entry number [index] among the rows added to its folder. */
        fun entry(index: Int): Int = entryRanks[index]

        /** The rank of the folder at [path] among the rows added to the folder it is in; one after the others if unknown. */
        fun folder(path: List<String>): Int = folderRanks.getOrPut(key(path)) {
            val parent = key(path.dropLast(1))
            (counts[parent] ?: 0).also { counts[parent] = it + 1 }
        }

        private fun key(path: List<String>) = path.map { it.lowercase() }
    }
}
