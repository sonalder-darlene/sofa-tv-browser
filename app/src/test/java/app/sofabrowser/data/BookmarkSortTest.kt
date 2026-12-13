package app.sofabrowser.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkSortTest {

    private data class Item(val title: String, val created: Long)

    private val items = listOf(Item("banana", 30), Item("Éclair", 10), Item("apple", 20), Item("Cherry", 20), Item("Apple", 40))

    private fun sorted(by: BookmarkSort) = by.sorted(items, { it.title }, { it.created }).map { it.title }

    @Test fun byNameWhateverTheCaseAndAccents() {
        // "Apple" and "apple" read the same; a fixed tie-break puts them in the same order every time.
        assertEquals(listOf("Apple", "apple", "banana", "Cherry", "Éclair"), sorted(BookmarkSort.NAME))
    }

    @Test fun newestFirstThenByName() {
        assertEquals(listOf("Apple", "banana", "apple", "Cherry", "Éclair"), sorted(BookmarkSort.NEWEST))
    }

    @Test fun oldestFirstThenByName() {
        assertEquals(listOf("Éclair", "apple", "Cherry", "banana", "Apple"), sorted(BookmarkSort.OLDEST))
    }

    @Test fun nothingOrOne() {
        assertEquals(emptyList<Item>(), BookmarkSort.NAME.sorted(emptyList<Item>(), { it.title }, { it.created }))
        assertEquals(listOf("only"), BookmarkSort.OLDEST.sorted(listOf(Item("only", 1)), { it.title }, { it.created }).map { it.title })
    }
}
