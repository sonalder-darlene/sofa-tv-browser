package app.sofabrowser.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

/** The two lists bundled in the APK, as tools/update-blocklist.sh and tools/update-popup-list.sh write them. */
class BundledListsTest {

    private fun lines(name: String): List<String> {
        val f = listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name")).first { it.isFile }
        return GZIPInputStream(f.inputStream()).bufferedReader().readLines()
    }

    @Test
    fun headersFirstThenDomainsSortedByReversedName() {
        for (name in listOf("blocklist-hosts.txt.gz", "blocklist-popups.txt.gz")) {
            val lines = lines(name)
            val headers = lines.takeWhile { it.startsWith("#") }
            assertTrue(name, headers.first().startsWith("# Source: "))
            val domains = lines.drop(headers.size)
            assertTrue(name, domains.none { it.startsWith("#") || it.isBlank() })
            val reversed = domains.map { it.reversed() }
            // LC_ALL=C sort: by UTF-16 code units, which for these ASCII names is byte order.
            assertEquals(name, reversed.sorted(), reversed)
        }
    }

    @Test
    fun everyDomainCompilesToARule() {
        for (name in listOf("blocklist-hosts.txt.gz", "blocklist-popups.txt.gz")) {
            val lines = lines(name)
            val list = CompiledList.parse(lines.joinToString("\n").reader().buffered())
            assertEquals(name, lines.count { !it.startsWith("#") }, list.rules)
        }
    }
}
