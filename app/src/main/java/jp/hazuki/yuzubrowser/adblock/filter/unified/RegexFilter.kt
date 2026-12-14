/*
 * Copyright (C) 2017-2019 Hazuki
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// Modified for Sofa TV Browser (2026), from Fulguris commit 66d56d45: RequestUrl instead of android.net.Uri, no modify filters.
// Also: a rule sees at most the first MAX_INPUT characters of an address and gives up, with no match, after
// MAX_READS reads of it, so a rule that backtracks without end can't hold a network thread.

package jp.hazuki.yuzubrowser.adblock.filter.unified

import app.sofabrowser.adblock.RequestUrl

class RegexFilter(
    filter: String,
    contentType: Int,
    ignoreCase: Boolean,
    domains: DomainMap?,
    thirdParty: Int,
) : UnifiedFilter(filter, contentType, ignoreCase, domains, thirdParty) {
    private val regex = if (ignoreCase) pattern.toRegex(RegexOption.IGNORE_CASE) else pattern.toRegex()

    override val filterType: Int
        get() = FILTER_TYPE_JVM_REGEX

    override fun check(url: RequestUrl): Boolean {
        val full = url.full
        val input = Bounded(if (full.length > MAX_INPUT) full.substring(0, MAX_INPUT) else full)
        return try {
            regex.containsMatchIn(input)
        } catch (_: TooLong) {
            false
        }
    }

    override val isRegex: Boolean
        get() = true

    /** The address as the regex reads it, one character at a time, counting the reads. */
    private class Bounded(private val s: String, private var reads: Int = MAX_READS) : CharSequence {
        override val length get() = s.length
        override fun get(index: Int): Char {
            if (--reads < 0) throw TooLong
            return s[index]
        }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = s.subSequence(startIndex, endIndex)
        override fun toString() = s
    }

    private object TooLong : RuntimeException() {
        private fun readResolve(): Any = TooLong
        override fun fillInStackTrace(): Throwable = this
    }

    companion object {
        const val MAX_INPUT = 2048
        const val MAX_READS = 1_000_000
    }
}
