package com.ferik.music.ui.components

import com.ferik.music.domain.LibraryGrouping

/**
 * Pure letter → first-item-index mapping for the A–Z index bar (unit-tested).
 * Input is expected pre-sorted; the first occurrence of each bucket wins.
 */
object AlphabeticalIndex {

    val letters: List<String> = ('A'..'Z').map { it.toString() } + "#"

    fun build(titles: List<String>): Map<String, Int> {
        val result = LinkedHashMap<String, Int>()
        titles.forEachIndexed { index, title ->
            val bucket = LibraryGrouping.bucketOf(title)
            if (bucket !in result) result[bucket] = index
        }
        return result
    }

    fun indexForLetter(map: Map<String, Int>, letter: String): Int? = map[letter]
}
