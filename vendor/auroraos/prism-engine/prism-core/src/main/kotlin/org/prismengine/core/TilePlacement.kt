// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

data class TilePlacement(val column: Int, val row: Int, val width: Int, val height: Int)

/** First-fit in semantic order. A later element never precedes an earlier focus target. */
fun placeTiles(spans: List<TileSpan>, tracks: Int): List<TilePlacement> {
    require(tracks in 1..12)
    val rows = ArrayList<Int>()
    var cursor = 0
    return spans.map { span ->
        val width = span.columns.coerceAtMost(tracks)
        val mask = (1 shl width) - 1
        while (true) {
            val column = cursor % tracks
            val row = cursor / tracks
            if (column + width <= tracks) {
                val shiftedMask = mask shl column
                while (rows.size < row + span.rows) rows.add(0)
                if ((row until row + span.rows).all { rows[it] and shiftedMask == 0 }) {
                    for (index in row until row + span.rows) rows[index] = rows[index] or shiftedMask
                    break
                }
            }
            cursor++
        }
        TilePlacement(cursor % tracks, cursor / tracks, width, span.rows)
    }
}
