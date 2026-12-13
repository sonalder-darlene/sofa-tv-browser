package app.sofabrowser.data

/**
 * The orders Sort can put one folder's contents in. A sort happens once and is stored as the folder's order, which the
 * user can then change by hand; nothing keeps the folder sorted afterwards.
 */
enum class BookmarkSort {
    NAME, NEWEST, OLDEST;

    /** [items] in this order; [title] and [created] give an item's name and the time it was made. Ties keep their order. */
    fun <T> sorted(items: List<T>, title: (T) -> String, created: (T) -> Long): List<T> = items.sortedWith(when (this) {
        NAME -> compareBy(FolderTree.byName, title)
        NEWEST -> compareByDescending<T>(created).thenBy(FolderTree.byName, title)
        OLDEST -> compareBy<T>(created).thenBy(FolderTree.byName, title)
    })
}
